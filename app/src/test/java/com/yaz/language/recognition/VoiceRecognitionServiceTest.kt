package com.yaz.language.recognition

import android.Manifest
import android.app.Application
import android.content.AttributionSource
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.yaz.language.core.VoiceSpeech
import com.yaz.language.core.voice.Dictation
import com.yaz.language.core.voice.Whisper
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.di.appModule
import com.yaz.language.answerSupport
import com.yaz.language.idle
import com.yaz.language.latestRecognizer
import com.yaz.language.pumpUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.loadKoinModules
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.lang.reflect.Proxy

/**
 * The service as a caller drives it: its Callback built over a listener that records what it is told, the recognizer
 * as Robolectric's ShadowSpeechRecognizerTest drives it
 * https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowSpeechRecognizerTest.java
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class VoiceRecognitionServiceTest {

    private val app = RuntimeEnvironment.getApplication()
    private val told = mutableListOf<String>()

    /** The words given, in the order they came. */
    private val texts = mutableListOf<String>()
    private lateinit var speech: VoiceSpeech
    private lateinit var service: VoiceRecognitionService

    @Before
    fun setUp() {
        stopKoin()
        startKoin {
            androidContext(app)
            modules(appModule)
        }
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        // Not yet told what the phone hears: the service has to ask, and a caller can act while it does
        speech = VoiceSpeech(app, SettingsStore(app))
        loadKoinModules(module { single { speech } })
        pumpUntil("the first ask") { latestRecognizer() != null }
        service = Robolectric.buildService(VoiceRecognitionService::class.java).create().get()
    }

    @After
    fun tearDown() = stopKoin()

    private fun callback(): RecognitionService.Callback {
        val listenerClass = Class.forName("android.speech.IRecognitionListener")
        val token = Binder()
        val listener = Proxy.newProxyInstance(listenerClass.classLoader, arrayOf(listenerClass)) { proxy, method, args ->
            when (method.name) {
                "asBinder" -> token
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.get(0)
                "onError" -> { told += "onError ${args!![0]}"; null }
                "onRmsChanged" -> null
                else -> {
                    told += method.name
                    (args?.firstOrNull() as? Bundle)?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.let { texts += it.first() }
                    null
                }
            }
        }
        return RecognitionService.Callback::class.java
            .getDeclaredConstructor(RecognitionService::class.java, listenerClass, AttributionSource::class.java)
            .apply { isAccessible = true }
            .newInstance(service, listener, AttributionSource.Builder(android.os.Process.myUid()).build())
    }

    private fun call(name: String, vararg args: Any) {
        val method = VoiceRecognitionService::class.java.declaredMethods.single { it.name == name && it.parameterCount == args.size }
        method.isAccessible = true
        method.invoke(service, *args)
    }

    private fun listen() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)

    /** Lets the engine be asked about, and gives the recognizer asked. */
    private fun startAndWaitForTheAsk(callback: RecognitionService.Callback): SpeechRecognizer {
        val first = latestRecognizer()
        call("onStartListening", listen(), callback)
        pumpUntil("the service asks") { latestRecognizer() !== first }
        return latestRecognizer()!!
    }

    private fun answerAndSettle(asked: SpeechRecognizer) {
        answerSupport(asked)
        pumpUntil("the answer is in") { speech.model.system.value }
        repeat(10) { idle(); Thread.sleep(10) }
    }

    @Test
    fun aCancelWhileTheEngineIsAskedOpensNoMicrophone() {
        val callback = callback()
        val asked = startAndWaitForTheAsk(callback)
        call("onCancel", callback)
        answerAndSettle(asked)
        assertSame("no recognizer was made to listen", asked, latestRecognizer())
        assertEquals(emptyList<String>(), told)
    }

    @Test
    fun aStopBeforeTheStartEndsTheSessionWithNothingSaid() {
        val callback = callback()
        val asked = startAndWaitForTheAsk(callback)
        call("onStopListening", callback)
        answerAndSettle(asked)
        assertSame(asked, latestRecognizer())
        assertEquals(listOf("onError ${SpeechRecognizer.ERROR_NO_MATCH}"), told)
    }

    /** The session the service holds, as the dictation's listener. */
    private fun session(): Dictation.Listener =
        VoiceRecognitionService::class.java.getDeclaredField("session").apply { isAccessible = true }.get(service) as Dictation.Listener

    @Test
    fun speechBeginsAndEndsWithTheDetectorNotWithTheWords() {
        call("onStartListening", listen(), callback())
        val session = session()
        session.beginningOfSpeech()
        session.endOfSpeech()
        assertEquals(listOf("onBeginningOfSpeech", "onEndOfSpeech"), told)
        session.committed("hello")
        session.stopped(Dictation.Why.SILENCE)
        assertEquals(listOf("onBeginningOfSpeech", "onEndOfSpeech", "onResults"), told)
    }

    /** The words a caller gets for [phrases], said in French. */
    private fun given(on: Boolean, vararg phrases: String, ask: Intent.() -> Unit = {}): List<String> {
        val store: SettingsStore = GlobalContext.get().get()
        store.update { it.copy(spokenPunctuation = on) }
        texts.clear()
        call("onStartListening", listen().putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR").apply(ask), callback())
        idle()
        val session = session()
        phrases.forEach { session.committedWords(it, listOf(Whisper.Word(it, 0, 500))) }
        session.stopped(Dictation.Why.SILENCE)
        return texts.toList()
    }

    private val phrases = arrayOf("Bonjour virgule Paul.", "À la ligne.", "Tu viens", "point d'interrogation", "Pardon", "Efface ça.")

    // The marks and the commands said by name, the cases of
    // https://raw.githubusercontent.com/overpolish/screenwide/HEAD/src-tauri/crates/dictation/src/commands/tests.rs#each_language_takes_its_own_commands
    @Test
    fun theMarksSaidByNameAreWrittenOverTheWholeResult() =
        assertEquals(listOf("Bonjour, Paul.\nTu viens?"), given(true, *phrases))

    @Test
    fun offNotOneCharacterChanges() {
        assertEquals(listOf(phrases.joinToString(" ")), given(false, *phrases))
        assertEquals(phrases.toList(), given(false, *phrases) { putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SEGMENTED_SESSION) })
    }

    // A segment given cannot be taken back: the command is only not written
    @Test
    fun eachSegmentHasItsOwnMarks() = assertEquals(
        listOf("Bonjour, Paul.", "\n", "Tu viens", "?", "Pardon"),
        given(true, *phrases) { putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SEGMENTED_SESSION) },
    )

    @Test
    fun wordsAskedWithTheirTimesStayTheWordsSaid() = assertEquals(
        listOf(phrases.joinToString(" ")),
        given(true, *phrases) { putExtra(RecognizerIntent.EXTRA_REQUEST_WORD_TIMING, true) },
    )

    @Test
    fun aFailedMicrophoneIsAnAudioError() {
        call("onStartListening", listen(), callback())
        session().stopped(Dictation.Why.FAILED)
        assertEquals(listOf("onError ${SpeechRecognizer.ERROR_AUDIO}"), told)
    }
}
