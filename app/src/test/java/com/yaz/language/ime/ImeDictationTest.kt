package com.yaz.language.ime

import android.Manifest
import android.app.Application
import android.text.InputType
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import com.yaz.language.core.VoiceSpeech
import com.yaz.language.core.voice.Dictation
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.feature.home.Phase
import com.yaz.language.heard
import com.yaz.language.idle
import com.yaz.language.listeningRecognizer
import com.yaz.language.pumpUntil
import com.yaz.language.recognize.Problem
import com.yaz.language.systemSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * The voice keyboard's dictation against a field that keeps what it is given (BaseInputConnection), the recognizer's
 * words triggered as Robolectric's own ShadowSpeechRecognizerTest triggers them
 * https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowSpeechRecognizerTest.java
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class ImeDictationTest {

    private val app = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private class Field(app: Application) : BaseInputConnection(View(app), true) {
        val actions = mutableListOf<Int>()
        val text: String get() = editable.toString()
        override fun performEditorAction(actionCode: Int): Boolean {
            actions += actionCode
            return true
        }
    }

    private val field = Field(app)
    private var switchedBack = 0
    private lateinit var speech: VoiceSpeech
    private lateinit var store: SettingsStore

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        speech = systemSpeech(app)
        store = SettingsStore(app)
        store.update { it.copy(imeAutoStart = false, imeSwitchBack = false) }
    }

    @After
    fun tearDown() = scope.cancel()

    private fun keyboard(dictation: Dictation = Dictation(app)): ImeDictation {
        val ime = ImeDictation(app, speech, store, scope, { field }, { switchedBack++ }, dictation)
        ime.fieldStarted(
            EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT
                imeOptions = EditorInfo.IME_ACTION_SEND
            },
            restarting = false,
        )
        return ime
    }

    @Test
    fun aFieldLeftWhileTheWordsAreWrittenOutGetsNothing() {
        val ime = keyboard()
        ime.mic()
        val recognizer = listeningRecognizer()
        ime.mic()
        assertEquals(Phase.STOPPING, ime.state.value.heard.phase)
        ime.fieldFinished()
        assertEquals(Phase.IDLE, ime.state.value.heard.phase)
        recognizer.triggerOnResults(heard("for the field left"))
        idle()
        assertEquals("", field.text)
    }

    @Test
    fun wordsStillGrowingAreNotWrittenSoAKeyNeverDoublesThem() {
        val ime = keyboard()
        ime.mic()
        val recognizer = listeningRecognizer()
        recognizer.triggerOnPartialResults(heard("hello"))
        idle()
        assertEquals("", field.text)
        // a key of the panel: whatever the field holds stays as it is
        field.finishComposingText()
        recognizer.triggerOnPartialResults(heard("hello world"))
        recognizer.triggerOnSegmentResults(heard("hello world"))
        idle()
        assertEquals("hello world", field.text)
    }

    @Test
    fun aKeyboardPutAwayWritesTheHeldPhraseAndSendsNothing() {
        store.update { it.copy(imeAutoSend = true) }
        val ime = keyboard()
        ime.mic()
        val recognizer = listeningRecognizer()
        ime.finishViews(finishingInput = false)
        assertEquals(Phase.STOPPING, ime.state.value.heard.phase)
        recognizer.triggerOnResults(heard("bye"))
        idle()
        assertEquals("bye", field.text)
        assertEquals(emptyList<Int>(), field.actions)
    }

    @Test
    fun anInputFinishedDropsTheHeldPhrase() {
        val ime = keyboard()
        ime.mic()
        val recognizer = listeningRecognizer()
        ime.finishViews(finishingInput = true)
        recognizer.triggerOnResults(heard("bye"))
        idle()
        assertEquals("", field.text)
    }

    // The panel's Cancel, while it listens then while it writes out: the words held are dropped, the keyboard stays even
    // where a dictation ended would bring the previous one back; the recognizer triggered as in
    // https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowSpeechRecognizerTest.java
    @Test
    fun aCancelWritesNothingAndKeepsTheKeyboard() {
        store.update { it.copy(imeSwitchBack = true, imeAutoSend = true) }
        val ime = keyboard()
        for (writingOut in listOf(false, true)) {
            ime.mic()
            val recognizer = listeningRecognizer()
            recognizer.triggerOnPartialResults(heard("not this"))
            idle()
            if (writingOut) ime.mic()
            ime.stop(flush = false)
            assertEquals(Phase.IDLE, ime.state.value.heard.phase)
            assertEquals(null, ime.state.value.heard.note)
            recognizer.triggerOnResults(heard("not this"))
            idle()
            assertEquals("", field.text)
            assertEquals(emptyList<Int>(), field.actions)
            assertEquals(0, switchedBack)
        }
    }

    @Test
    fun aDictationStillEndingIsWaitedFor() {
        val shared = Dictation(app)
        val other = object : Dictation.Listener {
            override fun partial(text: String) = Unit
            override fun committed(text: String) = Unit
            override fun stopped(why: Dictation.Why) = Unit
        }
        shared.start(Dictation.Engine.SYSTEM, Locale.getDefault(), null, other)
        val ime = keyboard(shared)
        ime.mic()
        idle()
        assertEquals(Phase.STARTING, ime.state.value.heard.phase)
        shared.stop(false)
        pumpUntil("listening starts") { ime.state.value.heard.phase == Phase.LISTENING }
    }

    @Test
    fun aLanguageTheRecognizerRefusesLeadsToTheEngines() {
        val ime = keyboard()
        ime.mic()
        listeningRecognizer().triggerOnError(android.speech.SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        idle()
        assertEquals(Problem.ENGINE, ime.state.value.problem)
    }
}
