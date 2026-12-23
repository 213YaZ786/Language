package com.yaz.language

import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionSupport
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.yaz.language.core.VoiceSpeech
import com.yaz.language.data.settings.SettingsStore
import org.junit.Assert.fail
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.time.Duration
import java.util.Locale

/**
 * What the dictation tests share: the phone's recognizer as Robolectric stands in for it
 * https://robolectric.org/javadoc/latest/org/robolectric/shadows/ShadowSpeechRecognizer.html
 */

internal fun idle() = shadowOf(Looper.getMainLooper()).idle()

/** The main looper is run until [done], its clock moving so a delay ends; other threads get their turn between. */
internal fun pumpUntil(what: String, done: () -> Boolean) {
    repeat(300) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        if (done()) return
        Thread.sleep(10)
    }
    fail("never happened: $what")
}

internal fun latestRecognizer(): SpeechRecognizer? = ShadowSpeechRecognizer.getLatestSpeechRecognizer()

internal fun shadow(recognizer: SpeechRecognizer): ShadowSpeechRecognizer = Shadow.extract(recognizer)

/** The recognizer is told it has the phone's language installed. */
internal fun answerSupport(recognizer: SpeechRecognizer) = shadow(recognizer).triggerSupportResult(
    RecognitionSupport.Builder().setInstalledOnDeviceLanguages(listOf(Locale.getDefault().toLanguageTag())).build()
)

/** Language's speech on a phone that hears its language itself. */
internal fun systemSpeech(app: Application, whisperLoaded: Boolean = false): VoiceSpeech {
    ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
    val before = latestRecognizer()
    val speech = VoiceSpeech(app, SettingsStore(app), whisperLoaded)
    pumpUntil("the recognizer is asked") { latestRecognizer() !== before }
    answerSupport(latestRecognizer()!!)
    pumpUntil("the phone's recognizer is known") { speech.model.system.value }
    return speech
}

/** The recognizer a dictation listens with (partial results asked), once it has started. */
internal fun listeningRecognizer(): ShadowSpeechRecognizer {
    fun intent(): Intent? = latestRecognizer()?.let { shadow(it).lastRecognizerIntent }
    pumpUntil("listening") { intent()?.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false) == true }
    return shadow(latestRecognizer()!!)
}

internal fun heard(text: String) = Bundle().apply {
    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
}
