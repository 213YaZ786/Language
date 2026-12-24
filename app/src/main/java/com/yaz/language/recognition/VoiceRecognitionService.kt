package com.yaz.language.recognition

import android.content.ContextParams
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.os.ParcelFileDescriptor
import android.speech.ModelDownloadListener
import android.speech.RecognitionPart
import android.speech.RecognitionService
import android.speech.RecognitionSupport
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import com.yaz.language.core.VoiceSpeech
import com.yaz.language.core.voice.Dictation
import com.yaz.language.core.voice.MicSource
import com.yaz.language.core.voice.SpeechModel
import com.yaz.language.core.voice.Whisper
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.punctuation.SpokenTranscript
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import java.util.Locale

/**
 * Language as the phone's speech recognizer: apps that call SpeechRecognizer (or Android's voice input setting) are heard
 * by the voice kit's Dictation, the phone's on-device recognizer or whisper.
 *
 * Sources:
 * - Transcribro's MainRecognitionService (ISC): one session at a time (ERROR_RECOGNIZER_BUSY), the microphone opened
 *   with a context whose next attribution source is the caller's (ContextParams.setNextAttributionSource), so the
 *   microphone light names the app that asked; partial results carry all the words heard so far; begin and end of
 *   speech; the results at the end
 *   https://github.com/soupslurpr/Transcribro/blob/main/app/src/main/kotlin/dev/soupslurpr/transcribro/recognitionservice/MainRecognitionService.kt
 * - AOSP's CTS recognition service for the callbacks of Android 13 and 14 (segmentResults, endOfSegmentedSession,
 *   languageDetection, onCheckRecognitionSupport, onTriggerModelDownload, getMaxConcurrentSessionsCount)
 *   https://android.googlesource.com/platform/cts/+/refs/heads/main/tests/tests/voiceRecognition/src/android/voicerecognition/cts/CtsRecognitionService.java
 * - the extras read are RecognizerIntent's https://developer.android.com/reference/android/speech/RecognizerIntent
 * - word times (EXTRA_REQUEST_WORD_TIMING, Android 14): RecognitionPart.Builder(rawText).setTimestampMillis, one part per
 *   word with its adjacent punctuation, under SpeechRecognizer.RECOGNITION_PARTS in the results and segment results
 *   https://developer.android.com/reference/android/speech/RecognitionPart
 * - a segmented session whose value is EXTRA_AUDIO_SOURCE ends when and only when the audio does, never on silence
 *   https://developer.android.com/reference/android/speech/RecognizerIntent#EXTRA_AUDIO_SOURCE
 *
 * Nothing runs while no app is bound; a model is never fetched here (only on a tap in Language).
 */
class VoiceRecognitionService : RecognitionService() {

    private val speech: VoiceSpeech by inject()
    private val store: SettingsStore by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var session: Session? = null

    override fun getMaxConcurrentSessionsCount(): Int = 1

