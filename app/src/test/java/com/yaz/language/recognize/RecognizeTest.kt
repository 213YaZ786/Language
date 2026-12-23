package com.yaz.language.recognize

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.WindowManager
import com.yaz.language.core.VoiceSpeech
import com.yaz.language.core.voice.SpeechModel
import com.yaz.language.di.appModule
import com.yaz.language.feature.home.Phase
import com.yaz.language.heard
import com.yaz.language.idle
import com.yaz.language.latestRecognizer
import com.yaz.language.listeningRecognizer
import com.yaz.language.pumpUntil
import com.yaz.language.systemSpeech
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.loadKoinModules
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/**
 * The panel an app's mic opens, its recognizer driven as Robolectric's ShadowSpeechRecognizerTest drives it
 * https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowSpeechRecognizerTest.java
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class RecognizeTest {

    private val app = RuntimeEnvironment.getApplication()
    private lateinit var speech: VoiceSpeech

    @Before
    fun setUp() {
        stopKoin()
        // HIDE_OVERLAY_WINDOWS is granted at install; Robolectric grants only what a test grants
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.HIDE_OVERLAY_WINDOWS)
        speech = systemSpeech(app)
        startKoin {
            androidContext(app)
            modules(appModule)
        }
        loadKoinModules(module { single { speech } })
    }

    @After
    fun tearDown() = stopKoin()

    private fun asked(language: Locale = Locale.getDefault()) = Asked(language, 3_000L, null, null)

    private fun model(on: VoiceSpeech = speech) = RecognizeViewModel(app, on)

    @Test
    fun backWhileTheWordsAreWrittenOutHandsNothingBack() {
        val model = model()
        model.start(asked())
        val recognizer = listeningRecognizer()
        recognizer.triggerOnPartialResults(heard("hello"))
        idle()
        model.stop(true)
        assertEquals(Phase.STOPPING, model.heard.value.phase)
        model.stop(false)
        assertEquals(Phase.IDLE, model.heard.value.phase)
        recognizer.triggerOnResults(heard("hello"))
        idle()
        assertNull(model.result.value)
    }

    @Test
    fun aLanguageTheRecognizerLacksLeadsToTheEnginesNotToAnotherTry() {
        val model = model()
        model.start(asked())
        listeningRecognizer().triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        idle()
        assertEquals(Problem.ENGINE, model.problem.value)
    }

    @Test
    fun theAskedLanguageGoesToWhisperWhenItsModelIsThere() {
        val speech = systemSpeech(app, whisperLoaded = true)
        speech.model.chooseSystem()
        File(app.filesDir, "speech").mkdirs()
        speech.model.file.writeBytes(ByteArray(1))
        speech.model.recheck()
        pumpUntil("the model is seen") { speech.model.state.value == SpeechModel.State.Ready }
        val model = model(speech)
        model.start(asked(Locale.FRENCH))
        pumpUntil("an engine is chosen") { model.heard.value.phase != Phase.STARTING }
        assertTrue(model.heard.value.whisper)
    }

    // The panel as an app opens it, in Robolectric's ActivityController https://robolectric.org/activity-lifecycle/
    private fun panel() = Robolectric.buildActivity(
        RecognizeActivity::class.java,
        Intent(app, RecognizeActivity::class.java).setAction(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),
    )

    // Another window in front (paused, still seen): the microphone is cut, nothing is handed back, the words stay, and
    // a tap on the mic goes on after them https://robolectric.org/activity-lifecycle/
    @Test
    fun leavingTheFrontCutsTheMicrophoneAndKeepsTheWords() {
        val controller = panel().setup()
        val activity = controller.get()
        val recognizer = listeningRecognizer()
        pumpUntil("the screen stays on") {
            activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        }
        recognizer.triggerOnPartialResults(heard("hello"))
        idle()
        controller.pause()
        idle()
        assertTrue("the recognizer is let go", recognizer.isDestroyed)
        recognizer.triggerOnResults(heard("hello"))
        controller.stop().restart().start().resume()
        idle()
        assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
        // The tap on the mic, as MainActivityTest calls its activity's private step
        val before = latestRecognizer()
        RecognizeActivity::class.java.getDeclaredMethod("onMic").apply { isAccessible = true }.invoke(activity)
        pumpUntil("listening again") { latestRecognizer() !== before }
        listeningRecognizer().triggerOnResults(heard("again"))
        idle()
        assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
        assertEquals(
            arrayListOf("hello again"),
            shadowOf(activity).resultIntent.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS),
        )
    }

    // The system's question pauses the panel; its answer still starts listening. The request as Robolectric's
    // ShadowActivity keeps it https://robolectric.org/javadoc/latest/org/robolectric/shadows/ShadowActivity.html
    @Test
    fun theMicrophoneAllowedInTheQuestionStartsListening() {
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        val controller = panel().setup()
        val activity = controller.get()
        val asked = shadowOf(activity).lastRequestedPermission
        controller.pause()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        activity.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_GRANTED))
        controller.resume()
        listeningRecognizer()
    }

    // Window.setHideOverlayWindows sets the private flag SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS, hidden, so read
    // back by reflection
    // https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/core/java/android/view/Window.java#setHideOverlayWindows
    @Test
    fun otherAppsOverlaysAreHiddenOverThePanel() {
        val window = panel().create().get().window
        val params = WindowManager.LayoutParams::class.java
        val hide = params.getField("SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS").getInt(null)
        assertTrue(params.getField("privateFlags").getInt(window.attributes) and hide != 0)
    }
}
