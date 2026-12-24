package com.yaz.language.ime

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.yaz.language.feature.home.Heard
import com.yaz.language.feature.home.Phase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The voice keyboard's Cancel: there only while a dictation goes on, and nothing moves when it comes or goes, on the
 * bounds as Material's own test keeps a height
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/androidDeviceTest/kotlin/androidx/compose/material3/TextFieldTest.kt#testTextField_heightDoesNotChange_duringFocusAnimation
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class VoicePanelTest {

    @get:Rule
    val compose = createComposeRule()

    private var cancelled = 0
    private var state by mutableStateOf(ImeState())
    private var font by mutableFloatStateOf(1f)

    private fun draw() = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
            Box(Modifier.testTag("panel")) {
                VoicePanel(state, PanelKeys({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { cancelled++ }))
            }
        }
    }

    private fun show(phase: Phase) {
        state = ImeState(heard = Heard(phase = phase))
        compose.waitForIdle()
    }

    @Test
    fun cancelIsThereOnlyWhileADictationGoesOn() {
        draw()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        var pressed = 0
        for (phase in listOf(Phase.STARTING, Phase.LISTENING, Phase.STOPPING)) {
            show(phase)
            compose.onNodeWithText("Cancel").performClick()
            assertEquals(++pressed, cancelled)
        }
        show(Phase.IDLE)
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        state = ImeState(password = true, heard = Heard(phase = Phase.LISTENING))
        compose.waitForIdle()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test
    fun nothingMovesWhenCancelComesAndGoes() {
        draw()
        for (scale in listOf(1f, 2f)) {
            font = scale
            show(Phase.IDLE)
            val panel = compose.onNodeWithTag("panel").getBoundsInRoot()
            val keys = listOf("Settings", "Return", "Undo", "Backspace")
            val before = keys.map { compose.onNodeWithContentDescription(it).getBoundsInRoot() }
            val mic = compose.onNodeWithContentDescription("Start listening").getBoundsInRoot()
            show(Phase.LISTENING)
            assertEquals(panel, compose.onNodeWithTag("panel").getBoundsInRoot())
            assertEquals(before, keys.map { compose.onNodeWithContentDescription(it).getBoundsInRoot() })
            assertEquals(mic, compose.onNodeWithContentDescription("Stop listening").getBoundsInRoot())
        }
    }
}
