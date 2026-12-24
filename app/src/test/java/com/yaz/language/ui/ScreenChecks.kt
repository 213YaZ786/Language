package com.yaz.language.ui

import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.yaz.language.ui.glass.GlassLook
import com.yaz.language.ui.glass.drawGround
import java.io.File
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import org.robolectric.Shadows.shadowOf

// The checks every picture of every app is measured with, the same way: contrast, target, label, action, gutter, word, cut,
// guide, ground.
// Each finding is one line "picture | rule | element | measure", appended to build/outputs/screen-checks.txt.
// SCREEN_CHECKS=report only writes them; otherwise the picture's findings fail its test.
// An app's accepted findings, each with its reason, are in app/src/test/resources/screen-checks-accepted.txt.
// Called after the picture: nothing here moves the test clock; the main looper is idled once, then the screen is read.
// Now in Android's captureForDevice: one call per picture, every finding kept.
// https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
// not ported: setQualifiers, setContent, LocalInspectionMode, DarkMode, captureRoboImage
// (in https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ScreenshotBase.kt#capture);
// accessibilitySuppressions, the viewImage PNG files (platform: every finding is written to one file)
internal fun checkScreen(path: String) {
    val picture = path.substringAfterLast('/').removeSuffix(".png")
    val findings = screenFindings(path)
    if (findings.isEmpty()) return
    val file = File("build/outputs/screen-checks.txt")
    file.parentFile?.mkdirs()
    file.appendText(findings.joinToString("") { it + "\n" })
    if (System.getenv("SCREEN_CHECKS") != "report") {
        throw AssertionError(findings.joinToString("\n", prefix = "$picture: ${findings.size} findings\n"))
    }
}

// The results of every check on the screen, as runCheckOnHierarchy returns them: nothing written, nothing failed.
// Without a picture at [path], no contrast. The results [suppressingMatcher] accepts are not returned.
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/SpeakableTextPresentCheck.java#runCheckOnHierarchy
internal fun screenFindings(
    path: String,
    suppressingMatcher: List<ResultMatcher> = acceptedResultMatchers()
): List<String> {
    val picture = path.substringAfterLast('/').removeSuffix(".png")
    val results = mutableListOf<String>()
    fun result(rule: String, root: ShownRoot, element: SemanticsNode, message: String) {
        val density = root.view.resources.displayMetrics.density
        val bounds = element.boundsInRoot.topLeft
        val place = "at ${(bounds.x / density).roundToInt()},${(bounds.y / density).roundToInt()} dp"
        results.add(listOf(picture, rule, named(element), "$message, $place").joinToString(" | ") { it.replace('\n', ' ') })
    }

    // Without a recorded picture nothing has laid the window out, the test clock being held.
    // https://raw.githubusercontent.com/robolectric/robolectric/master/robolectric/src/main/java/org/robolectric/android/internal/RoboMonitoringInstrumentation.java#waitForIdleSync
    shadowOf(Looper.getMainLooper()).idle()
    val roots = shownRoots()
    check(roots.isNotEmpty()) { "$picture: no Compose root on screen" }
    assertGutters(roots, ::result)
    touchTargetSize(roots, ::result)
    speakableTextPresent(roots, ::result)
    guideWords(roots, ::result)
    noEllipsizedText(roots, ::result)
    val screenCapture = screenCapture(path, roots)
    if (screenCapture != null) {
        textContrast(screenCapture, roots, ::result)
        groundContrast(screenCapture, roots, ::result)
    }
    return suppressMatchingResults(results, suppressingMatcher)
}

// An accepted finding: its rule, the start of its picture's name and of its element ("*" for any), and why.
internal class ResultMatcher(val rule: String, val picture: String, val element: String, val reason: String) {
    fun matches(result: String): Boolean {
        val (resultPicture, resultRule, resultElement) = result.split(" | ")
        return resultRule == rule && (picture == "*" || resultPicture.startsWith(picture)) &&
            (element == "*" || resultElement.startsWith(element))
    }
}

private val RULES = setOf("gutter", "target", "label", "action", "word", "cut", "contrast", "guide", "ground")

// The app's accepted findings, "rule | picture prefix | element prefix | reason" each line. A line that could accept
// more than it says (no rule, no reason, any picture and any element) fails the test rather than blind the check.
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/integrations/espresso/AccessibilityValidator.java#setSuppressingResultMatcher
internal fun resultMatchers(text: String): List<ResultMatcher> = text.lines().mapIndexedNotNull { index, line ->
    if (line.isBlank() || line.trimStart().startsWith("#")) return@mapIndexedNotNull null
    fun refused(why: String): Nothing = throw AssertionError("screen-checks-accepted.txt line ${index + 1}, $why: $line")
    val parts = line.split("|", limit = 4).map { it.trim() }
    if (parts.size != 4 || parts[1].isEmpty() || parts[2].isEmpty()) refused("malformed")
    val (rule, picture, element, reason) = parts
    if (rule !in RULES) refused("unknown rule")
    if (reason.isEmpty()) refused("no reason")
    if (picture == "*" && element == "*") refused("any picture and any element")
    ResultMatcher(rule, picture, element, reason)
}

// The file is optional, on the test's classpath (app/src/test/resources).
private fun acceptedResultMatchers(): List<ResultMatcher> = resultMatchers(
    ResultMatcher::class.java.classLoader?.getResourceAsStream("screen-checks-accepted.txt")
        ?.use { it.bufferedReader().readText() } ?: ""
)

// Suppressed results are in no file and throw nothing.
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/integrations/espresso/AccessibilityValidator.java#suppressMatchingResults
// not ported: getSuppressedResultCopy (platform: a finding is one line, dropped whole)
internal fun suppressMatchingResults(results: List<String>, matcher: List<ResultMatcher>): List<String> =
    results.filterNot { result -> matcher.any { it.matches(result) } }

