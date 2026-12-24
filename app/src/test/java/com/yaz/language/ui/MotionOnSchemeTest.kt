package com.yaz.language.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SMS's point 55 (ui-rules 16): every animation runs on the theme's MotionScheme (MaterialExpressiveTheme's
 * MotionScheme.expressive()), never on a library default or a hand-set curve: a size or a move on a spatial spec, a
 * fade or a colour on an effects spec.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
 * Read as androidx's animation lint reads a file (ArcAnimationSpecTypeDetector's visitCallExpression: each call taken
 * by its name, then its arguments looked at, a report for each one off the rule), here on the source's text: each call
 * of Compose's animation API (the animate* functions, Crossfade, AnimatedContent and its SizeTransform,
 * AnimatedVisibility, the enter and exit transitions), the comments and the strings left out, must name one of the
 * scheme's six specs, or a val bound to one; AnimatedVisibility gives its enter and exit, AnimatedContent its
 * transitionSpec with a SizeTransform. A tween, spring or keyframes written by hand fails, as do a stagger made with a
 * delay before an animateTo and a start or end scale that is not Material's (0.8, 0.2, and 0.92, MDC's fade through and
 * AnimatedContent's own).
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation-core-lint/src/main/java/androidx/compose/animation/core/lint/ArcAnimationSpecTypeDetector.kt#ArcAnimationSpecTypeDetector
 * Compared with PaperPlay's line patterns: a call with its type written (tween<Float>) is taken as they take it.
 * https://github.com/maxcodl/PaperPlay/blob/HEAD/ui/src/commonTest/kotlin/io/max/paperplay/ui/theme/MotionLintTest.kt
 * Every main source file is read, the kits' too. What stays off the scheme is named with its reason and its source:
 * the kits' files in [kitKept], the app's own in app/src/test/resources/motion-kept.txt (none without the file).
 * Ported from https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/test/java/com/yaz/sms/MotionOnSchemeTest.kt#MotionOnSchemeTest
 */
class MotionOnSchemeTest {

    private val main = File("src/main/java")
    private val pkg = "com.yaz.language".replace('.', '/') + "/"

    private val files = main.walkTopDown().filter { it.extension == "kt" }.sortedBy { it.path }.toList()

    private fun name(file: File) = file.relativeTo(main).invariantSeparatorsPath.removePrefix(pkg)

    /** A call kept off the scheme: the file it is in ("*" any), a part of its name and arguments, why, and from whom. */
    private data class Kept(val file: String, val part: String, val reason: String, val source: String)