    override fun onStartListening(intent: Intent?, callback: Callback?) {
        callback ?: return
        if (session != null) {
            safely { callback.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY) }
            return
        }
        val made = Session(intent ?: Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), callback)
        session = made
        scope.launch { made.begin() }
    }

    // RecognitionService gives one Callback per session, the same at its start, stop and cancel
    // https://developer.android.com/reference/android/speech/RecognitionService.Callback
    override fun onStopListening(callback: Callback?) {
        session?.takeIf { it.callback === callback }?.stop()
    }

    override fun onCancel(callback: Callback?) {
        session?.takeIf { it.callback === callback }?.cancel()
    }

    override fun onDestroy() {
        session?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    /**
     * The languages Language can hear now (installed: whisper's when its model is here, the phone's language when its own
     * recognizer has it) and those it could after a fetch made in Language (supported). As the CTS service answers
     * through SupportCallback.onSupportResult.
     */
    @RequiresApi(33)
    override fun onCheckRecognitionSupport(intent: Intent, supportCallback: SupportCallback) {
        scope.launch {
            val whisper = whisperLanguages()
            val ready = speech.model.state.value == SpeechModel.State.Ready && speech.model.file.exists() && Whisper.loaded
            if (!speech.model.system.value) speech.model.recheck().join()
            val installed = buildList {
                if (ready) addAll(whisper)
                if (speech.model.system.value) add(speech.language().toLanguageTag())
            }.distinct()
            val support = RecognitionSupport.Builder()
                .setInstalledOnDeviceLanguages(installed)
                .setSupportedOnDeviceLanguages(if (Whisper.loaded) whisper.filterNot { it in installed } else emptyList())
                .build()
            safely { supportCallback.onSupportResult(support) }
        }
    }

    /** A model is fetched only on the user's tap inside Language: an app asking gets nothing started. */
    override fun onTriggerModelDownload(intent: Intent) = Unit

    @RequiresApi(34)
    override fun onTriggerModelDownload(
        intent: Intent,
        attributionSource: android.content.AttributionSource,
        listener: ModelDownloadListener,
    ) {
        safely { listener.onError(SpeechRecognizer.ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS) }
    }

    /** The languages whisper knows, as language tags (whisper's codes are ISO 639-1, Locale's own). */
    private fun whisperLanguages(): List<String> =
        if (!Whisper.loaded) emptyList() else Locale.getISOLanguages().filter { Whisper.knows(it) }

    /** One app's listening, from its start to its last callback. */
    private inner class Session(private val intent: Intent, val callback: Callback) : Dictation.Listener {
        private val attribution = createContext(
            ContextParams.Builder().setNextAttributionSource(callback.callingAttributionSource).build()
        )
        private val dictation = Dictation(attribution)
        private val partials = intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        private val segmented = Build.VERSION.SDK_INT >= 33 &&
            intent.getStringExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION) != null
        private val detection = Build.VERSION.SDK_INT >= 34 &&
            intent.getBooleanExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, false)
        // The caller wants each word's time (RecognizerIntent.EXTRA_REQUEST_WORD_TIMING)
        private val timed = Build.VERSION.SDK_INT >= 34 &&
            intent.getBooleanExtra(RecognizerIntent.EXTRA_REQUEST_WORD_TIMING, false)
        // The session lasts as long as the audio handed in (EXTRA_SEGMENTED_SESSION = EXTRA_AUDIO_SOURCE)
        private val endsWithAudio = Build.VERSION.SDK_INT >= 33 &&
            intent.getStringExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION) == RecognizerIntent.EXTRA_AUDIO_SOURCE
        private val words = StringBuilder()
        private val parts = ArrayList<Parcelable>()
        // The marks said by name, when the setting is on: never on words asked with their times, which name the words said
        private val spoken = if (store.current.spokenPunctuation && !timed) SpokenTranscript() else null
        private var began = false
        private var speaking = false
        private var over = false
        private var stopListening = false

        suspend fun begin() {
            val asked = Extras.language(intent)
            // No language named and detection asked: whisper finds it from the sound (an empty code is "auto")
            val language = asked ?: if (detection) Locale.ROOT else speech.language()
            spoken?.language = language.language
            val handed = streamOf(intent)
            if (handed.bad) return fail(SpeechRecognizer.ERROR_AUDIO)
            val stream = handed.source
            val engine = speech.engine(language, stream != null)
            // Asked about meanwhile: a cancel opens nothing, a stop before the start ends the session as one with
            // nothing said (Transcribro's onCancel and onStopListening, see above)
            if (over) {
                stream?.release()
                return
            }
            if (engine == null) {
                stream?.release()
                return fail(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
            }
            if (stopListening) {
                stream?.release()
                return stopped(Dictation.Why.USER)
            }
            val source = when {
                engine == Dictation.Engine.SYSTEM -> null
                stream != null -> stream
                else -> MicSource(attribution)
            }
            safely { callback.readyForSpeech(Bundle()) }
            val started = dictation.start(
                engine, language, speech.model.file, this,
                source = source,
                silenceMs = Extras.silence(intent),
                prompt = Extras.prompt(intent),
                timings = timed && engine == Dictation.Engine.WHISPER,
                stopOnSilence = !(endsWithAudio && stream != null),
                shortContext = speech.model.pin.shortContext,
            )
            if (!started) fail(SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
        }

        // https://raw.githubusercontent.com/soupslurpr/Transcribro/main/app/src/main/kotlin/dev/soupslurpr/transcribro/recognitionservice/MainRecognitionService.kt#onStopListening
        fun stop() {
            stopListening = true
            dictation.stop(true)
        }

        fun cancel() {
            over = true
            dictation.stop(false)
            finish()
        }

        override fun partial(text: String) {
            if (!began) beginningOfSpeech()
            if (partials) safely { callback.partialResults(bundle(joined(text))) }
        }

        // At the detector's start and end of each utterance (RecognitionService.Callback beginningOfSpeech and
        // endOfSpeech), as Transcribro's service calls them
        // https://raw.githubusercontent.com/soupslurpr/Transcribro/main/app/src/main/kotlin/dev/soupslurpr/transcribro/recognitionservice/MainRecognitionService.kt#onStartListening
        override fun beginningOfSpeech() {
            if (over || speaking) return
            speaking = true
            began = true
            safely { callback.beginningOfSpeech() }
        }

        override fun endOfSpeech() {
            if (over || !speaking) return
            speaking = false
            safely { callback.endOfSpeech() }
        }

        override fun committed(text: String) = commit(text, emptyList())

        // A phrase with its words' times: one RecognitionPart per word, its time from the start of the session
        // https://developer.android.com/reference/android/speech/RecognitionPart
        override fun committedWords(text: String, words: List<Whisper.Word>) {
            val made = if (Build.VERSION.SDK_INT >= 34) partsOf(words) else emptyList()
            parts += made
            commit(text, made)
        }

        private fun commit(text: String, phraseParts: List<Parcelable>) {
            // An engine that gave words without telling speech began
            if (!began) beginningOfSpeech()
            if (spoken != null) {
                // A segment handed over cannot be taken back: "scratch that" gives none
                val phrase = spoken.commit(text)
                if (segmented && Build.VERSION.SDK_INT >= 33) {
                    if (phrase.isNotEmpty()) safely { callback.segmentResults(bundle(phrase)) }
                } else if (partials) safely { callback.partialResults(bundle(spoken.text())) }
                return
            }
            if (words.isNotEmpty()) words.append(' ')
            words.append(text)
            if (segmented && Build.VERSION.SDK_INT >= 33) safely { callback.segmentResults(bundle(text, phraseParts)) }
            else if (partials) safely { callback.partialResults(bundle(words.toString())) }
        }

        override fun level(rmsDb: Float) {
            if (!over) safely { callback.rmsChanged(rmsDb) }
        }

        override fun language(code: String) {
            spoken?.language = code
            if (!detection || over || Build.VERSION.SDK_INT < 34) return
            val result = Bundle().apply {
                putString(SpeechRecognizer.DETECTED_LANGUAGE, Locale.forLanguageTag(code).toLanguageTag())
                putInt(
                    SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL,
                    SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL_CONFIDENT,
                )
            }
            safely { callback.languageDetection(result) }
        }

        override fun stopped(why: Dictation.Why) {
            if (over) return
            endOfSpeech()
            over = true
            val words = spoken?.text() ?: words.toString()
            when {
                segmented && Build.VERSION.SDK_INT >= 33 && why != Dictation.Why.FAILED &&
                    why != Dictation.Why.UNAVAILABLE && why != Dictation.Why.NO_MICROPHONE_RIGHT ->
                    safely { callback.endOfSegmentedSession() }
                words.isNotEmpty() -> safely { callback.results(bundle(words, parts)) }
                else -> safely { callback.error(errorFor(why)) }
            }
            finish()
        }

        private fun joined(partial: String) =
            spoken?.text(partial) ?: if (words.isEmpty()) partial else "$words $partial"

        private fun fail(error: Int) {
            over = true
            safely { callback.error(error) }
            finish()
        }

        private fun finish() {
            if (session === this) session = null
        }
    }

    /**
     * The sound an app handed in (EXTRA_AUDIO_SOURCE with its encoding, rate and channels,
     * https://developer.android.com/reference/android/speech/RecognizerIntent#EXTRA_AUDIO_SOURCE): none (the
     * microphone), one to read, or one that cannot be read ([bad]).
     */
    private class Handed(val source: StreamSource?, val bad: Boolean = false)

    private companion object {
        /** The sound the app gives itself (EXTRA_AUDIO_SOURCE, Android 13), else the microphone. */
        fun streamOf(intent: Intent): Handed {
            if (Build.VERSION.SDK_INT < 33) return Handed(null)
            val fd = intent.getParcelableExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, ParcelFileDescriptor::class.java)
                ?: return Handed(null)
            val encoding = intent.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            val rate = intent.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, Dictation.SAMPLE_RATE)
            val channels = intent.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            if (!StreamSource.readable(encoding) || rate !in 4_000..192_000 || channels !in 1..8) {
                runCatching { fd.close() }
                return Handed(null, bad = true)
            }
            // A session that ends with the audio reads all of it; any other keeps SMS's ten minutes.
            val endsWithAudio =
                intent.getStringExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION) == RecognizerIntent.EXTRA_AUDIO_SOURCE
            return Handed(StreamSource(fd, rate, channels, capped = !endsWithAudio))
        }

        // The results bundle of SpeechRecognizer: RESULTS_RECOGNITION, and RECOGNITION_PARTS (an ArrayList of
        // RecognitionPart) when word times were asked https://developer.android.com/reference/android/speech/SpeechRecognizer#RECOGNITION_PARTS
        fun bundle(text: String, parts: List<Parcelable> = emptyList()) = Bundle().apply {
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
            if (parts.isNotEmpty() && Build.VERSION.SDK_INT >= 34) {
                putParcelableArrayList(SpeechRecognizer.RECOGNITION_PARTS, ArrayList(parts))
            }
        }

        // RecognitionPart.Builder(rawText).setTimestampMillis(...) per word
        // https://developer.android.com/reference/android/speech/RecognitionPart
        @RequiresApi(34)
        fun partsOf(words: List<Whisper.Word>): List<Parcelable> =
            words.map { RecognitionPart.Builder(it.text).setTimestampMillis(it.startMs).build() }

        fun errorFor(why: Dictation.Why): Int = when (why) {
            Dictation.Why.NO_SPEECH -> SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            Dictation.Why.NO_MICROPHONE_RIGHT -> SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
            Dictation.Why.UNAVAILABLE -> SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            Dictation.Why.FAILED -> SpeechRecognizer.ERROR_AUDIO
            Dictation.Why.USER, Dictation.Why.SILENCE -> SpeechRecognizer.ERROR_NO_MATCH
        }

        /** A caller that went away makes its callback throw: nothing more to tell it. */
        inline fun safely(block: () -> Unit) {
            runCatching(block)
        }
    }
}
