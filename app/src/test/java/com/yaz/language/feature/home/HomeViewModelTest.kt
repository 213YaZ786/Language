package com.yaz.language.feature.home

import android.Manifest
import android.app.Application
import com.yaz.language.heard
import com.yaz.language.idle
import com.yaz.language.listeningRecognizer
import com.yaz.language.systemSpeech
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The try zone's dictation, the recognizer's words triggered as Robolectric's own ShadowSpeechRecognizerTest triggers
 * them
 * https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowSpeechRecognizerTest.java
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class HomeViewModelTest {

    private val app = RuntimeEnvironment.getApplication()

    @Test
    fun aScreenLeftWhileTheWordsAreWrittenOutGetsNothing() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val model = HomeViewModel(app, systemSpeech(app))
        model.start {}
        val recognizer = listeningRecognizer()
        model.stop(true)
        assertEquals(Phase.STOPPING, model.heard.value.phase)
        model.stop(false)
        assertEquals(Phase.IDLE, model.heard.value.phase)
        recognizer.triggerOnResults(heard("for the screen left"))
        idle()
        assertEquals("", model.heard.value.text)
    }
}
