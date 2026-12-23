package com.yaz.language.feature.home

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.yaz.language.translate.Language
import com.yaz.language.translate.Script
import com.yaz.language.ui.glass.LocalGlass
import com.yaz.language.ui.glass.rememberGlassLook
import com.yaz.language.ui.theme.AppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home on a phone: what comes and goes around the field leaves it where it is. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class HomeLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    private val english = Language("en", "English", "English", Script.LATIN)
    private val french = Language("fr", "French", "French", Script.LATIN)

    // Material 3's TextFieldTest keeps a field's height through a change and checks it on the bounds
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/androidDeviceTest/kotlin/androidx/compose/material3/TextFieldTest.kt#testTextField_heightDoesNotChange_duringFocusAnimation
    @Test
    fun testHomeTextField_doesNotMove_whenTheChipAppears() {
        var ui by mutableStateOf(TranslateUi(languages = listOf(english, french), onPhone = setOf("en", "fr"), source = english, target = french))
        compose.setContent {
            AppTheme {
                val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)
                CompositionLocalProvider(LocalGlass provides look) {
                    HomeContent(
                        ui = ui, input = "Bonjour, comment allez-vous ?", heard = Heard(), clipped = false, hasClipboardText = true,
                        speaking = false, noVoice = false,
                        onModels = {}, onSettings = {}, onSource = {}, onTarget = {}, onSwap = {}, onInput = {}, onPaste = {},
                        onMic = {}, onClear = {}, onDetected = {}, onCopy = {}, onListen = {}, onShare = {}, onGet = {}, onCancel = {}
                    )
                }
            }
        }
        val before = compose.onNode(hasSetTextAction()).getBoundsInRoot()
        ui = ui.copy(detected = french)
        compose.onNodeWithText("Detected: French, translate from French").assertExists()
        val after = compose.onNode(hasSetTextAction()).getBoundsInRoot()
        after.top.assertIsEqualTo(before.top, "the field's top")
        after.bottom.assertIsEqualTo(before.bottom, "the field's bottom")
    }
}
