package com.yaz.language.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.yaz.language.ui.component.LABEL_CONTRAST
import com.yaz.language.ui.component.ZoneSurface
import com.yaz.language.ui.component.calculateContrast
import com.yaz.language.ui.component.chosenWash
import com.yaz.language.ui.component.washedGround
import com.yaz.language.ui.glass.GlassLook
import com.yaz.language.ui.glass.LocalGlass
import com.yaz.language.ui.glass.glassLookOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The kit's inks over the ground's halos, on Material's baseline and on every palette the phone can build (SPEC_2026,
// nine styles from a light, a dark and a middle wallpaper, the same ones listed once), as Material's own test reads its
// baseline schemes.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/androidDeviceTest/kotlin/androidx/compose/material3/ColorSchemeTest.kt#baselineContentContrast
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class InksOnGroundTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val baselineSchemes: Map<String, ColorScheme> =
        mapOf("baseline day" to lightColorScheme(), "baseline night" to darkColorScheme()) +
            PALETTES.trim().lines().associate { line ->
                val words = line.trim().split(" ")
                val c = words.drop(2).map { Color(0xFF000000 or it.toLong(16)) }
                val scheme = if (words[1] == "night") darkColorScheme() else lightColorScheme()
                "${words[0]} ${words[1]}" to scheme.copy(
                    background = c[0], surface = c[0], surfaceContainer = c[1], onSurface = c[2], onBackground = c[2],
                    primary = c[3], primaryContainer = c[4], onPrimaryContainer = c[5], tertiary = c[6],
                    error = c[7], errorContainer = c[8], onErrorContainer = c[9]
                )
            }

    // Every ground a word can stand on: each halo at its strongest, bare and under the clear card.
    private fun grounds(look: GlassLook): List<Color> = look.halos.map { washedGround(look.ground, it.color) }
        .flatMap { listOf(it, washedGround(it, look.zoneTint)) }

    private fun assertContrast(ink: (GlassLook, ColorScheme) -> Color) {
        val faults = baselineSchemes.mapNotNull { (name, colorScheme) ->
            val look = glassLookOf(colorScheme, quiet = true)
            val contrast = grounds(look).minOf { calculateContrast(ink(look, colorScheme), it) }
            "$name %.2f".format(contrast).takeIf { contrast < LABEL_CONTRAST }
        }
        assertTrue("${faults.size} of ${baselineSchemes.size}: " + faults.joinToString("; "), faults.isEmpty())
    }

    @Test
    fun headingOnEveryHalo() = assertContrast { look, colorScheme -> look.headingTint ?: colorScheme.primary }

    @Test
    fun errorOnEveryHalo() = assertContrast { look, colorScheme -> look.errorTint ?: colorScheme.error }

    // A chosen zone's words, read as the zone gives them, on its wash over each halo. Where no ink of the words' side
    // reaches a label's ratio at a halo's very centre, the last there is stands there: white by night, black by day,
    // never the other side's, which would not read beside the halo.
    @Test
    fun accentOnEveryHalo() {
        var shown by mutableStateOf<ColorScheme?>(null)
        var content = Color.Unspecified
        compose.activity.setContent {
            val colorScheme = shown ?: return@setContent
            MaterialTheme(colorScheme = colorScheme) {
                CompositionLocalProvider(LocalGlass provides glassLookOf(colorScheme, quiet = true)) {
                    ZoneSurface(Modifier.size(48.dp), accent = true) { content = LocalContentColor.current }
                }
            }
        }
        val lasts = mutableListOf<String>()
        val faults = baselineSchemes.mapNotNull { (name, colorScheme) ->
            shown = colorScheme
            compose.waitForIdle()
            val look = glassLookOf(colorScheme, quiet = true)
            val wash = chosenWash(look, colorScheme)
            // The very ground the zone reads, to the letter; the halos laid in one go differ from it by the rounding of a
            // colour to 8 bits, held to Material's own rounding.
            val read = calculateContrast(content, washedGround(look.haloGround!!, wash))
            val contrast = look.halos.minOf { calculateContrast(content, washedGround(look.ground, it.color, wash)) }
            val under = read < LABEL_CONTRAST || contrast < LABEL_CONTRAST - CONTRAST_RATIO_EPSILON
            val line = "$name %.2f, %.2f".format(read, contrast)
            val last = if (look.dark) Color.White else Color.Black
            if (under && content == last) lasts += line
            line.takeIf { under && content != last }
        }
        println("White by night, black by day at a halo's centre: " + lasts.joinToString("; "))
        assertTrue("${faults.size} of ${baselineSchemes.size}: " + faults.joinToString("; "), faults.isEmpty())
    }

    private companion object {
        // Ensures the resulting ratio rounds to the same tenth.
        // https://raw.githubusercontent.com/material-foundation/material-color-utilities/main/kotlin/contrast/Contrast.kt#CONTRAST_RATIO_EPSILON
        const val CONTRAST_RATIO_EPSILON = 0.04

        // surface, surfaceContainer, onSurface, primary, primaryContainer, onPrimaryContainer, tertiary, error,
        // errorContainer, onErrorContainer.
        // https://raw.githubusercontent.com/material-foundation/material-color-utilities/main/kotlin/dynamiccolor/ColorSpec2026.kt
        const val PALETTES = """
            lightCmf day fff8ef f8edd2 39321c 725d00 f0d36e 584800 6e5e21 9e422c fe8b70 5a1001
            lightTonalSpot day fff8ef f5eddd 373225 6f5e1c fae191 61500e 80562c a73b21 fd795a 6e1400
            lightVibrant day fffcf2 fff6ae 3e3904 786200 ffd300 5a4900 5d6b00 be2d06 f95630 520c00
            lightExpressive day fff8ef ffedb8 3d3100 725d00 fddb5e 5e4d00 5c54a8 aa371c fa7150 671200
            lightNeutral day fdf8f5 f2ede8 34322e 635e50 eae2cf 575143 5c6240 9e422c fe8b70 742410
            lightRainbow day f9f9f9 eeeeee 1b1b1b 715d00 ffe178 554500 45664d ba1a1a ffdad6 93000a
            lightFruitSalad day fff8ef f7edd5 201b0d 984716 ffdbcb 793100 705d0d ba1a1a ffdad6 93000a
            monochrome day f9f9f9 eeeeee 1b1b1b 000000 3b3b3b ffffff 3b3b3b ba1a1a ffdad6 410002
            lightContent day fff8ef f4ede1 1e1b15 715d00 f0d36e 6e5a00 4e6620 ba1a1a ffdad6 93000a
            lightCmf night 110e05 1e1909 f1e5c4 ffe17a f0d36e 584800 f9e296 fe8b70 5c1202 ff8f74
            lightTonalSpot night 100e08 1d1910 eee5d1 d9c688 5f511f f7e2a2 ffd5b0 f97758 85230a ff9b82
            lightVibrant night 110f00 1d1a00 fcf3ad ffe489 ffd300 5a4900 f6ffbf ff7351 b92902 ffd2c8
            lightExpressive night 130e00 201901 f7e5ae fce186 665301 ffe694 c6bfff fe7453 881f05 ff9b82
            lightNeutral night 0f0e0c 1b1917 eae5de cec6b4 4b4639 d8d0be f7fed0 ed7f64 7e2b17 ff9b82
            lightRainbow night 131313 1f1f1f e2e2e2 e5c44a 554500 ffe178 abd0b1 ffb4ab 93000a ffdad6
            lightFruitSalad night 171306 241f11 ece2ca ffb692 793100 ffdbcb dfc56d ffb4ab 93000a ffdad6
            monochrome night 131313 1f1f1f e2e2e2 ffffff d4d4d4 000000 e2e2e2 ffb4ab 93000a ffdad6
            lightContent night 15130d 221f18 e8e2d6 fff0c8 f0d36e 6e5a00 defca4 ffb4ab 93000a ffdad6
            darkCmf day f9f9ff eaedfc 2c3241 143a73 23467f bcd0ff 1a3056 9f413a fb877d 570b0b
            darkTonalSpot day faf9fe ededf6 2f323a 495f8b b0c7f9 29406a 685781 a83836 fa746f 6e0a12
            darkVibrant day f7f5ff e4e7ff 232c51 0058ba 6ba0ff 00214e 883c94 b31b25 fb5151 570008
            darkExpressive day f9f9ff e8edff 1e3256 305ea8 a4c1ff 003a7f 006d49 ac3434 f56965 65000b
            darkNeutral day fcf8f9 f0edef 323235 595e6c dee2f2 4c525f 5f5c78 9f403d fe8983 752121
            darkRainbow day f9f9f9 eeeeee 1b1b1b 2f5da8 d8e2ff 0b458e 715574 ba1a1a ffdad6 93000a
            darkFruitSalad day f9f9ff ebedfa 171c25 006879 a8edff 004e5b 435e91 ba1a1a ffdad6 93000a
            darkContent day faf9fe eeedf3 1a1b1f 002454 143a73 86a6e5 3d114b ba1a1a ffdad6 93000a
            darkCmf night 0b0e15 151a24 dfe5f8 7e9edd 23467f bcd0ff 899eca fb877d 4b0205 f07f75
            darkTonalSpot night 0d0e12 171a1f e3e5f0 b6c6ed 425274 d9e3ff efdfff fa746f 871f21 ff9993
            darkVibrant night 020a2f 081642 e0e4ff 84aeff 6ba0ff 00214e fab4ff ff716c 9f0519 ffa8a3
            darkExpressive night 070e1b 0f192c dce5ff a1bcf5 2a4678 bcd0ff aeffd4 ff716c 8a1a1e ff9993
            darkNeutral night 0e0e0f 19191b e7e5e8 c2c6d6 414753 cbd0e0 e7e2ff ee7d77 7f2927 ff9993
            darkRainbow night 131313 1f1f1f e2e2e2 acc7ff 0b458e d8e2ff debcdf ffb4ab 93000a ffdad6
            darkFruitSalad night 0f131c 1c2029 dfe2ef 54d7f2 004e5b a8edff acc7ff ffb4ab 93000a ffdad6
            darkContent night 121317 1e1f24 e3e2e7 acc7ff 143a73 86a6e5 ebb3f7 ffb4ab 93000a ffdad6
            midCmf day f5fbef e6f1df 2a3627 376a34 4d8048 ffffff 456840 9e422c fe8b70 5a1001
            midTonalSpot day f8faf2 ebefe4 2e342b 42683e c2eeb9 355a31 60622d a73b21 fd795a 6e1400
            midVibrant day deffe1 bff5c9 0c361c 006b16 75f572 005a11 00666e b02500 f95630 520c00
            midExpressive day eaffea d3f7d7 0f3a1f 2a6c2a a4ec9a 145919 9b4621 aa371c fa7150 671200
            midNeutral day fcf9f6 efeeea 313330 5a6057 dee5d8 4d544a 4b6550 9e422c fe8b70 742410
            midRainbow day f9f9f9 eeeeee 1b1b1b 296b2a acf4a2 0b5313 38656a ba1a1a ffdad6 93000a
            midFruitSalad day f3fcec e8f1e1 161e14 715c00 ffe17a 554500 3c6838 ba1a1a ffdad6 93000a
            midContent day f8faf2 edefe7 191c18 376934 4f834a 000700 00696d ba1a1a ffdad6 93000a
            midCmf night 0a1009 131c11 dbead4 75ab6e 4d8048 ffffff 82a87a fe8b70 5c1202 ff8f74
            midTonalSpot night 0c0f0b 161b14 e1e8da aed0a6 3d5939 cbedc1 fdfeb9 f97758 85230a ff9b82
            midVibrant night 001205 001f0c cefcd5 75f572 35b83e 002a04 8bf2ff ff7351 b92902 ffd2c8
            midExpressive night 041107 081e0f cceed0 c5f9bb 255023 abdda2 ffb599 fe7453 881f05 ff9b82
            midNeutral night 0e0e0d 191a18 e6e6e1 c2c8bd 424940 ccd2c6 eaffea ed7f64 7e2b17 ff9b82
            midRainbow night 131313 1f1f1f e2e2e2 91d888 0b5313 acf4a2 a0cfd4 ffb4ab 93000a ffdad6
            midFruitSalad night 0e150c 1a2218 dce5d6 e5c449 554500 ffe17a a2d399 ffb4ab 93000a ffdad6
            midContent night 111410 1d201c e1e3dc 9cd593 4f834a 000700 74d6db ffb4ab 93000a ffdad6
        """
    }
}
