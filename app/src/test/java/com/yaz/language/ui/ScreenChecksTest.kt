package com.yaz.language.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import com.yaz.language.ui.component.LABEL_CONTRAST
import com.yaz.language.ui.component.calculateContrast
import com.yaz.language.ui.component.washedGround
import com.yaz.language.ui.glass.Halo
import com.yaz.language.ui.glass.glassGround
import com.yaz.language.ui.glass.glassLookOf
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// One test per rule of ScreenChecks: a faulty sample gives a finding of that rule, the healthy one none. The samples
// are measured as BoundsAssertions measures: the node's bounds and touch bounds on the drawn screen.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#assertTouchWidthIsEqualTo
// not ported: assertTouchWidthIsEqualTo (platform: findings read, not asserted nodes)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class ScreenChecksTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var healthy by mutableStateOf(false)

    // The faulty sample, then the healthy one, on the same rule. [drawn] writes the screen's picture first.
    private fun assertRule(rule: String, drawn: Boolean = false, sample: @Composable (Boolean) -> Unit) {
        compose.activity.setContent { Box(Modifier.fillMaxSize()) { sample(healthy) } }
        assertTrue("$rule: nothing found on the faulty sample", found(rule, drawn))
        healthy = true
        assertFalse("$rule: found on the healthy sample", found(rule, drawn))
    }

    private fun found(rule: String, drawn: Boolean): Boolean {
        compose.waitForIdle()
        val picture = File.createTempFile("screen", ".png")
        if (drawn) {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            picture.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } else {
            picture.delete()
        }
        // No accepted file: an app's own must not blind the self-tests.
        val findings = screenFindings(picture.path, emptyList())
        picture.delete()
        return findings.any { it.split(" | ")[1] == rule }
    }

    @Test
    fun gutter() = assertRule("gutter") { healthy ->
        Box(Modifier.fillMaxWidth().padding(horizontal = if (healthy) 16.dp else 0.dp).size(60.dp).clickable {})
    }

    // Foundation widens touch bounds to the view configuration's minimum, so the minimum is set to nothing here.
    @Test
    fun target() = assertRule("target") { healthy ->
        val current = LocalViewConfiguration.current
        val bare = object : ViewConfiguration by current {
            override val minimumTouchTargetSize: DpSize get() = DpSize.Zero
        }
        CompositionLocalProvider(LocalViewConfiguration provides bare) {
            Box(Modifier.padding(40.dp).size(if (healthy) 48.dp else 24.dp).clickable {})
        }
    }

    @Test
    fun label() = assertRule("label") { healthy ->
        Box(
            Modifier.padding(40.dp).size(60.dp).clickable {}
                .semantics { if (healthy) contentDescription = "Call" }
        )
    }

    @Test
    fun action() = assertRule("action") { healthy ->
        Box(
            Modifier.padding(40.dp).size(60.dp)
                .then(if (healthy) Modifier.clickable {} else Modifier)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "Add"
                }
        )
    }

    // An opaque white box over the glass ground, then the ground bare, as the other rules' samples.
    // https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/TextContrastCheck.java#attemptHeavyweightEval
    @Test
    fun ground() = assertRule("ground", drawn = true) { healthy ->
        val look = glassLookOf(lightColorScheme(), quiet = true)
        Box(Modifier.fillMaxSize().glassGround(look, look.ground)) {
            Box(Modifier.fillMaxSize().then(if (healthy) Modifier else Modifier.background(Color.White))) {
                BasicText("Recents", Modifier.align(Alignment.Center))
            }
        }
    }

    // The ground's four halos: place, radius, colour and alpha, on Material's baseline schemes, light then dark. The
    // rule above reads a page against the look it declares, so a change of the look itself is only seen here.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/ui/glass/Glass.kt#glassLookOf
    @Test
    fun groundHalos() {
        val baselineSchemes = listOf(false to lightColorScheme(), true to darkColorScheme())
        for ((dark, scheme) in baselineSchemes) {
            val halos = listOf(
                Halo(0.15f, 0.18f, 0.55f, scheme.primary.copy(alpha = if (dark) 0.30f else 0.35f)),
                Halo(0.95f, 0.45f, 0.60f, scheme.tertiary.copy(alpha = if (dark) 0.24f else 0.30f)),
                Halo(0.25f, 0.85f, 0.55f, scheme.primaryContainer.copy(alpha = if (dark) 0.55f else 0.80f)),
                Halo(0.80f, 0.95f, 0.40f, scheme.primary.copy(alpha = 0.22f))
            )
            assertEquals(
                "dark = $dark",
                halos.map { listOf(it.x, it.y, it.radius, it.color) },
                glassLookOf(scheme, quiet = true).halos.map { listOf(it.x, it.y, it.radius, it.color) }
            )
            // A heading on the bare ground reads over each halo: Material's baselineContentContrast, at a label's 4.5.
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/androidDeviceTest/kotlin/androidx/compose/material3/ColorSchemeTest.kt#baselineContentContrast
            val look = glassLookOf(scheme, quiet = true)
            for (halo in look.halos) {
                val contrast = calculateContrast(look.headingTint!!, washedGround(look.ground, halo.color))
                assertTrue("dark = $dark: $contrast", contrast >= LABEL_CONTRAST)
            }
            // Still the accent: the scheme's own primary, or its tone alone moved, its hue within 3 degrees.
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/core/core/src/main/java/androidx/core/graphics/ColorUtils.java#colorToM3HCT
            if (look.headingTint != scheme.primary) {
                val (primaryHue) = FloatArray(3).also { ColorUtils.colorToM3HCT(scheme.primary.toArgb(), it) }
                val (hue) = FloatArray(3).also { ColorUtils.colorToM3HCT(look.headingTint!!.toArgb(), it) }
                val moved = abs(hue - primaryHue).let { if (it > 180f) 360f - it else it }
                assertTrue("dark = $dark: hue moved by $moved", moved <= 3f)
            }
        }
    }

    @Test
    fun word() = assertRule("word") { healthy ->
        if (healthy) {
            Column {
                // A long word alone on its own line, and a hyphenated name broken at its hyphen.
                BasicText("Call Counterrevolutionaries", Modifier.widthIn(max = 150.dp))
                BasicText("Marie-Mo", Modifier.widthIn(max = 42.dp), style = TextStyle(fontSize = 14.sp))
            }
        } else {
            // About 141 dp at 14 sp, under a two-column page: the box is the fault.
            BasicText("Counterrevolutionaries", Modifier.widthIn(max = 60.dp))
        }
    }

    // Each of the guide's words is its own finding, and so is a Start held back; a hand's side and an open Start are none.
    // As the other rules' samples, the faulty then the healthy one, for what RedundantDescriptionCheck's way finds.
    // https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/checks/RedundantDescriptionCheck.java#runCheckOnHierarchy
    @Test
    fun guide() {
        compose.activity.setContent {
            Column {
                if (healthy) {
                    BasicText("Left-handed, buttons on the left")
                    Box(Modifier.size(60.dp).clickable(role = Role.Button) {}.semantics { contentDescription = "Start" })
                } else {
                    BasicText("Welcome to Language")
                    BasicText("2 left")
                    BasicText("Still needed: Microphone")
                    BasicText("Tap to allow it")
                    Box(Modifier.size(60.dp).clickable(enabled = false, role = Role.Button) {}.semantics { contentDescription = "Start" })
                }
            }
        }
        fun findings(): Int {
            compose.waitForIdle()
            return screenFindings("no picture", emptyList()).count { it.split(" | ")[1] == "guide" }
        }
        assertEquals(5, findings())
        healthy = true
        assertEquals(0, findings())
    }

    // One sample, the rule found or not.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#assertTouchWidthIsEqualTo
    private fun assertFound(rule: String, expected: Boolean, content: @Composable () -> Unit) {
        compose.activity.setContent { Box(Modifier.fillMaxSize()) { content() } }
        assertEquals(rule, expected, found(rule, false))
    }

    // HyphensTest's word in a narrow box: cut with no hyphen.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/style/HyphensTest.kt#check_hyphens_None
    @Test
    fun check_word_hyphens_None() = assertFound("word", true) {
        BasicText(
            text = "Transformation",
            modifier = Modifier.widthIn(max = 120.dp),
            style = TextStyle(fontSize = 28.sp, hyphens = Hyphens.None)
        )
    }

    // No pattern splits digits: Hyphens.Auto breaks them bare.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/style/HyphensTest.kt#check_hyphens_Auto
    @Test
    fun check_word_hyphens_Auto() = assertFound("word", true) {
        BasicText(
            text = "12345678901234567890",
            modifier = Modifier.widthIn(max = 200.dp),
            style = TextStyle(fontSize = 28.sp, hyphens = Hyphens.Auto)
        )
    }

    // JVM hyphenation patterns are not sure under Robolectric: the comparison is tested alone.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/style/HyphensTest.kt#check_hyphens_Auto
    @Test
    fun check_hyphen_width() {
        assertTrue(isWiderByHyphen(lineWidth = 50f, textWidth = 44f, hyphenWidth = 6f))
        assertTrue(isWiderByHyphen(lineWidth = 50f, textWidth = 47f, hyphenWidth = 6f))
        assertFalse(isWiderByHyphen(lineWidth = 50f, textWidth = 48f, hyphenWidth = 6f))
        assertFalse(isWiderByHyphen(lineWidth = 50f, textWidth = 50f, hyphenWidth = 6f))
    }

    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/TextMeasurerTest.kt#width_shouldMatter_ifSoftwrapIsEnabled
    @Test
    fun word_shouldNotMatter_ifNoLineCouldHoldIt() = assertFound("word", false) {
        BasicText("Donaudampfschifffahrtsgesellschaft", Modifier.widthIn(max = 100.dp))
    }

    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/TextMeasurerTest.kt#width_shouldMatter_ifSoftwrapIsDisabled_butOverflowIsEllipsis
    @Test
    fun ellipsis_shouldNotMatter_ifNoLineCouldHoldTheWord() = assertFound("cut", false) {
        BasicText(
            text = "Donaudampfschifffahrtsgesellschaft",
            modifier = Modifier.widthIn(max = 100.dp),
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }

    // About 64 dp at 14 sp: broken in a 60 dp box at both scales.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/TextMeasurerTest.kt#width_shouldMatter_ifSoftwrapIsEnabled
    @Test
    fun word_shouldMatter_ifTheBoxIsTooNarrow() {
        var fontScale by mutableStateOf(1f)
        assertFound("word", true) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                BasicText("Calculator", Modifier.widthIn(max = 60.dp), style = TextStyle(fontSize = 14.sp))
            }
        }
        fontScale = 2f
        assertTrue("word at 200 %", found("word", false))
    }

    // It may break at its hyphen: in 40 dp "defined" itself is cut.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/TextMeasurerTest.kt#width_shouldMatter_ifSoftwrapIsEnabled
    @Test
    fun word_shouldMatter_ifAPartOfItIsCut() = assertFound("word", true) {
        BasicText("User-defined", Modifier.widthIn(max = 40.dp), style = TextStyle(fontSize = 14.sp))
    }

    // The pill of one line: "User-defined" ellipsized in 70 dp.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/TextMeasurerTest.kt#width_shouldMatter_ifSoftwrapIsDisabled_butOverflowIsEllipsis
    @Test
    fun ellipsis_shouldMatter_ifTheBoxIsTooNarrow() = assertFound("cut", true) {
        BasicText("User-defined", Modifier.widthIn(max = 70.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

    // A number on one line, end aligned, scrolled sideways: whole. The converter's own, 462 px at 40 sp, read as 512.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/TextMeasurerTest.kt#width_shouldBeMaxIntrinsicWidth_ifSoftwrapIsDisabled_andOverflowIsClip
    @Test
    fun width_shouldNotMatter_ifTheLineScrolls() = assertFound("cut", false) {
        BasicText(
            text = "1,810.512",
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            style = TextStyle(fontSize = 40.sp, textAlign = TextAlign.End),
            softWrap = false,
            overflow = TextOverflow.Clip,
            maxLines = 1
        )
    }

    // The same number clipped by a box of 160 dp (420 px): 42 px are missing, less than a Float's step there.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/TextMeasurerTest.kt#width_shouldBeMaxIntrinsicWidth_ifSoftwrapIsDisabled_andOverflowIsClip
    @Test
    fun width_shouldMatter_ifSoftwrapIsDisabled_andOverflowIsClip() = assertFound("cut", true) {
        BasicText(
            text = "1,810.512",
            modifier = Modifier.widthIn(max = 160.dp),
            style = TextStyle(fontSize = 40.sp, textAlign = TextAlign.End),
            softWrap = false,
            overflow = TextOverflow.Clip,
            maxLines = 1
        )
    }

    // A number clipped in two colours over an unclipped invisible one, as a battery's: [first] is its other colour.
    // https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
    @Composable
    private fun LayeredText(first: Color) {
        val style = TextStyle(fontSize = 20.sp)
        Box(Modifier.fillMaxSize().background(Color.White).padding(40.dp)) {
            BasicText("Battery 88", style = style.copy(color = Color.Transparent))
            BasicText(
                "Battery 88",
                Modifier.drawWithContent { clipRect(right = size.width / 2) { this@drawWithContent.drawContent() } },
                style = style.copy(color = first)
            )
            BasicText(
                "Battery 88",
                Modifier.drawWithContent { clipRect(left = size.width / 2) { this@drawWithContent.drawContent() } },
                style = style.copy(color = Color(0xFFBBBBBB))
            )
        }
    }

    // https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
    @Test
    fun contrastOfLayersOneReadable() {
        val findings = contrastFindings { LayeredText(Color.Black) }
        assertEquals(emptyList<String>(), findings)
    }

    // https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
    @Test
    fun contrastOfLayersNoneReadable() {
        val findings = contrastFindings { LayeredText(Color(0xFFAAAAAA)) }
        assertEquals(1, findings.size)
    }

    // https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/integrations/espresso/AccessibilityValidator.java#suppressMatchingResults
    @Test
    fun suppressMatchingResultsOnly() {
        val matcher = resultMatchers("# why\n\ntarget | home | Call | a pipe | in the reason\n")
        val suppressed = "home_night | target | Call back | 24.0 x 24.0 dp"
        val results = listOf(
            "home_night | label | Call back | nothing to say",
            "settings | target | Call back | 24.0 x 24.0 dp",
            "home_night | target | Add | 24.0 x 24.0 dp"
        )
        assertEquals(results, suppressMatchingResults(listOf(suppressed) + results, matcher))
    }

    // https://raw.githubusercontent.com/google/Accessibility-Test-Framework-for-Android/master/src/main/java/com/google/android/apps/common/testing/accessibility/framework/integrations/espresso/AccessibilityValidator.java#setSuppressingResultMatcher
    @Test
    fun resultMatchersRefused() {
        listOf("target | home | Call", "taget | * | Call | why", "target | * | Call |  ", "target | * | * | why")
            .forEach { line -> assertThrows(line, AssertionError::class.java) { resultMatchers(line) } }
    }

    // No picture taken and the clock held, as on a CI run without Roborazzi's flags: the window is still laid out.
    // The clock held and advanced as Circuit's NavigationTest does.
    // https://github.com/slackhq/circuit/blob/main/samples/bottom-navigation/src/androidHostTest/kotlin/com/slack/circuit/sample/navigation/NavigationTest.kt#L91-L130
    // not ported: the tabs' clicks, navigator, state restoration (platform: no navigation here)
    @Test
    fun screenFindings_shouldReadTheScreen_ifNoPictureWasTaken() {
        compose.mainClock.autoAdvance = false
        compose.activity.setContent { Box(Modifier.fillMaxSize()) }
        compose.mainClock.advanceTimeBy(500L)
        screenFindings("no_picture.png", emptyList())
    }

    @Test
    fun cut() = assertRule("cut") { healthy ->
        BasicText(
            "Marie-Christine Delacroix",
            Modifier.widthIn(max = if (healthy) 300.dp else 60.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }

    @Test
    fun contrast() = assertRule("contrast", drawn = true) { healthy ->
        Box(Modifier.fillMaxSize().background(if (healthy) Color.White else Color(0xFF222222)).padding(40.dp)) {
            BasicText("Contrast", style = TextStyle(color = Color.Black, fontSize = 20.sp))
        }
    }

    // Roborazzi's composeDialog: the content set, the screen captured with its dialogs; then its contrast findings.
    // https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
    @OptIn(ExperimentalRoborazziApi::class)
    private fun contrastFindings(content: @Composable () -> Unit): List<String> {
        compose.activity.setContent { content() }
        compose.waitForIdle()
        val picture = File.createTempFile("screen", ".png")
        picture.delete()
        captureScreenRoboImage(picture, RoborazziOptions(taskType = RoborazziTaskType.Record))
        assertTrue("no picture", picture.length() > 0)
        val findings = screenFindings(picture.path, emptyList())
        picture.delete()
        return findings.filter { it.split(" | ")[1] == "contrast" }
    }

    // A dialog is its own window: its text read where Roborazzi draws it, not at the page's corner.
    // https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
    @Test
    fun contrastInADialog() {
        val findings = contrastFindings {
            Column(Modifier.background(Color(0xFF222222)).fillMaxSize()) {
                Dialog(onDismissRequest = {}) {
                    Box(Modifier.size(200.dp, 120.dp).background(Color.White), contentAlignment = Alignment.Center) {
                        BasicText("Contrast", style = TextStyle(color = Color.Black, fontSize = 20.sp))
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), findings)
    }

    // Over a gradient every exact colour is rare: the ground is still found.
    // https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
    @Test
    fun contrastOnAGradient() {
        val findings = contrastFindings {
            Column(
                Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF004040), Color(0xFF306060))))
                    .fillMaxSize()
                    .padding(40.dp)
            ) {
                BasicText("Contrast", style = TextStyle(color = Color.White, fontSize = 40.sp))
            }
        }
        assertEquals(emptyList<String>(), findings)
    }

    // A thin sign holds little of its button.
    // https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
    @Test
    fun contrastOfAThinSign() {
        val findings = contrastFindings {
            Column(Modifier.background(Color.White).fillMaxSize().padding(40.dp)) {
                Box(Modifier.size(48.dp).clickable {}, contentAlignment = Alignment.Center) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(3) { Box(Modifier.size(4.dp).background(Color.Black, CircleShape)) }
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), findings)
    }
}
