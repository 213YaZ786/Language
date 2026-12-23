package com.yaz.language.ui

import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.yaz.language.ui.component.CHOSEN_DISTANCE
import com.yaz.language.ui.component.LABEL_CONTRAST
import com.yaz.language.ui.component.ZoneSurface
import com.yaz.language.ui.component.calculateContrast
import com.yaz.language.ui.component.chosenWash
import com.yaz.language.ui.component.distanceEuclidean
import com.yaz.language.ui.glass.LocalGlass
import com.yaz.language.ui.glass.glassGround
import com.yaz.language.ui.glass.glassLookOf
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// A chosen zone is seen as chosen: ZoneSurface(accent = true) and ZoneSurface(accent = false) side by side in the app's
// glass look, their pixels at least CHOSEN_DISTANCE apart and the chosen one's text at LABEL_CONTRAST, on every
// palette, by day and by night. The screen captured as Roborazzi's composeDialog captures it, read by its pixels.
// https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class ChosenZoneTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf<ColorScheme?>(null)
    private var chosenCentre = Offset.Zero
    private var unchosenCentre = Offset.Zero
    private var chosenText = Color.Unspecified

    @OptIn(ExperimentalRoborazziApi::class)
    private fun assertChosenStandsOut(palettes: Map<String, ColorScheme>) {
        compose.activity.setContent {
            val scheme = shown ?: return@setContent
            val look = glassLookOf(scheme, quiet = true)
            MaterialTheme(colorScheme = scheme) {
                CompositionLocalProvider(LocalGlass provides look) {
                    Box(Modifier.fillMaxSize().glassGround(look, scheme.background)) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp)) {
                            for (chosen in listOf(true, false)) {
                                ZoneSurface(
                                    Modifier.weight(1f).height(120.dp).onGloballyPositioned {
                                        if (chosen) chosenCentre = it.boundsInRoot().center
                                        else unchosenCentre = it.boundsInRoot().center
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    accent = chosen
                                ) {
                                    if (chosen) chosenText = LocalContentColor.current
                                }
                            }
                        }
                    }
                }
            }
        }
        val faults = palettes.mapNotNull { (name, scheme) ->
            shown = scheme
            compose.waitForIdle()
            val picture = File.createTempFile("screen", ".png")
            picture.delete()
            captureScreenRoboImage(picture, RoborazziOptions(taskType = RoborazziTaskType.Record))
            assertTrue("no picture", picture.length() > 0)
            val bitmap = BitmapFactory.decodeFile(picture.path)
            picture.delete()
            fun read(at: Offset) = Color(bitmap.getPixel(at.x.toInt(), at.y.toInt()))
            val chosen = read(chosenCentre)
            val distance = distanceEuclidean(chosen, read(unchosenCentre))
            val contrast = calculateContrast(chosenText, chosen)
            val line = "$name: distance %.1f, contrast %.1f".format(distance, contrast)
            println(line)
            line.takeIf { distance < CHOSEN_DISTANCE || contrast < LABEL_CONTRAST }
        }
        assertTrue(faults.joinToString("; "), faults.isEmpty())
    }

    private fun grey(scheme: ColorScheme, primary: Long, container: Long, onContainer: Long) = scheme.copy(
        primary = Color(primary),
        primaryContainer = Color(container),
        onPrimaryContainer = Color(onContainer),
        secondaryContainer = Color(container),
        onSecondaryContainer = Color(onContainer),
        tertiaryContainer = Color(container),
        onTertiaryContainer = Color(onContainer)
    )

    @Test
    fun byDay() {
        val phone = dynamicLightColorScheme(compose.activity)
        assertChosenStandsOut(
            mapOf(
                "phone light" to phone,
                "baseline light" to lightColorScheme(),
                "grey light" to grey(phone, 0xFF5E5E5E, 0xFFE2E2E2, 0xFF1B1B1B)
            )
        )
    }

    @Test
    fun byNight() {
        val phone = dynamicDarkColorScheme(compose.activity)
        assertChosenStandsOut(
            mapOf(
                "phone dark" to phone,
                "baseline dark" to darkColorScheme(),
                "grey dark" to grey(phone, 0xFFC6C6C6, 0xFF474747, 0xFFE2E2E2)
            )
        )
    }

    // A vivid palette (Launcher's own light scheme) keeps the look's accentTint.
    @Test
    fun vividKeepsTheAccentTint() {
        val scheme = lightColorScheme(
            primary = Color(0xFF006B58),
            primaryContainer = Color(0xFF71EECB),
            onPrimaryContainer = Color(0xFF002019),
            background = Color(0xFFF7FAF9),
            surface = Color(0xFFF7FAF9),
            surfaceContainer = Color(0xFFEDF0EE)
        )
        val look = glassLookOf(scheme, quiet = true)
        assertEquals(look.accentTint, chosenWash(look, scheme))
    }
}