private typealias Finding = (String, ShownRoot, SemanticsNode, String) -> Unit

// One Compose root on screen: its window's place in getGlobalWindowViews, its view, its merged and unmerged nodes.
private class ShownRoot(val window: Int, val view: View, val merged: List<SemanticsNode>, val unmerged: List<SemanticsNode>)

// Every Compose root of every window (a dialog or a menu is its own window), read on the test's own main thread.
// Radiography's walk of a view's children, the nodes from the root's SemanticsOwner.
// https://raw.githubusercontent.com/square/radiography/main/radiography/src/main/java/radiography/ScannableView.kt#scannableChildren
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/commonMain/kotlin/androidx/compose/ui/semantics/SemanticsOwner.kt#getAllSemanticsNodes
private fun shownRoots(): List<ShownRoot> {
    val roots = mutableListOf<ShownRoot>()
    fun scannableChildren(window: Int, view: View) {
        if (view is ViewRootForTest && view.isAttachedToWindow && view.width > 0 && view.height > 0) {
            roots += ShownRoot(
                window,
                view,
                view.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true, skipDeactivatedNodes = true),
                view.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false, skipDeactivatedNodes = true)
            )
        }
        if (view !is ViewGroup) return
        for (i in 0 until view.childCount) {
            val child = view.getChildAt(i) ?: continue
            scannableChildren(window, child)
        }
    }
    WindowInspector.getGlobalWindowViews().forEachIndexed(::scannableChildren)
    return roots
}

// The element of a finding: its text or description, else its role.
private fun named(node: SemanticsNode): String =
    node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.ifBlank { null }
        ?: node.config.getOrNull(SemanticsProperties.EditableText)?.text?.ifBlank { null }
        ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")?.ifBlank { null }
        ?: node.config.getOrNull(SemanticsProperties.Role)?.toString()
        ?: "no text, no role"

// At least half of the node's unclipped box is inside its root's window: not a pager's next page or a row under the edge.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#getUnclippedBoundsInRoot
private fun onScreen(root: ShownRoot, node: SemanticsNode): Boolean {
    if (!node.layoutInfo.isPlaced) return false
    val bounds = Rect(node.positionInWindow, node.size.toSize())
    val window = root.view.rootView
    val width = min(bounds.right, window.width.toFloat()) - max(bounds.left, 0f)
    val height = min(bounds.bottom, window.height.toFloat()) - max(bounds.top, 0f)
    return width > 0f && height > 0f && width * height >= 0.5f * bounds.width * bounds.height
}

// A node covering its whole root is a scrim, never a control.
private fun control(root: ShownRoot, node: SemanticsNode): Boolean =
    onScreen(root, node) && !(node.size.width >= root.view.width - 1 && node.size.height >= root.view.height - 1)

// The roles of a button: a node that says one is a control even when it has no click action.
private val buttonRoles = setOf(Role.Button, Role.Tab, Role.Switch, Role.Checkbox, Role.RadioButton)

// TouchTargetSizeCheck's "clickable or long clickable", or a button's role (a button drawn with pointerInput).
private fun clickable(node: SemanticsNode): Boolean =
    node.config.getOrNull(SemanticsActions.OnClick) != null || node.config.getOrNull(SemanticsActions.OnLongClick) != null ||
        node.config.getOrNull(SemanticsProperties.Role) in buttonRoles

// Dialer's assertGutters: every wide clickable node 16 dp from both edges of the window, 12 dp in a window of its own
// above the page (a menu or a dialog, GlassMenu's margin). A root narrower than the widest one (a menu, a small
// dialog) has no edge of the window, and a page without a wide click passes.
// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/EdgeGutterBehaviourTest.kt#assertGutters
private fun assertGutters(roots: List<ShownRoot>, finding: Finding) {
    val windowWidth = roots.maxOf { it.view.rootView.width }
    val page = roots.filter { it.unmerged.size > 1 }.minOfOrNull { it.window } ?: return
    roots.filter { it.view.rootView.width >= windowWidth }.forEach { root ->
        val density = root.view.resources.displayMetrics.density
        val gutter = if (root.window > page) 12 else 16
        val gutterPx = gutter * density
        val half = 0.5f * density
        val rootWidth = root.view.width.toFloat()
        root.merged.forEach { node ->
            if (!clickable(node) || !control(root, node)) return@forEach
            val left = node.positionInRoot.x
            val right = left + node.size.width
            if (right - left < 0.4f * rootWidth) return@forEach
            val worst = minOf(left, rootWidth - right)
            if (worst < gutterPx - half) {
                finding("gutter", root, node, String.format(Locale.ROOT, "%.1f dp from the window, gutter %d dp", worst / density, gutter))
            }
        }
    }
}

// Every clickable node's touch bounds at least 48 dp both ways. A node clipped by its root or a parent is skipped: its
// touch bounds are clipped too.
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/TouchTargetSizeCheck.java#runCheckOnHierarchy
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#assertTouchWidthIsEqualTo
// not ported: TouchDelegate and WebView cases, per-view required size (platform: Compose semantics only)
private fun touchTargetSize(roots: List<ShownRoot>, finding: Finding) {
    roots.forEach { root ->
        val density = root.view.resources.displayMetrics.density
        root.merged.forEach { view ->
            if (!clickable(view) || !control(root, view)) return@forEach
            val visible = view.boundsInRoot
            if (visible.width < view.size.width - 0.5f || visible.height < view.size.height - 0.5f) return@forEach
            val bounds = view.touchBoundsInRoot
            val actualWidth = bounds.width / density
            val actualHeight = bounds.height / density
            if (actualWidth < 47.5f || actualHeight < 47.5f) {
                finding("target", root, view, String.format(Locale.ROOT, "%.1f x %.1f dp, 48 x 48 needed", actualWidth, actualHeight))
            }
        }
    }
}

