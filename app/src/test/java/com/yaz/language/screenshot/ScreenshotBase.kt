package com.yaz.language.screenshot

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.yaz.language.navigation.ReadableScroll
import com.yaz.language.ui.checkScreen
import com.yaz.language.ui.glass.LocalGlass
import com.yaz.language.ui.glass.glassGround
import com.yaz.language.ui.glass.rememberGlassLook
import com.yaz.language.ui.theme.AppTheme
import org.junit.Rule
import org.robolectric.RuntimeEnvironment

/**
 * What every screenshot test of this app shares: a screen drawn on a phone and a tablet, by day and by night, and
 * compared with the pictures kept in src/test/screenshots. Taken from Now in Android's captureForDevice
 * (https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt):
 * the screen's size set through Robolectric's qualifiers, inspection mode on, one picture each; and written as SMS's
 * PersonPageScreenshotTest (this family's model)
 * https://github.com/213YaZ786/SMS/blob/main/app/src/test/java/com/yaz/sms/feature/thread/PersonPageScreenshotTest.kt
 * The frame around the screen is AppSurface's (the theme, glass look and ground), which needs an activity's window
 * bars, so it is rebuilt here without them.
 */
abstract class ScreenshotBase {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    // Now in Android's DefaultTestDevices, phone and tablet.
    private val devices = listOf(
        "phone" to "w411dp-h914dp-420dpi",
        "tablet" to "w1280dp-h800dp-320dpi"
    )

    private var pictures = 0

    private val options = RoborazziOptions(
        // Pixel-perfect, as Now in Android's DefaultRoborazziOptions: a word changed is a change.
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
    )

    // As captureForDevice: the qualifiers first, then the content set on the activity again; [interact] taps what the
    // picture should show opened, once the screen has settled. [screens] are the windows drawn (the edge ones: narrow,
    // right to left), [frame] what the app draws around [body]; every picture then goes through the common checks
    // (checkScreen, ui/ScreenChecks.kt). [window] takes every window, a dialog's too, with Roborazzi's
    // captureScreenRoboImage.
    @OptIn(ExperimentalRoborazziApi::class)
    protected fun capture(
        name: String,
        interact: () -> Unit = {},
        window: Boolean = false,
        screens: List<Pair<String, String>> = devices,
        frame: @Composable (content: @Composable () -> Unit) -> Unit = { content -> Screen(content) },
        body: @Composable () -> Unit
    ) {
        screens.forEach { (device, qualifiers) ->
            listOf(false, true).forEach { night ->
                RuntimeEnvironment.setQualifiers(qualifiers)
                // The system's night too: the voice keyboard reads it itself.
                RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
                // The activity keeps the saved state of the screen drawn before (a section opened, a scroll): a key per
                // picture gives each its own, so a tap in one does not decide the next.
                val picture = pictures++
                compose.activity.setContent {
                    CompositionLocalProvider(LocalInspectionMode provides true) {
                        AppTheme(darkTheme = night) { key(picture) { frame(body) } }
                    }
                }
                compose.waitForIdle()
                interact()
                val path = "src/test/screenshots/${name}_${device}_${if (night) "dark" else "light"}.png"
                if (window) captureScreenRoboImage(path, roborazziOptions = options)
                else compose.onRoot().captureRoboImage(path, roborazziOptions = options)
                checkScreen(path)
            }
        }
    }

    // The app's own look, quiet glass and its ground, as ui/theme/AppSurface.kt sets it.
    @Composable
    protected fun Ground(content: @Composable () -> Unit) {
        val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)
        CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) { content() }
        }
    }

    // As LanguageApp wraps every route: the ground, and the readable column on a wide window.
    @Composable
    private fun Screen(content: @Composable () -> Unit) = Ground { ReadableScroll { content() } }
}
