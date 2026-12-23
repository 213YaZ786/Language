package com.yaz.language.recognize

import android.app.Application
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.yaz.language.feature.home.Heard
import com.yaz.language.feature.home.Phase
import com.yaz.language.processtext.PanelSheet
import com.yaz.language.processtext.Ui
import com.yaz.language.ui.glass.LocalGlass
import com.yaz.language.ui.glass.rememberGlassLook
import com.yaz.language.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * The panels as TalkBack meets them: one named scrim action beside the sheet, the sheet with none of its own, as
 * ModalBottomSheet's tests check its scrim
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/androidDeviceTest/kotlin/androidx/compose/material3/ModalBottomSheetTest.kt
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class PanelSemanticsTest {

    @get:Rule
    val compose = createComposeRule()

    private var cancelled = 0

    private fun draw(body: @Composable () -> Unit) = compose.setContent {
        AppTheme {
            val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)
            CompositionLocalProvider(LocalGlass provides look) { body() }
        }
    }

    @Test
    fun theDictationPanelsScrimIsItsOneUnnamedSurface() {
        draw {
            RecognizePanel(
                shown = MutableTransitionState(true),
                asked = Asked(Locale.ENGLISH, 3_000L, null, null),
                heard = Heard(),
                problem = null,
                onMic = {},
                onAction = {},
                onCancel = { cancelled++ },
            )
        }
        // the scrim and the mic: nothing else takes a tap, the sheet included
        compose.onAllNodes(hasClickAction()).assertCountEquals(2)
        compose.onNodeWithContentDescription("Cancel").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, cancelled)
    }

    @Test
    fun theTranslationPanelsScrimIsNamedToo() {
        draw {
            PanelSheet(
                shown = MutableTransitionState(true),
                state = Ui.NotRecognised,
                note = null,
                clipped = false,
                canReplace = false,
                onCopy = {},
                onReplace = {},
                onShare = {},
                onListen = {},
                onOpen = {},
                onRetry = {},
                onCancel = { cancelled++ },
            )
        }
        // the scrim and "Open in Language"
        compose.onAllNodes(hasClickAction()).assertCountEquals(2)
        compose.onNodeWithContentDescription("Close").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, cancelled)
    }

    // Material 3's TextFieldTest keeps a field's height through a change and checks it on the bounds; the sheet is
    // anchored at the bottom, so its caption standing still is its height unchanged
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/androidDeviceTest/kotlin/androidx/compose/material3/TextFieldTest.kt#testTextField_heightDoesNotChange_duringFocusAnimation
    @Test
    fun testRecognizePanel_heightDoesNotChange_withWords() {
        var heard by mutableStateOf(Heard(phase = Phase.LISTENING))
        draw {
            RecognizePanel(
                shown = MutableTransitionState(true),
                asked = Asked(Locale.ENGLISH, 3_000L, null, "Say something"),
                heard = heard,
                problem = null,
                onMic = {},
                onAction = {},
                onCancel = {},
            )
        }
        val top = compose.onNodeWithText("Say something").getBoundsInRoot().top
        heard = heard.copy(committed = "a table for two this evening by the window if possible ".repeat(20))
        compose.onNodeWithText("Say something").getBoundsInRoot().top.assertIsEqualTo(top, "the sheet's caption")
    }

    @Test
    fun aCutTextIsNeverReplaced() {
        draw {
            PanelSheet(
                shown = MutableTransitionState(true),
                state = Ui.Done("French", "English", "en", "Hello", "Bonjour"),
                note = null,
                clipped = true,
                canReplace = true,
                onCopy = {},
                onReplace = {},
                onShare = {},
                onListen = {},
                onOpen = {},
                onRetry = {},
                onCancel = {},
            )
        }
        compose.onNodeWithText("Replace").assertDoesNotExist()
        compose.onNodeWithText("Copy").assertExists()
    }
}
