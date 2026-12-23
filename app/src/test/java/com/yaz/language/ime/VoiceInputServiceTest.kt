package com.yaz.language.ime

import android.Manifest
import android.app.Application
import android.provider.Settings
import com.yaz.language.MainActivity
import com.yaz.language.di.appModule
import com.yaz.language.pumpUntil
import com.yaz.language.recognize.Problem
import com.yaz.language.translate.aidl.TranslateGuards
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer

/**
 * Where the voice keyboard's problem button leads (the service's own dictation, pressed as the panel presses it), in
 * Robolectric's service and started-activity protocol, as its ShadowSpeechRecognizerTest sets up and tears down
 * https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowSpeechRecognizerTest.java
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class VoiceInputServiceTest {

    private val app = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        stopKoin()
        startKoin {
            androidContext(app)
            modules(appModule)
        }
    }

    @After
    fun tearDown() = stopKoin()

    private fun service() = Robolectric.buildService(VoiceInputService::class.java).create().get()

    private fun dictation(service: VoiceInputService): ImeDictation =
        VoiceInputService::class.java.getDeclaredField("dictation").apply { isAccessible = true }.get(service) as ImeDictation

    private fun pressProblemButton(service: VoiceInputService) =
        VoiceInputService::class.java.getDeclaredMethod("openProblem").apply { isAccessible = true }.invoke(service)

    @Test
    fun aRefusedMicrophoneOpensTheAppsPermissionPage() {
        val service = service()
        dictation(service).mic()
        assertEquals(Problem.MICROPHONE, dictation(service).state.value.problem)
        pressProblemButton(service)
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.action)
        assertEquals("package:${app.packageName}", opened.dataString)
    }

    @Test
    fun noEngineOpensModels() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false)
        val service = service()
        dictation(service).mic()
        pumpUntil("no engine") { dictation(service).state.value.problem == Problem.ENGINE }
        pressProblemButton(service)
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, opened.component?.className)
        assertTrue(opened.getBooleanExtra(TranslateGuards.EXTRA_OPEN_MODELS, false))
    }
}
