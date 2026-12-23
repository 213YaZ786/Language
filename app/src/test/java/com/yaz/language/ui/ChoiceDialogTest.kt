package com.yaz.language.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.yaz.language.ui.component.ChoiceDialog
import com.yaz.language.ui.theme.AppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A long list opens with the chosen option in view. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class ChoiceDialogTest {

    @get:Rule
    val rule = createComposeRule()

    // androidx's DialogTest shows a dialog and asserts that its content is displayed
    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui/src/androidDeviceTest/kotlin/androidx/compose/ui/window/DialogTest.kt#dialogTest_isShowingContent
    @Test
    fun dialogTest_isShowingChosenOption() {
        rule.setContent {
            AppTheme {
                ChoiceDialog(title = "Language", options = (1..40).map { it to "Option $it" }, selected = 35, onPick = {}, onDismiss = {})
            }
        }
        rule.onNodeWithText("Option 35").assertIsDisplayed()
    }
}
