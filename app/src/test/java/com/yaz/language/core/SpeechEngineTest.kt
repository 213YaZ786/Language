package com.yaz.language.core

import android.Manifest
import android.app.Application
import com.yaz.language.core.voice.Dictation
import com.yaz.language.idle
import com.yaz.language.listeningRecognizer
import com.yaz.language.pumpUntil
import com.yaz.language.systemSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/**
 * Which engine hears which language, and what the phone's recognizer passes on, driven as Robolectric's
 * ShadowSpeechRecognizerTest drives the recognizer
 * https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowSpeechRecognizerTest.java
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class SpeechEngineTest {

    private val app = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() = shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)

    private fun engine(speech: VoiceSpeech, language: Locale): Dictation.Engine? {
        var answer: Result<Dictation.Engine?>? = null
        CoroutineScope(Dispatchers.Unconfined).launch { answer = runCatching { speech.engine(language) } }
        pumpUntil("an engine") { answer != null }
        return answer!!.getOrThrow()
    }

    /** The phone's recognizer chosen, and a whisper model on the phone. */
    private fun speech(whisper: Boolean): VoiceSpeech {
        val speech = systemSpeech(app, whisperLoaded = whisper)
        speech.model.chooseSystem()
        File(app.filesDir, "speech").mkdirs()
        speech.model.file.writeBytes(ByteArray(1))
        speech.model.recheck()
        pumpUntil("the model is seen") { speech.model.state.value == com.yaz.language.core.voice.SpeechModel.State.Ready }
        return speech
    }

    @Test
    fun aLanguageThePhonesRecognizerWasNotAskedAboutGoesToWhisper() {
        val speech = speech(whisper = true)
        assertEquals(Dictation.Engine.SYSTEM, engine(speech, Locale.getDefault()))
        assertEquals(Dictation.Engine.WHISPER, engine(speech, Locale.FRENCH))
    }

    @Test
    fun withoutWhisperThePhonesRecognizerIsStillTried() {
        assertEquals(Dictation.Engine.SYSTEM, engine(speech(whisper = false), Locale.FRENCH))
    }

    @Test
    fun theRecognizersEndOfSpeechReachesTheListenerAndACancelSilencesIt() {
        val told = mutableListOf<String>()
        val listener = object : Dictation.Listener {
            override fun partial(text: String) = Unit
            override fun committed(text: String) = Unit
            override fun stopped(why: Dictation.Why) { told += "stopped" }
            override fun endOfSpeech() { told += "end" }
        }
        val dictation = Dictation(app)
        dictation.start(Dictation.Engine.SYSTEM, Locale.getDefault(), null, listener)
        val recognizer = listeningRecognizer()
        recognizer.triggerOnEndOfSpeech()
        idle()
        assertEquals(listOf("end"), told)
        dictation.stop(false)
        recognizer.triggerOnEndOfSpeech()
        idle()
        assertEquals(listOf("end"), told)
    }
}