// A clickable element TalkBack has nothing to say for ("label"), and a button TalkBack cannot press ("action").
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/SpeakableTextPresentCheck.java#runCheckOnHierarchy
// not ported: WebView, Flutter and Views hierarchy cases (platform: Compose semantics only)
private fun speakableTextPresent(roots: List<ShownRoot>, finding: Finding) {
    roots.forEach { root ->
        root.merged.forEach { element ->
            if (!clickable(element) || !control(root, element)) return@forEach
            val config = element.config
            if (config.getOrNull(SemanticsProperties.HideFromAccessibility) != null) return@forEach
            val speakable = config.getOrNull(SemanticsProperties.Text)?.any { it.text.isNotEmpty() } == true ||
                !config.getOrNull(SemanticsProperties.EditableText)?.text.isNullOrEmpty() ||
                config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.isNotEmpty() } == true ||
                (config.getOrNull(SemanticsProperties.Role) != null &&
                    !config.getOrNull(SemanticsProperties.StateDescription).isNullOrEmpty())
            if (!speakable) finding("label", root, element, "nothing to say")
            if (config.getOrNull(SemanticsProperties.Role) in buttonRoles &&
                config.getOrNull(SemanticsProperties.Disabled) == null &&
                config.getOrNull(SemanticsActions.OnClick) == null &&
                config.getOrNull(SemanticsActions.OnLongClick) == null &&
                config.getOrNull(SemanticsActions.SetProgress) == null
            ) finding("action", root, element, "a button TalkBack cannot press")
        }
    }
}

// What the guide never says (the user, 2026-12-23): a welcome, a count of steps left, what is still needed, how to tap,
// and a Start held back. Each element's text and description searched for those words, as RedundantDescriptionCheck
// searches what an element says for words that do not belong there.
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/RedundantDescriptionCheck.java#runCheckOnHierarchy
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/RedundantDescriptionCheck.java#checkForWords
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/RedundantDescriptionCheck.java#containsWordIgnoreCase
private val OPENING_WORDS = listOf("Welcome", "Still needed")
private val CONTAINED_WORDS = listOf("\\d+ left", "tap to")

private fun guideWords(roots: List<ShownRoot>, finding: Finding) {
    roots.forEach { root ->
        root.merged.forEach { view ->
            if (!onScreen(root, view) || view.config.getOrNull(SemanticsProperties.HideFromAccessibility) != null) return@forEach
            val said = view.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() +
                view.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            checkForWords(root, view, said, finding)
            if (view.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                view.config.getOrNull(SemanticsProperties.Disabled) != null && "Start" in said
            ) finding("guide", root, view, "Start is held back")
        }
    }
}

private fun checkForWords(root: ShownRoot, view: SemanticsNode, contentDescription: List<String>, finding: Finding) {
    contentDescription.forEach { said ->
        val redundant = OPENING_WORDS.any { said.startsWith(it) } || CONTAINED_WORDS.any { containsWordIgnoreCase(said, it) }
        if (redundant) finding("guide", root, view, "says \"$said\"")
    }
}

private fun containsWordIgnoreCase(sequence: CharSequence, word: String): Boolean =
    Regex("(?s).*\\b(?i)$word\\b.*").matches(sequence)

// The node's text layouts, its action called directly, each one as drawn.
private fun textLayouts(node: SemanticsNode): List<TextLayoutResult> {
    val layouts = mutableListOf<TextLayoutResult>()
    node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
    return layouts.map(::asDrawn)
}

// A BasicText whose style has no font size is drawn at 14 sp, but the layout it hands to its semantics is made again
// from the raw style, at Paint's 12 px: no line breaks and nothing is ellipsized there. Measured again at 14 sp.
// A text that may not wrap, or offered an endless width (a line that scrolls sideways), comes back on a paragraph
// Constraints.Infinity wide (2 147 483 647 px, ParagraphLayoutCache#slowCreateTextLayoutResultOrNull): end aligned, its
// line stands near 2^31, where a Float counts by 128 px, and 336 px read as 384. Measured again under the constraints it
// was drawn with, the paragraph is as wide as its text; a bounded width still bounds the size, so a cut text stays cut.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/modifiers/ParagraphLayoutCache.kt#slowCreateTextLayoutResultOrNull
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/TextMeasurer.kt#L152-L202
private fun asDrawn(result: TextLayoutResult): TextLayoutResult {
    val input = result.layoutInput
    val hasFontSize = input.style.fontSize.isSp || input.style.fontSize.isEm
    if (hasFontSize && input.softWrap && input.constraints.hasBoundedWidth) return result
    val textMeasurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
    return textMeasurer.measure(
        text = input.text,
        style = if (hasFontSize) input.style else input.style.copy(fontSize = 14.sp),
        overflow = input.overflow,
        softWrap = input.softWrap,
        maxLines = input.maxLines,
        placeholders = input.placeholders,
        constraints = input.constraints
    )
}

