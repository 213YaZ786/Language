package com.yaz.language.screenshot

import android.app.Application
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.language.core.VoiceSpeech
import com.yaz.language.core.voice.Dictation
import com.yaz.language.core.voice.Whisper
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.feature.home.Heard
import com.yaz.language.feature.home.PICK_NONE
import com.yaz.language.feature.home.PICK_SOURCE
import com.yaz.language.feature.home.PICK_TARGET
import com.yaz.language.feature.home.Phase
import com.yaz.language.feature.home.noteFor
import com.yaz.language.ime.ImeState
import com.yaz.language.ime.PanelKeys
import com.yaz.language.ime.VoicePanel
import com.yaz.language.processtext.PanelLanguages
import com.yaz.language.processtext.PanelSheet
import com.yaz.language.processtext.Ui
import com.yaz.language.recognize.Asked
import com.yaz.language.recognize.Problem
import com.yaz.language.recognize.RecognizePanel
import com.yaz.language.share.TimedSegment
import com.yaz.language.share.Transcript
import com.yaz.language.share.TranscribeViewModel
import com.yaz.language.share.TranscriptScreen
import com.yaz.language.translate.Language
import com.yaz.language.translate.Script
import com.yaz.language.ui.glass.LocalGlass
import com.yaz.language.ui.glass.rememberGlassLook
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/**
 * The text panel ("Translate" in an app's text selection) as drawn on a phone and a tablet, by day and by night, with
 * fixed data. Written as SMS's PersonPageScreenshotTest
 * https://github.com/213YaZ786/SMS/blob/main/app/src/test/java/com/yaz/sms/feature/thread/PersonPageScreenshotTest.kt
 * (the capture itself is ScreenshotBase's): a translation with Replace, one cut at the cap, a language to get, a text
 * not recognised, a failure.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class PanelScreenshotTest : ScreenshotBase() {

    private val done = Ui.Done(
        to = "English", toCode = "en",
        translated = "Hello, how are you? I would like a table for two, please.",
        source = "Bonjour, comment allez-vous ? Je voudrais une table pour deux, s'il vous plaît."
    )

    private val english = Language("en", "English", "English", Script.LATIN)
    private val french = Language("fr", "French", "French", Script.LATIN)
    private val german = Language("de", "German", "German", Script.LATIN)
    private val arabic = Language("ar", "Arabic", "Arabic", Script.ARABIC)

    // French found in the text, English and German on the phone beside it
    private val pills = PanelLanguages(
        source = null, detected = french, to = english,
        fromLanguages = listOf(english, french, german), toLanguages = listOf(english, german)
    )

    // Shown from the first frame: the slide in is the activity's, not the content's.
    @Composable
    private fun Panel(
        state: Ui, clipped: Boolean = false, canReplace: Boolean = false, note: String? = null,
        languages: PanelLanguages? = pills, picker: Int = PICK_NONE
    ) = PanelSheet(
        shown = MutableTransitionState(true), state = state, note = note, clipped = clipped, canReplace = canReplace,
        onCopy = {}, onReplace = {}, onShare = {}, onListen = {}, onOpen = {}, onRetry = {}, onCancel = {},
        languages = languages, picker = picker
    )

    // Each sheet's look as its activity gives it (ProcessTextActivity.Panel, RecognizeActivity.Panel): non quiet glass
    // and no ground of its own, the window being clear over the app that asked
    private val sheet: @Composable (content: @Composable () -> Unit) -> Unit = { content ->
        val look = rememberGlassLook(MaterialTheme.colorScheme, true)
        CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) { content() }
    }

    @Test
    fun translated() = capture("panel_translated", frame = sheet) { Panel(done, canReplace = true) }

    @Test
    fun cutAtTheCap() = capture("panel_cut_at_cap", frame = sheet) { Panel(done, clipped = true) }

    @Test
    fun languageToGet() = capture("panel_language_to_get", frame = sheet) {
        Panel(Ui.Missing("Arabic", "ar"), languages = pills.copy(detected = arabic))
    }

    @Test
    fun notRecognised() = capture("panel_not_recognised", frame = sheet) {
        Panel(Ui.NotRecognised, languages = pills.copy(detected = null, toLanguages = listOf(english, french, german)))
    }

    @Test
    fun failed() = capture("panel_failed", frame = sheet) { Panel(Ui.Failed) }

    // The panel's other states, from the cases above
    // https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/test/java/com/yaz/language/screenshot/PanelScreenshotTest.kt#PanelScreenshotTest
    private val phone = listOf("phone" to "w411dp-h914dp-420dpi")

    @Test
    fun translatedAgain() = capture("panel_translated_again", screens = phone, frame = sheet) {
        Panel(Ui.Working(done), canReplace = true, languages = pills.copy(source = german, detected = null))
    }

    @Test
    fun copied() = capture("panel_copied", screens = phone, frame = sheet) { Panel(done, canReplace = true, note = "Copied") }

    @Test
    fun sourceList() = capture("panel_source_list", window = true, screens = phone, frame = sheet) { Panel(done, picker = PICK_SOURCE) }

    @Test
    fun targetList() = capture("panel_target_list", window = true, screens = phone, frame = sheet) { Panel(done, picker = PICK_TARGET) }

    @Test
    fun translatedHugeFont() = capture("panel_huge_font", screens = phone, frame = sheet) {
        DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) { Panel(done, canReplace = true) }
    }

    @Test
    fun translatedNarrow() = capture("panel_narrow", screens = listOf("phone320" to "w320dp-h640dp-420dpi"), frame = sheet) {
        Panel(done, canReplace = true)
    }

    @Test
    fun translatedRightToLeft() = capture("panel_rtl", screens = listOf("phone" to "ar-ldrtl-w411dp-h914dp-420dpi"), frame = sheet) {
        Panel(done, canReplace = true, languages = pills.copy(source = arabic, detected = null))
    }

    // The dictation sheet, the voice keyboard and a shared sound's words, one picture of each state, as Now in
    // Android's topAppBar_multipleThemes draws a component
    // https://github.com/android/nowinandroid/blob/main/core/designsystem/src/test/kotlin/com/google/samples/apps/nowinandroid/core/designsystem/TopAppBarScreenshotTests.kt#topAppBar_multipleThemes
    private val heard = Heard(phase = Phase.LISTENING, committed = "Je voudrais réserver une table pour deux, ce soir vers vingt heures,", partial = "près de la fenêtre")

    @Composable
    private fun Recognize(heard: Heard, problem: Problem? = null) = RecognizePanel(
        shown = MutableTransitionState(true), asked = Asked(Locale.FRANCE, 3_000L, null, "Say something"),
        heard = heard, problem = problem, onMic = {}, onAction = {}, onCancel = {}
    )

    @Test
    fun recognizeListening() = capture("recognize_listening", frame = sheet) { Recognize(heard) }

    @Test
    fun recognizeFailed() = capture("recognize_failed", frame = sheet) { Recognize(Heard(note = "No speech model on the phone"), Problem.ENGINE) }

    // The largest font, as Now in Android's topAppBar_hugeFont sets it
    // https://github.com/android/nowinandroid/blob/main/core/designsystem/src/test/kotlin/com/google/samples/apps/nowinandroid/core/designsystem/TopAppBarScreenshotTests.kt#topAppBar_hugeFont
    // not ported: topAppBar_multipleThemes, NiaTopAppBarExample (in app/src/test/java/com/yaz/language/screenshot/ScreenshotBase.kt#capture)
    @Test
    fun recognizeHugeFont() = capture("recognize_huge_font", screens = listOf("phone" to "w411dp-h914dp-420dpi"), frame = sheet) {
        DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) { Recognize(heard) }
    }

    // A narrow phone, its window set by its qualifiers as Now in Android's captureForDevice sets a device spec
    // https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
    @Test
    fun recognizeNarrow() = capture("recognize_narrow", screens = listOf("phone320" to "w320dp-h640dp-420dpi"), frame = sheet) { Recognize(heard) }

    // The voice keyboard at the foot of the window, where the input method's window stands
    private val foot: @Composable (content: @Composable () -> Unit) -> Unit = { content ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { content() }
    }

    private val keys = PanelKeys({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})

    @Test
    fun voiceKeyboardListening() = capture("voice_listening", frame = foot) { VoicePanel(ImeState(heard = heard), keys) }

    @Test
    fun voiceKeyboardNoEngine() = capture("voice_no_engine", frame = foot) { VoicePanel(ImeState(problem = Problem.ENGINE), keys) }

    // Every state of the voice keyboard as it is, on the two devices and at 360 dp, then in the largest font
    // https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/test/java/com/yaz/language/screenshot/PanelScreenshotTest.kt#recognizeHugeFont
    // not ported: recognizeHugeFont (in PanelScreenshotTest.kt#recognizeHugeFont)
    private fun voiceKeyboard(name: String, state: ImeState) {
        capture(
            "voice_keyboard_$name",
            screens = listOf("phone" to "w411dp-h914dp-420dpi", "tablet" to "w1280dp-h800dp-320dpi", "phone360" to "w360dp-h640dp-420dpi"),
            frame = foot
        ) { VoicePanel(state, keys) }
        capture("voice_keyboard_${name}_huge_font", screens = phone, frame = foot) {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) { VoicePanel(state, keys) }
        }
    }

    @Test
    fun voiceKeyboardStates() {
        voiceKeyboard("idle", ImeState())
        voiceKeyboard("listening", ImeState(heard = heard.copy(level = 6f)))
        voiceKeyboard("writing_out", ImeState(heard = heard.copy(phase = Phase.STOPPING)))
        voiceKeyboard("microphone_refused", ImeState(heard = Heard(note = noteFor(Dictation.Why.NO_MICROPHONE_RIGHT)), problem = Problem.MICROPHONE))
        voiceKeyboard("password", ImeState(password = true))
    }

    // The screen's own model, its state set as the writing would
    @Composable
    private fun Words(state: Transcript) {
        val model = remember {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val model = TranscribeViewModel(app, VoiceSpeech(app, SettingsStore(app), false))
            val flow = TranscribeViewModel::class.java.getDeclaredField("_transcript").apply { isAccessible = true }.get(model)
            @Suppress("UNCHECKED_CAST")
            (flow as MutableStateFlow<Transcript>).value = state
            model
        }
        TranscriptScreen(model, onEngine = {})
    }

    @Test
    fun transcriptWriting() = capture("transcript_writing", frame = { Ground(it) }) {
        Words(Transcript(Transcript.Step.WRITING, text = done.source.repeat(12), durationMs = 720_000, positionMs = 150_000))
    }

    // Its words came with their times: the third button stands
    private val timed = Transcript(
        Transcript.Step.DONE, text = done.source, durationMs = 8_000, positionMs = 8_000,
        segments = listOf(TimedSegment(0, 8_000, done.source, listOf(Whisper.Word(done.source, 0, 8_000)))),
        name = "Interview.m4a",
    )

    @Test
    fun transcriptDone() = capture("transcript_done", frame = { Ground(it) }) { Words(timed) }

    // The words finished in the largest font, on a narrow phone, their formats and a file refused, from the cases above
    // https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/test/java/com/yaz/language/screenshot/PanelScreenshotTest.kt#PanelScreenshotTest
    @Test
    fun transcriptDoneHugeFont() = capture("transcript_done_huge_font", screens = phone, frame = { Ground(it) }) {
        DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) { Words(timed) }
    }

    @Test
    fun transcriptDoneNarrow() = capture("transcript_done_narrow", screens = listOf("phone320" to "w320dp-h640dp-420dpi"), frame = { Ground(it) }) {
        Words(timed)
    }

    // Both at once, the hardest place for the three buttons
    @Test
    fun transcriptDoneNarrowHugeFont() = capture("transcript_done_narrow_huge_font", screens = listOf("phone320" to "w320dp-h640dp-420dpi"), frame = { Ground(it) }) {
        DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) { Words(timed) }
    }

    @Test
    fun transcriptFormats() = capture("transcript_formats", window = true, screens = phone, frame = { Ground(it) }, interact = {
        compose.onNodeWithText("Subtitles").performClick()
        compose.waitForIdle()
    }) { Words(timed) }

    @Test
    fun transcriptNotSaved() = capture("transcript_not_saved", screens = phone, frame = { Ground(it) }) {
        Words(timed.copy(save = Transcript.SaveResult.FAILED))
    }

    // A sound that cannot be read, from the case above
    // https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/test/java/com/yaz/language/screenshot/PanelScreenshotTest.kt#PanelScreenshotTest
    @Test
    fun transcriptFailed() = capture("transcript_failed", frame = { Ground(it) }) { Words(Transcript(Transcript.Step.UNREADABLE)) }
}