    // The kits' own; an entry for a file the app does not have is ignored.
    private val kitKept = listOf(
        Kept("ui/component/BounceOverscroll.kt", "DampingRatioNoBouncy", "the sample's own overscroll spring", "https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation-core/src/commonMain/kotlin/androidx/compose/animation/core/AnimationSpec.kt#spring"),
        Kept("ui/component/DampedDragAnimation.kt", "spring", "Kyant0's liquid drag springs", "https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/DampedDragAnimation.kt"),
        Kept("ui/component/DampedDragAnimation.kt", "animateTo(", "Kyant0's liquid drag springs", "https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/DampedDragAnimation.kt"),
        Kept("ui/component/GlassCheck.kt", "motion(on)", "the scheme's spec, chosen by the mark's direction", "https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive"),
        Kept("ui/component/GlassCheck.kt", "initialScale = 1f", "the control's resting size, Kyant0's drag", "https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/DampedDragAnimation.kt"),
        Kept("ui/component/GlassSlider.kt", "initialScale = 1f", "the control's resting size, Kyant0's slider", "https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidSlider.kt"),
        Kept("ui/component/GlassSlider.kt", "animateToValue(", "Kyant0's slider on its drag springs", "https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidSlider.kt"),
        Kept("ui/component/GlassSwitch.kt", "initialScale = 1f", "the control's resting size, Kyant0's toggle", "https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidToggle.kt"),
        Kept("ui/component/GlassSwitch.kt", "animateToValue(", "Kyant0's toggle on its drag springs", "https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidToggle.kt"),
        Kept("ui/component/WavyProgress.kt", "tween", "Material's wavy indicator, its own specs", "https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/WavyProgressIndicator.kt"),
        Kept("ui/component/WavyProgress.kt", "keyframes", "Material's wavy indicator, its own specs", "https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/WavyProgressIndicator.kt"),
        Kept("ui/component/WavyProgress.kt", "animate", "Material's wavy indicator, its own specs", "https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/WavyProgressIndicator.kt"),
        Kept("ui/component/SparklePress.kt", "tween", "Android's sparkle ripple timeline", "https://github.com/aosp-mirror/platform_frameworks_base/blob/main/graphics/java/android/graphics/drawable/RippleAnimationSession.java"),
        Kept("ui/component/SparklePress.kt", "animateTo(", "Android's sparkle ripple timeline", "https://github.com/aosp-mirror/platform_frameworks_base/blob/main/graphics/java/android/graphics/drawable/RippleAnimationSession.java"),
        Kept("ui/component/SetupTiles.kt", "clip = false", "the slot's size follows without clipping, as the sample", "https://github.com/androidx/androidx/blob/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedContentSamples.kt#SimpleAnimatedContentSample"),
        Kept("ui/component/SetupTiles.kt", "ProgressAnimationSpec", "Material's own progress spec", "https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/WavyProgressIndicator.kt#LinearWavyProgressIndicator"),
        Kept("ui/component/StaggeredEntrance.kt", "slowEffects.stiffness", "the scheme's slow effects spring with a whole item's threshold", "https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/FloatingActionButtonMenu.kt#FloatingActionButtonMenuItemColumn"),
        Kept("ui/component/StaggeredEntrance.kt", "staggerAnimSpec", "the scheme's slow effects spring with a whole item's threshold", "https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/FloatingActionButtonMenu.kt#FloatingActionButtonMenuItemColumn"),
        Kept("ui/component/HoldMenu.kt", "250, easing", "the menu's close fade, SystemUI's", "https://github.com/LineageOS/android_frameworks_base/blob/lineage-24.0/packages/SystemUI/src/com/android/systemui/globalactions/GlobalActionsDialogLite.java#startAnimation"),
        Kept("ui/component/GlassVideo.kt", "DURATION_FOR_", "media3's controls: a 250 ms fade, the bottom bar by its height", "https://raw.githubusercontent.com/androidx/media/release/libraries/ui/src/main/java/androidx/media3/ui/PlayerControlViewLayoutManager.java#PlayerControlViewLayoutManager"),
        Kept("ui/component/GlassVideo.kt", "POSITION_EVERY_MS", "the seek thumb glides between two readings of the position", "https://raw.githubusercontent.com/androidx/media/release/libraries/ui/src/main/java/androidx/media3/ui/PlayerControlView.java#updateProgress"),
        Kept("ui/effects/ScreenEffect.kt", "tween", "a drawn effect's own linear clock, which a spring would warp", "https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#MotionScheme"),
        Kept("ui/effects/ScreenEffect.kt", "animateTo(", "a drawn effect's own linear clock, which a spring would warp", "https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#MotionScheme")
    )

    private val call = Regex(
        "\\b(animate[A-Z]\\w*|Crossfade|AnimatedContent|AnimatedVisibility|SizeTransform|fadeIn|fadeOut|scaleIn|scaleOut|" +
            "expandIn|expandVertically|expandHorizontally|shrinkOut|shrinkVertically|shrinkHorizontally|" +
            "slideIn|slideOut|slideInVertically|slideOutVertically|slideInHorizontally|slideOutHorizontally|" +
            "tween|spring|keyframes)\\s*(?:<[\\w.?, ]*>\\s*)?([({])"
    )
    private val schemeSpec = Regex("\\b(fast|default|slow)(Spatial|Effects)Spec\\b")
    private val boundSpec = Regex("\\bval\\s+(\\w+)(?:\\s*:[^=\\n]+)?\\s*=[^\\n]*\\b(?:fast|default|slow)(?:Spatial|Effects)Spec\\b")
    private val declaration = Regex("\\bfun\\s+(?:[\\w.<>]+\\.)?$")
    private val wait = Regex("\\bdelay\\s*\\(")
    private val scale = Regex("\\b(?:initialScale|targetScale)\\s*=\\s*(\\d*\\.?\\d+)f?\\b")
    private val materialScales = setOf(0.8f, 0.2f, 0.92f)