// Espresso's noEllipsizedText for Compose: no text ellipsized or cut off, each one read from its TextLayoutResult,
// and no word broken between two lines. A long text (over 40 characters) ellipsized after two lines or more is a
// preview, not a finding. One line is cut in height only when its node is lower than the letters themselves (a line
// box may pass a round button while the glyph is whole); several lines when the last one passes by a quarter of it.
// https://raw.githubusercontent.com/android/android-test/main/espresso/core/java/androidx/test/espresso/assertion/LayoutAssertions.java#noEllipsizedText
private fun noEllipsizedText(roots: List<ShownRoot>, finding: Finding) {
    roots.forEach { root ->
        root.unmerged.filter { onScreen(root, it) }.forEach { node ->
            textLayouts(node).forEach { layout ->
                brokenWords(layout).forEach { finding("word", root, node, it) }
                val ellipsized = (0 until layout.lineCount).any { layout.isLineEllipsized(it) } &&
                    !(layout.layoutInput.text.length > 40 && layout.lineCount >= 2) && !holdsWordNoLineCould(layout)
                val fontSize = layout.layoutInput.style.fontSize
                val fontPx = with(layout.layoutInput.density) { (if (fontSize.isSp) fontSize else 14.sp).toPx() }
                val last = layout.lineCount - 1
                val cutInHeight = when {
                    last < 0 -> false
                    last == 0 -> node.size.height < fontPx
                    else -> layout.getLineBottom(last) - node.size.height >
                        (layout.getLineBottom(last) - layout.getLineTop(last)) / 4f
                }
                // Not hasVisualOverflow's didOverflowWidth: the layout a Text hands to its semantics is wrapped at the
                // widest it was offered, wider than the node, so it is true of any short text. The lines' own width is
                // measured.
                val widest = (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (ellipsized || cutInHeight || widest > layout.size.width + 1f) {
                    val measure = if (ellipsized) "ellipsized" else if (cutInHeight) "cut in height" else "cut in width"
                    val place = if (generateSequence(node) { it.parent }.any(::clickable)) "on a control" else "plain text"
                    finding("cut", root, node, "$measure, $place, ${layout.lineCount} lines, widest ${widest.toInt()} px, in ${layout.size.width} x ${layout.size.height} px")
                }
            }
        }
    }
}

// A line other than the last that ends between two letters or digits, where BreakIterator's line instance allows no
// break. A line's end is getLineEnd's exclusive offset, trailing spaces counted. Not a finding: a line Android
// hyphenated, and a word no page of ours could hold whole (noLineCouldHold).
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/TextLayoutResult.kt#getLineEnd
private fun brokenWords(layout: TextLayoutResult): List<String> {
    val text = layout.layoutInput.text.text
    val boundaries = BreakIterator.getLineInstance().apply { setText(text) }
    fun inWord(codePoint: Int): Boolean = Character.isLetterOrDigit(codePoint) ||
        Character.getType(codePoint).toByte().let {
            it == Character.NON_SPACING_MARK || it == Character.COMBINING_SPACING_MARK || it == Character.ENCLOSING_MARK
        }
    return (0 until layout.lineCount - 1).mapNotNull { lineIndex ->
        val end = layout.getLineEnd(lineIndex)
        if (end <= 0 || end >= text.length) return@mapNotNull null
        val split = Character.isSurrogatePair(text[end - 1], text[end])
        val before = if (split) text.codePointAt(end - 1) else text.codePointBefore(end)
        val after = if (split) before else text.codePointAt(end)
        if (!inWord(before) || !inWord(after) || boundaries.isBoundary(end)) return@mapNotNull null
        if (isHyphenDrawn(layout, lineIndex)) return@mapNotNull null
        if (noLineCouldHold(layout, text.substring(boundaries.preceding(end), boundaries.following(end)))) {
            return@mapNotNull null
        }
        "line ${lineIndex + 1} ends inside a word: \"${text.substring(maxOf(0, end - 12), end)}/" +
            "${text.substring(end, minOf(text.length, end + 12))}\""
    }
}

// The width of [text] alone on one line, with the layout's own resolver and direction.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/TextMeasurer.kt#measure
private fun measureAlone(
    layoutInput: TextLayoutInput,
    text: AnnotatedString,
    style: TextStyle = layoutInput.style,
    density: Density = layoutInput.density
): Float {
    val textMeasurer = TextMeasurer(layoutInput.fontFamilyResolver, density, layoutInput.layoutDirection)
    val result = textMeasurer.measure(text = text, style = style, softWrap = false, maxLines = 1)
    return result.getLineRight(0) - result.getLineLeft(0)
}

// Hyphens.Auto does not say a hyphen was drawn (a word no pattern splits is cut bare): the line is then wider than its
// own characters. A justified line is stretched at its spaces, so its width says nothing.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/TextLayoutResult.kt#getLineRight
private fun isHyphenDrawn(layout: TextLayoutResult, lineIndex: Int): Boolean {
    val layoutInput = layout.layoutInput
    if (layoutInput.style.hyphens != Hyphens.Auto) return false
    val end = layout.getLineEnd(lineIndex, visibleEnd = true)
    val line = layoutInput.text.subSequence(layout.getLineStart(lineIndex), end)
    if (layoutInput.style.textAlign == TextAlign.Justify && line.any { it.isWhitespace() }) return false
    return isWiderByHyphen(
        layout.getLineRight(lineIndex) - layout.getLineLeft(lineIndex),
        measureAlone(layoutInput, line),
        measureAlone(layoutInput, AnnotatedString("-"))
    )
}

// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/TextLayoutResult.kt#getLineRight
internal fun isWiderByHyphen(lineWidth: Float, textWidth: Float, hyphenWidth: Float): Boolean =
    lineWidth - textWidth >= hyphenWidth / 2f

// Half of the narrowest window we draw (320 dp) without its 16 dp gutter: a two-column page holds no wider word.
private const val TWO_COLUMN_WIDTH_DP = 144f

// Wider than the layout and than a two-column page, at 14 sp and font scale 1: no size of ours keeps it whole (a long
// German name in a grid cell). A narrower word is a box made too small.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/TextMeasurer.kt#measure
private fun noLineCouldHold(layout: TextLayoutResult, word: String): Boolean {
    val layoutInput = layout.layoutInput
    val width = measureAlone(
        layoutInput,
        AnnotatedString(word.trimEnd()),
        layoutInput.style.copy(fontSize = 14.sp),
        Density(layoutInput.density.density, 1f)
    )
    return width > layout.size.width && width > TWO_COLUMN_WIDTH_DP * layoutInput.density.density
}

// The same runs between two of BreakIterator's line boundaries, each one measured.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/TextLayoutResult.kt#getLineEnd
private fun holdsWordNoLineCould(layout: TextLayoutResult): Boolean {
    val text = layout.layoutInput.text.text
    val boundaries = BreakIterator.getLineInstance().apply { setText(text) }
    return generateSequence(boundaries.first()) { boundaries.next().takeIf { it != BreakIterator.DONE } }
        .toList().zipWithNext().any { (start, end) -> noLineCouldHold(layout, text.substring(start, end)) }
}

// The screen rect of every window, where captureScreenRoboImage draws it: its layout params' gravity, x and y in the
// screen, or in its parent window for a sub-window (under Robolectric, View.getLocationOnScreen gives a dialog or a
// menu 0,0). Windows in the order they were added, sorted by type as fetchRobolectricWindowRoots sorts its roots.
// https://raw.githubusercontent.com/takahirom/roborazzi/main/include-build/roborazzi-core/src/androidMain/kotlin/com/github/takahirom/roborazzi/capture.kt#resolveWindowRects
// https://raw.githubusercontent.com/takahirom/roborazzi/main/roborazzi/src/main/java/com/github/takahirom/roborazzi/Roborazzi.kt#captureScreenRoboImage
// not ported: captureScreenRoboImage (platform: the picture is already taken), roborazziDebugLog (platform: a check writes no log)
private fun resolveWindowRects(): Map<View, android.graphics.Rect> {
    fun paramsOf(view: View) = view.layoutParams as WindowManager.LayoutParams
    val rootsOrderByDepth = WindowInspector.getGlobalWindowViews().sortedBy { paramsOf(it).type }
    val screenDecorView = rootsOrderByDepth.firstOrNull() ?: return emptyMap()
    val screenRect = android.graphics.Rect(0, 0, screenDecorView.width, screenDecorView.height)
    val indexByWindowToken = rootsOrderByDepth.indices
        .mapNotNull { index -> rootsOrderByDepth[index].windowToken?.let { it to index } }
        .toMap()
    val resolvedRects = arrayOfNulls<android.graphics.Rect>(rootsOrderByDepth.size)

    // Parents are resolved on demand so that the result does not depend on the order of the roots.
    fun resolveAt(index: Int, resolving: Set<Int>): android.graphics.Rect {
        resolvedRects[index]?.let { return it }
        val root = rootsOrderByDepth[index]
        val layoutParams = paramsOf(root)
        val laidOutInScreen = (layoutParams.flags and WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN) != 0
        val parentRect = if (layoutParams.type in SUB_WINDOW_TYPES && !laidOutInScreen) {
            val parentIndex = indexByWindowToken[layoutParams.token]
            if (parentIndex == null || parentIndex == index || parentIndex in resolving) {
                null
            } else {
                resolveAt(parentIndex, resolving + index)
            }
        } else {
            null
        }
        val outRect = android.graphics.Rect()
        Gravity.apply(
            layoutParams.gravity,
            root.width,
            root.height,
            parentRect ?: screenRect,
            layoutParams.x,
            layoutParams.y,
            outRect
        )
        resolvedRects[index] = outRect
        return outRect
    }

    return rootsOrderByDepth.indices.associate { index -> rootsOrderByDepth[index] to resolveAt(index, emptySet()) }
}

private val SUB_WINDOW_TYPES =
    WindowManager.LayoutParams.FIRST_SUB_WINDOW..WindowManager.LayoutParams.LAST_SUB_WINDOW

// The picture's pixels, read once per picture; scale is picture pixels per window pixel.
private class Picture(val pixels: IntArray, val width: Int, val height: Int, val scale: Float) {
    private val windowRects = resolveWindowRects()

    // The node's box in the picture, grown by [grow] window pixels each side and clipped to the picture.
    fun box(root: ShownRoot, node: SemanticsNode, grow: Float = 0f): android.graphics.Rect {
        val window = windowRects.getValue(root.view.rootView)
        val bounds = node.boundsInWindow
        if (bounds.width <= 0f || bounds.height <= 0f) return android.graphics.Rect()
        return android.graphics.Rect(
            ((bounds.left + window.left - grow) * scale).roundToInt().coerceIn(0, width),
            ((bounds.top + window.top - grow) * scale).roundToInt().coerceIn(0, height),
            ((bounds.right + window.left + grow) * scale).roundToInt().coerceIn(0, width),
            ((bounds.bottom + window.top + grow) * scale).roundToInt().coerceIn(0, height)
        )
    }

    // ContrastSwatch's ColorHistogram, counted in a HashMap on opaque colours.
    fun histogram(box: android.graphics.Rect): Map<Int, Int> {
        val colorHistogram = HashMap<Int, Int>()
        for (y in box.top until box.bottom) {
            for (x in box.left until box.right) {
                val color = pixels[y * width + x] or (0xFF shl 24)
                colorHistogram[color] = (colorHistogram[color] ?: 0) + 1
            }
        }
        return colorHistogram
    }
}

// What the picture does not show of a node: its centre under a control drawn after it (neither its ancestor nor its
// descendant), or its box within 96 dp of an edge of a list that scrolls (the faded edge).
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/TextContrastCheck.java#runCheckOnHierarchy
// not ported: TextView, Switch and hint text cases (platform: Compose semantics only)
private fun isPotentiallyObscured(root: ShownRoot, view: SemanticsNode): Boolean {
    val bounds = view.boundsInWindow
    val lineage = generateSequence(view) { it.parent }.map { it.id }.toList()
    // The node's place in the merged list: its own, or the one of the nearest ancestor listed there.
    val place = lineage.firstNotNullOfOrNull { id -> root.merged.indexOfFirst { it.id == id }.takeIf { it >= 0 } } ?: -1
    val covered = root.merged.drop(place + 1).any { other ->
        clickable(other) && control(root, other) && other.boundsInWindow.contains(bounds.center) &&
            other.id !in lineage && generateSequence(other) { it.parent }.none { it.id == view.id }
    }
    val edge = 96f * root.view.resources.displayMetrics.density
    val isAgainstScrollableEdge = generateSequence(view.parent) { it.parent }.any { container ->
        val range = container.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        range != null && range.maxValue() != 0f &&
            (bounds.top - container.boundsInWindow.top < edge || container.boundsInWindow.bottom - bounds.bottom < edge)
    }
    return covered || isAgainstScrollableEdge
}

// Text against the colour around it, icon buttons against the ground of their centre. Only on the topmost
// window: what is under a dialog or a menu is blurred. The ground of a text is the most frequent colour apart from the
// text's own, when it holds 15 % of the box (large letters may be the most frequent colour), else the most frequent.
// One text laid several times at one place (a number clipped in two colours) is one finding, only when every layer
// fails: a clipped layer is measured against pixels that are not its own.
private class TextLayer(
    val view: SemanticsNode, val bounds: Rect, val ratio: Double, val needed: Double, val ink: Int, val ground: Int
)

// DuplicateClickableBoundsCheck's views grouped by location, here by speakable text and location.
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/DuplicateClickableBoundsCheck.java#getLocationActionToViewMap
// not ported: ViewLocationActionHolder (platform: bounds within 1 px, not hashed), visibility and clickable
// filters (platform: the layers are texts already measured on screen)
private fun getLocationTextToViewMap(allViews: List<TextLayer>): List<List<TextLayer>> {
    val locationTextToViewMap = mutableListOf<MutableList<TextLayer>>()
    for (view in allViews) {
        val bounds = view.bounds
        val elements = locationTextToViewMap.firstOrNull {
            val location = it.first().bounds
            named(it.first().view) == named(view.view) &&
                abs(location.left - bounds.left) <= 1f && abs(location.top - bounds.top) <= 1f &&
                abs(location.right - bounds.right) <= 1f && abs(location.bottom - bounds.bottom) <= 1f
        }
        if (elements == null) locationTextToViewMap.add(mutableListOf(view)) else elements.add(view)
    }
    return locationTextToViewMap
}

// The picture at [path], read once for the rules that look at its colours, as attemptHeavyweightEval takes its
// screenCapture: null without one, and these rules are not run. Moved out of textContrast.
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/TextContrastCheck.java#attemptHeavyweightEval
private fun screenCapture(path: String, roots: List<ShownRoot>): Picture? {
    val file = File(path)
    if (!file.exists()) return null
    val bitmap = checkNotNull(BitmapFactory.decodeFile(file.path)) { "$path: not a picture" }
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val picture = Picture(pixels, bitmap.width, bitmap.height, bitmap.width.toFloat() / roots.maxOf { it.view.rootView.width })
    bitmap.recycle()
    return picture
}

private fun textContrast(picture: Picture, roots: List<ShownRoot>, finding: Finding) {
    val topmost = roots.filter { it.unmerged.size > 1 }.maxOfOrNull { it.window } ?: return
    roots.filter { it.window == topmost }.forEach { root ->
        val density = root.view.resources.displayMetrics.density
        val texts = mutableListOf<TextLayer>()
        root.unmerged.filter { onScreen(root, it) }.forEach text@{ node ->
            if (generateSequence(node) { it.parent }.any { it.config.getOrNull(SemanticsProperties.Disabled) != null }) return@text
            val style = textLayouts(node).firstOrNull()?.layoutInput?.style ?: return@text
            if (!style.color.isSpecified || style.color.alpha == 0f || isPotentiallyObscured(root, node)) return@text
            val box = picture.box(root, node)
            if (box.isEmpty) return@text
            val around = picture.histogram(picture.box(root, node, 4f * density))
            val pixelCount = around.values.sum()
            val colors = reduceColors(around, pixelCount, COLOR_CUTOFF_PERCENTAGE)
            val opaque = style.color.toArgb() or (0xFF shl 24)
            val apart = colors.filterKeys { colorDifference(it, opaque) >= 10.0 }.entries.maxByOrNull { it.value }
            val ground = apart?.takeIf { it.value >= 0.15 * pixelCount }?.key ?: mostFrequent(colors)
            val ink = compositeColors(style.color.toArgb(), ground)
            val distance = colorDifference(ink, ground)
            // Covered, faded or transparent: no pixel of the box comes near the ink.
            if (distance >= 10.0 && picture.histogram(box).keys.none { colorDifference(it, ink) < 0.6 * distance }) return@text
            val size = if (style.fontSize.isSp) style.fontSize.value else 14f
            val large = size >= WCAG_LARGE_TEXT_MIN_SIZE ||
                (size >= WCAG_LARGE_BOLD_TEXT_MIN_SIZE && (style.fontWeight?.weight ?: 400) >= 700)
            val needed = if (large) CONTRAST_RATIO_WCAG_LARGE_TEXT else CONTRAST_RATIO_WCAG_NORMAL_TEXT
            val ratio = calculateContrastRatio(ink, ground)
            texts.add(TextLayer(node, Rect(node.positionInRoot, node.size.toSize()), ratio, needed, ink, ground))
        }
        for (elements in getLocationTextToViewMap(texts)) {
            if (elements.any { it.ratio >= it.needed - 0.05 }) continue
            val culprit = elements.maxBy { it.ratio }
            finding("contrast", root, culprit.view, measure(culprit.ratio, culprit.needed, culprit.ink, culprit.ground))
        }
        root.merged.filter { control(root, it) }.forEach icon@{ node ->
            val config = node.config
            val role = config.getOrNull(SemanticsProperties.Role)
            if (!clickable(node) || isPotentiallyObscured(root, node) ||
                config.getOrNull(SemanticsProperties.Disabled) != null ||
                config.getOrNull(SemanticsProperties.Text) != null ||
                config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null ||
                role == Role.Switch || role == Role.Checkbox || role == Role.RadioButton
            ) return@icon
            if (node.size.width / density !in 24f..96f || node.size.height / density !in 24f..96f) return@icon
            val box = picture.box(root, node)
            val side = (0.7f * min(box.width(), box.height())).toInt()
            if (side <= 0) return@icon
            val left = box.centerX() - side / 2
            val top = box.centerY() - side / 2
            val square = picture.histogram(android.graphics.Rect(left, top, left + side, top + side))
            val colors = reduceColors(square, side * side, ICON_CUTOFF_PERCENTAGE)
            val ground = mostFrequent(colors)
            val ink = colors.keys.filter { it != ground }.maxByOrNull { calculateContrastRatio(it, ground) } ?: ground
            val ratio = calculateContrastRatio(ink, ground)
            if (ratio < CONTRAST_RATIO_WCAG_LARGE_TEXT - 0.05) {
                finding("contrast", root, node, measure(ratio, CONTRAST_RATIO_WCAG_LARGE_TEXT, ink, ground))
            }
        }
    }
}

// The ground of the page on screen: the look told by the innermost glassGround as wide and as high as the root, and its
// place in the window. The modifiers of a node and of its parents, read as LayoutInfo gives them to the inspector.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/commonMain/kotlin/androidx/compose/ui/layout/LayoutInfo.kt#LayoutInfo
private fun getModifierInfo(root: ShownRoot): Pair<GlassLook?, Rect>? = root.unmerged.filter { onScreen(root, it) }.mapNotNull { node ->
    generateSequence<LayoutInfo>(node.layoutInfo) { it.parentInfo }.flatMap { it.getModifierInfo() }.firstNotNullOfOrNull { info ->
        val modifier = info.modifier as? InspectableValue
        val coordinates = info.coordinates
        if (modifier?.nameFallback != "glassGround" || !coordinates.isAttached) return@firstNotNullOfOrNull null
        val bounds = Rect(coordinates.positionInWindow(), coordinates.size.toSize())
        if (bounds.width < root.view.width - 1 || bounds.height < root.view.height - 1) return@firstNotNullOfOrNull null
        modifier.inspectableElements.first { it.name == "look" }.value as GlassLook? to bounds
    }
}.lastOrNull()

// A whole page (one root alone, no dialog, no menu) shows its glass ground in its margins: in the middle of the gutter
// (assertGutters' 16 dp), both sides, at nine heights, the picture's colour against the one drawGround paints there, at
// ContrastSwatch's limit for two colours to be one. Nothing without glass: the page is its plain ground then.
// The picture and its bounds read as TextContrastCheck's attemptHeavyweightEval reads them.
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/TextContrastCheck.java#attemptHeavyweightEval
private fun groundContrast(screenCapture: Picture, roots: List<ShownRoot>, finding: Finding) {
    val root = roots.filter { it.unmerged.size > 1 }.singleOrNull() ?: return
    val (look, viewBounds) = getModifierInfo(root) ?: return
    if (look == null) return
    val scale = screenCapture.scale
    val expected = ImageBitmap((viewBounds.width * scale).roundToInt(), (viewBounds.height * scale).roundToInt())
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(expected), Size(expected.width.toFloat(), expected.height.toFloat())) {
        drawGround(look, look.ground)
    }
    val backgroundColors = expected.asAndroidBitmap()
    val margin = (8f * root.view.resources.displayMetrics.density * scale).roundToInt()
    val left = (viewBounds.left * scale).roundToInt()
    val top = (viewBounds.top * scale).roundToInt()
    for ((side, x) in listOf("left" to margin, "right" to expected.width - 1 - margin)) {
        val lowContrast = (1..9).mapNotNull { tenth ->
            val y = expected.height * tenth / 10
            if (left + x !in 0 until screenCapture.width || top + y !in 0 until screenCapture.height) return@mapNotNull null
            val foreground = screenCapture.pixels[(top + y) * screenCapture.width + left + x]
            val background = backgroundColors.getPixel(x, y)
            if (colorDifference(foreground, background) < COLOR_DIFFERENCE_LIMIT) null
            else String.format(Locale.ROOT, "#%06X for #%06X at %d %%", foreground and 0xFFFFFF, background and 0xFFFFFF, tenth * 10)
        }
        if (lowContrast.isNotEmpty()) {
            finding("ground", root, root.unmerged.first(), "$side margin not the page's ground: ${lowContrast.joinToString(", ")}")
        }
    }
}

private fun measure(ratio: Double, needed: Double, ink: Int, ground: Int): String =
    String.format(Locale.ROOT, "%.2f for %.1f, ink #%06X on #%06X", ratio, needed, ink and 0xFFFFFF, ground and 0xFFFFFF)

private fun mostFrequent(colorHistogram: Map<Int, Int>): Int = colorHistogram.entries.maxBy { it.value }.key

private const val COLOR_DIFFERENCE_LIMIT = 2.0
private const val COLOR_CUTOFF_PERCENTAGE = 0.01
// A thin sign (three dots, a star) holds under 1 % of an icon button's square.
private const val ICON_CUTOFF_PERCENTAGE = 0.003
private const val WCAG_LARGE_TEXT_MIN_SIZE = 18
private const val WCAG_LARGE_BOLD_TEXT_MIN_SIZE = 14
private const val CONTRAST_RATIO_WCAG_NORMAL_TEXT = 4.5
private const val CONTRAST_RATIO_WCAG_LARGE_TEXT = 3.0

// The colours first binned at 5 bits per channel, each bin its most frequent exact colour with the bin's count (over a
// gradient every exact colour is under the cutoff and only the ink would survive). Then colours under the cutoff
// dropped, similar ones merged into the more frequent. When none passes the cutoff (a photo), the most frequent one is
// kept.
// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/utils/contrast/ContrastSwatch.java#reduceColors
private fun reduceColors(colorHistogram: Map<Int, Int>, imageSize: Int, cutoff: Double): Map<Int, Int> {
    val dominantColorHistogram = LinkedHashMap<Int, Int>()

    val binned = colorHistogram.entries.groupBy { it.key and 0xF8F8F8 }.values
        .associate { bin -> bin.maxBy { it.value }.key to bin.sumOf { it.value } }

    // Remove noises and maintain iteration order
    val dominantColorsList = binned.entries.filter { it.value >= imageSize * cutoff }.sortedByDescending { it.value }

    // Combine similar colors
    for (entry in dominantColorsList) {
        var color = entry.key
        var colorCount = entry.value
        for (dominantColor in dominantColorHistogram.keys) {
            if (colorDifference(dominantColor, entry.key) < COLOR_DIFFERENCE_LIMIT) {
                color = dominantColor
                colorCount += dominantColorHistogram.getValue(dominantColor)
                break
            }
        }
        dominantColorHistogram[color] = colorCount
    }
    if (dominantColorHistogram.isEmpty()) {
        val color = mostFrequent(binned)
        dominantColorHistogram[color] = binned.getValue(color)
    }
    return dominantColorHistogram
}

// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/utils/contrast/ContrastUtils.java#calculateLuminance
private fun calculateLuminance(color: Int): Double {
    val r = linearColor(Color.red(color))
    val g = linearColor(Color.green(color))
    val b = linearColor(Color.blue(color))
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

private fun linearColor(component: Int): Double {
    val sRGB = component / 255.0
    return if (sRGB <= 0.03928) sRGB / 12.92 else ((sRGB + 0.055) / 1.055).pow(2.4)
}

// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/utils/contrast/ContrastUtils.java#colorDifference
private fun colorDifference(color1: Int, color2: Int): Double {
    val lab1 = rgb2lab(color1)
    val lab2 = rgb2lab(color2)

    val deltaL = lab1[0] - lab2[0]
    val deltaA = lab1[1] - lab2[1]
    val deltaB = lab1[2] - lab2[2]
    val c1 = hypot(lab1[1], lab1[2])
    val c2 = hypot(lab2[1], lab2[2])
    val deltaC = c1 - c2
    var deltaH = deltaA * deltaA + deltaB * deltaB - deltaC * deltaC
    deltaH = if (deltaH < 0) 0.0 else sqrt(deltaH)
    val sc = 1.0 + 0.045 * c1
    val sh = 1.0 + 0.015 * c1
    val deltaLKlsl = deltaL / 1.0
    val deltaCkcsc = deltaC / sc
    val deltaHkhsh = deltaH / sh
    return sqrt(deltaLKlsl * deltaLKlsl + deltaCkcsc * deltaCkcsc + deltaHkhsh * deltaHkhsh)
}

// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/utils/contrast/ContrastUtils.java#rgb2lab
private fun rgb2lab(color: Int): DoubleArray {
    val r = linearColor(Color.red(color))
    val g = linearColor(Color.green(color))
    val b = linearColor(Color.blue(color))
    var x = (r * 0.4124 + g * 0.3576 + b * 0.1805) / 0.95047
    var y = (r * 0.2126 + g * 0.7152 + b * 0.0722) / 1.00000
    var z = (r * 0.0193 + g * 0.1192 + b * 0.9505) / 1.08883
    x = if (x > 0.008856) cbrt(x) else (7.787 * x) + 16.0 / 116
    y = if (y > 0.008856) cbrt(y) else (7.787 * y) + 16.0 / 116
    z = if (z > 0.008856) cbrt(z) else (7.787 * z) + 16.0 / 116
    return doubleArrayOf((116 * y) - 16, 500 * (x - y), 200 * (y - z))
}

// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/utils/contrast/ContrastUtils.java#calculateContrastRatio
private fun calculateContrastRatio(color1: Int, color2: Int): Double {
    val lum1 = calculateLuminance(color1)
    val lum2 = calculateLuminance(color2)
    return (max(lum1, lum2) + 0.05) / (min(lum1, lum2) + 0.05)
}

// https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/utils/contrast/ContrastUtils.java#compositeColors
private fun compositeColors(color: Int, colorToOverlayOn: Int): Int {
    val alpha = Color.alpha(color)
    val r = compositeComponents(Color.red(color), Color.red(colorToOverlayOn), alpha)
    val g = compositeComponents(Color.green(color), Color.green(colorToOverlayOn), alpha)
    val b = compositeComponents(Color.blue(color), Color.blue(colorToOverlayOn), alpha)
    return Color.argb(255, r, g, b)
}

private fun compositeComponents(component: Int, componentToOverlayOn: Int, alpha: Int): Int =
    (component * alpha + componentToOverlayOn * (255 - alpha)) / 255