    /** The code of a Kotlin file with its comments blanked (nested block comments too) and its strings emptied. */
    internal fun code(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        while (i < source.length) {
            val c = source[i]
            when {
                source.startsWith("//", i) -> {
                    while (i < source.length && source[i] != '\n') i++
                }
                source.startsWith("/*", i) -> {
                    var depth = 0
                    while (i < source.length) {
                        if (source.startsWith("/*", i)) { depth++; i += 2; continue }
                        if (source.startsWith("*/", i)) { depth--; i += 2; if (depth == 0) break; continue }
                        if (source[i] == '\n') out.append('\n')
                        i++
                    }
                }
                source.startsWith("\"\"\"", i) -> {
                    val end = source.indexOf("\"\"\"", i + 3).let { if (it < 0) source.length else it + 3 }
                    source.substring(i, end).forEach { if (it == '\n') out.append('\n') }
                    out.append("\"\"")
                    i = end
                }
                c == '"' -> {
                    i++
                    while (i < source.length && source[i] != '"' && source[i] != '\n') i += if (source[i] == '\\') 2 else 1
                    out.append("\"\"")
                    i++
                }
                c == '\'' && i + 2 < source.length && (source[i + 2] == '\'' || source[i + 1] == '\\') -> {
                    // 'a', or an escape: '\'' and '\n' close after the escaped character.
                    val from = if (source[i + 1] == '\\') i + 3 else i + 2
                    val end = source.indexOf('\'', from).let { if (it < 0) source.length else it + 1 }
                    out.append("' '")
                    i = end
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    /** What lies between the opening bracket at [open] and its match, of the same kind. */
    internal fun inside(code: String, open: Int): String {
        val left = code[open]
        val right = if (left == '(') ')' else '}'
        var depth = 0
        for (i in open until code.length) {
            if (code[i] == left) depth++
            if (code[i] == right) {
                depth--
                if (depth == 0) return code.substring(open + 1, i)
            }
        }
        return code.substring(open + 1)
    }

    /** One call off the rule: its line and its name with its arguments. */
    private data class Found(val line: Int, val call: String) {
        override fun toString() = "$line: ${call.take(100)}"
    }

    /** Each animation of [source] left off the theme's scheme. */
    private fun offScheme(source: String): List<Found> {
        val text = code(source)
        fun line(at: Int) = text.substring(0, at).count { it == '\n' } + 1
        val bound = boundSpec.findAll(text).map { Regex("\\b${it.groupValues[1]}\\b") }.toList()
        val calls = call.findAll(text).mapNotNull { m ->
            val name = m.groupValues[1]
            val bracket = m.groups[2]!!.range.first
            val lineStart = text.lastIndexOf('\n', m.range.first) + 1
            // A declaration of the app's own (fun LazyListState.animateScrollToBottom()) is no call.
            if (declaration.containsMatchIn(text.substring(lineStart, m.range.first))) return@mapNotNull null
            // Only SizeTransform is written with its lambda alone (SizeTransform { _, _ -> spec }).
            if (text[bracket] == '{' && name != "SizeTransform") return@mapNotNull null
            val args = inside(text, bracket)
            val fine = when (name) {
                "tween", "spring", "keyframes" -> false
                "AnimatedVisibility" -> Regex("\\benter\\s*=").containsMatchIn(args) && Regex("\\bexit\\s*=").containsMatchIn(args)
                "AnimatedContent" -> "transitionSpec" in args && "SizeTransform" in args
                else -> schemeSpec.containsMatchIn(args) || bound.any { it.containsMatchIn(args) }
            }
            if (fine) null else Found(line(m.range.first), "$name(${args.trim()})")
        }.toList()
        val lines = text.lines()
        // A stagger by hand: a wait multiplied by a place in the list, then the animation it holds back.
        val staggers = wait.findAll(text).mapNotNull { m ->
            val args = inside(text, m.range.last)
            val at = line(m.range.first)
            val after = lines.subList(at - 1, minOf(at + 4, lines.size))
            if ('*' in args && after.any { "animateTo(" in it }) Found(at, "delay(${args.trim()})") else null
        }.toList()
        val scales = scale.findAll(text)
            .filter { it.groupValues[1].toFloat() !in materialScales }
            .map { Found(line(it.range.first), it.value) }.toList()
        return (calls + staggers + scales).sortedBy { it.line }
    }

    // The app's own kept calls, "file | part of the call | reason | https source, or the user and a date" each line.
    // A line without all four fails the test rather than blind the check.
    private fun appKept(text: String): List<Kept> = text.lines().mapIndexedNotNull { index, line ->
        if (line.isBlank() || line.trimStart().startsWith("#")) return@mapIndexedNotNull null
        fun refused(why: String): Nothing = throw AssertionError("motion-kept.txt line ${index + 1}, $why: $line")
        val parts = line.split("|").map { it.trim() }
        if (parts.size != 4 || parts.any { it.isEmpty() }) refused("malformed")
        val (file, part, reason, source) = parts
        if (!Regex("https://\\S+|the user, \\d{4}-\\d{2}-\\d{2}").matches(source)) refused("no source")
        Kept(file, part, reason, source)
    }

    private fun Kept.covers(name: String, found: Found) = (file == "*" || file == name) && part in found.call

    // The check itself first: it finds each default and hand-set curve, and lets the scheme's specs, comments and strings by.
    @Test
    fun theCheckFindsADefaultAndPassesTheScheme() {
        // The lint detector's own kind of cases, a call off the rule and one on it.
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation-core-lint/src/main/java/androidx/compose/animation/core/lint/ArcAnimationSpecTypeDetector.kt#ArcAnimationSpecTypeDetector
        val defaults = """
            val veil by animateFloatAsState(if (open) 0.35f else 1f, label = "veil") // fadeIn() in a comment
            AnimatedContent(state, transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) }) { }
            Crossfade(open, label = "pane") { }
            AnimatedVisibility(shown) { }
            Modifier.animateItem()
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
            pull.animateTo(0f, tween(300))
            val soft = spring<Float>()
        """.trimIndent()
        assertEquals(
            listOf(
                "animateFloatAsState", "AnimatedContent", "scaleIn", "fadeIn", "scaleOut", "fadeOut", "Crossfade",
                "AnimatedVisibility", "animateItem", "animateTo", "tween", "spring"
            ),
            offScheme(defaults).map { it.call.substringBefore('(') }
        )
        val byHand = """
            delay(30L * order)
            rise.animateTo(0f, motion.fastSpatialSpec())
            val grow = scaleIn(motion.fastSpatialSpec(), initialScale = 0.6f)
        """.trimIndent()
        assertEquals(listOf("delay(30L * order)", "initialScale = 0.6f"), offScheme(byHand).map { it.call })
        val scheme = """
            val veil by animateFloatAsState(if (open) 0.35f else 1f, motion.defaultEffectsSpec(), label = "veil")
            AnimatedContent(state, transitionSpec = {
                (scaleIn(motion.fastSpatialSpec(), initialScale = 0.8f) + fadeIn(motion.fastEffectsSpec())) togetherWith
                    (scaleOut(motion.fastSpatialSpec(), targetScale = 0.2f) + fadeOut(motion.fastEffectsSpec())) using
                    SizeTransform(sizeAnimationSpec = { _, _ -> motion.fastSpatialSpec() })
            }) { }
            Crossfade(open, animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(), label = "pane") { }
            AnimatedVisibility(shown, enter = fadeIn(motion.defaultEffectsSpec()), exit = fadeOut(motion.defaultEffectsSpec())) { }
            Modifier.animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec())
            val words = "fadeIn() in a string"
            val grow: FiniteAnimationSpec<Float> = motion.fastSpatialSpec()
            delay(30L * order)
            val one = 1
            val two = 2
            val three = 3
            val four = 4
            pull.animateTo(0f, grow)
            delay(HIDE_MS)
            pull.animateTo(1f, grow)
        """.trimIndent()
        assertEquals(emptyList<String>(), offScheme(scheme).map { it.call })
    }

    @Test
    fun aKeptLineNeedsItsSource() {
        assertEquals(1, appKept("# a note\n\na.kt | part | why | https://example.org/a\n").size)
        assertEquals(1, appKept("a.kt | part | why | the user, 2026-12-23").size)
        assertThrows(AssertionError::class.java) { appKept("a.kt | part | why") }
        assertThrows(AssertionError::class.java) { appKept("a.kt | part | why | because") }
    }

    @Test
    // theNamedScreensMoveOnTheScheme with its files widened to the whole source, as a lint detector visits every file.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation-core-lint/src/main/java/androidx/compose/animation/core/lint/ArcAnimationSpecTypeDetector.kt#ArcAnimationSpecTypeDetector
    // https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/test/java/com/yaz/sms/MotionOnSchemeTest.kt#theNamedScreensMoveOnTheScheme
    // not ported: ArcAnimationSpecTypeDetector (the check above reads calls; platform: unit test, not lint)
    fun theNamedScreensMoveOnTheScheme() {
        assertTrue("the sources are read", files.size > 20)
        val own = appKept(
            MotionOnSchemeTest::class.java.classLoader?.getResourceAsStream("motion-kept.txt")
                ?.use { it.bufferedReader().readText() } ?: ""
        )
        val used = mutableSetOf<Kept>()
        val off = files.flatMap { file ->
            val name = name(file)
            offScheme(file.readText()).filter { found ->
                val mine = own.filter { it.covers(name, found) }
                used += mine
                mine.isEmpty() && kitKept.none { it.covers(name, found) }
            }.map { "$name:$it" }
        }
        val stale = (own - used).map { "motion-kept.txt matches no call: ${it.file} | ${it.part}" }
        val wrong = off + stale
        assertTrue("off the theme's MotionScheme:\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }
}
