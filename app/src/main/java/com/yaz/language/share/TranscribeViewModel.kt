package com.yaz.language.share

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yaz.language.core.VoiceSpeech
import com.yaz.language.core.voice.AudioDecode
import com.yaz.language.core.voice.Dictation
import com.yaz.language.core.voice.SpeechModel
import com.yaz.language.core.voice.Whisper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Where a shared sound stands: read, written out phrase by phrase, done, or what stopped it. [durationMs] is the
 * sound's length from its format (0 when it says none), [positionMs] where the words written so far end.
 */
data class Transcript(
    val step: Step = Step.READING,
    val text: String = "",
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    /** The phrases with their words' times, for the subtitles; empty when no times came. */
    val segments: List<TimedSegment> = emptyList(),
    /** The sound's own name, as the app that shared it gives it. */
    val name: String? = null,
    val save: SaveResult = SaveResult.NONE,
) {
    enum class Step { READING, WRITING, DONE, CANCELLED, NO_ENGINE, UNREADABLE, NOTHING }

    /**
     * What became of the subtitles' file
     * https://raw.githubusercontent.com/RisorseArtificiali/anti-vocale/HEAD/app/src/main/java/com/antivocale/app/util/TranscriptFileSaver.kt#SaveResult
     * not ported: failureOrNull, savedFolderOrNull, savedFileNameOrNull (point 31)
     */
    enum class SaveResult { NONE, SAVED, FAILED }

    /** The share of the sound written out, 0 to 1; 0 when the length is not known. */
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/**
 * A shared sound written out: opened by the voice kit's AudioDecode.DecodedSource (SMS's Transcriber decoding, Android's
 * sandboxed extractor and decoders, decoded as it is read, no length cap), then heard by Dictation, so its phrases
 * come one by one as the try zone's do, with their words' times, in whatever language they are spoken (whisper finds
 * it: an empty language is "auto"). Only the sound's own end ends it, never its silences. Ported from SMS's
 * Transcriber.hear https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/core/voice/Transcriber.kt
 * and Transcribro's audio file request (issue 28) https://github.com/soupslurpr/Transcribro/issues/28
 * It lives with the screen (the ViewModel survives a turn) and stops with it.
 */
class TranscribeViewModel(context: Context, private val speech: VoiceSpeech) : ViewModel() {

    private val app = context.applicationContext
    private val dictation = Dictation(app)
    private val _transcript = MutableStateFlow(Transcript())
    val transcript: StateFlow<Transcript> = _transcript.asStateFlow()
    private var started = false

    private val listener = object : Dictation.Listener {
        override fun partial(text: String) = Unit
        override fun committed(text: String) = _transcript.update {
            it.copy(text = if (it.text.isEmpty()) text else it.text + " " + text)
        }
        // The words' times are from the start of the sound: where the last one ends is how far the writing has come
        override fun committedWords(text: String, words: List<Whisper.Word>) = _transcript.update {
            it.copy(
                text = if (it.text.isEmpty()) text else it.text + " " + text,
                positionMs = maxOf(it.positionMs, words.maxOfOrNull { word -> word.endMs } ?: 0L),
                segments = if (words.isEmpty()) it.segments
                    else it.segments + TimedSegment(words.first().startMs, words.last().endMs, text, words),
            )
        }
        override fun stopped(why: Dictation.Why) = _transcript.update {
            if (it.step == Transcript.Step.CANCELLED) it
            else it.copy(step = if (it.text.isBlank()) Transcript.Step.NOTHING else Transcript.Step.DONE)
        }
    }

    /** Reads [uri] once (a turn of the screen keeps the work going). */
    fun start(uri: Uri) {
        if (started) return
        started = true
        viewModelScope.launch {
            val ready = Whisper.loaded && speech.model.state.value == SpeechModel.State.Ready && speech.model.file.exists()
            if (!ready) {
                _transcript.value = Transcript(Transcript.Step.NO_ENGINE)
                return@launch
            }
            val name = withContext(Dispatchers.IO) { getContentFileName(uri) }
            val source = withContext(Dispatchers.IO) { runCatching { AudioDecode.DecodedSource.open(app, uri) }.getOrNull() }
            if (source == null) {
                _transcript.value = Transcript(Transcript.Step.UNREADABLE)
                return@launch
            }
            // Cancelled while the sound was being opened: nothing to start
            if (_transcript.value.step == Transcript.Step.CANCELLED) {
                source.release()
                return@launch
            }
            _transcript.value = Transcript(Transcript.Step.WRITING, durationMs = source.durationMs, name = name)
            val ok = dictation.start(
                Dictation.Engine.WHISPER, Locale.ROOT, speech.model.file, listener,
                source = source,
                timings = true,
                stopOnSilence = false,
                shortContext = speech.model.pin.shortContext,
            )
            if (!ok) {
                source.release()
                _transcript.value = Transcript(Transcript.Step.UNREADABLE)
            }
        }
    }

    /**
     * The name the sharing app gives the sound, null when it says none
     * https://raw.githubusercontent.com/PhilKes/NotallyX/v7.11.4/app/src/main/java/com/philkes/notallyx/utils/AndroidExtensions.kt#getContentFileName
     */
    private fun getContentFileName(uri: Uri): String? = runCatching {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            cursor.moveToFirst()
            cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME).let(cursor::getString)
        }
    }.getOrNull()

    /** Writes the subtitles into [uri], the file the user just named; a write that fails is told on the page. */
    fun save(uri: Uri, format: Subtitles.Format) {
        val segments = _transcript.value.segments
        _transcript.update { it.copy(save = Transcript.SaveResult.NONE) }
        viewModelScope.launch {
            val saved = segments.isNotEmpty() && withContext(Dispatchers.IO) { write(uri, Subtitles.render(segments, format)) }
            _transcript.update { it.copy(save = if (saved) Transcript.SaveResult.SAVED else Transcript.SaveResult.FAILED) }
        }
    }

    /**
     * "wt": a file chosen over keeps nothing of what it held
     * https://raw.githubusercontent.com/RisorseArtificiali/anti-vocale/HEAD/app/src/main/java/com/antivocale/app/util/TranscriptFileSaver.kt#L236-L241
     */
    private fun write(uri: Uri, text: String): Boolean = runCatching {
        app.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
        } != null
    }.getOrDefault(false)

    /** No app on the phone lets the user name a file: told as a write that failed. */
    fun saveRefused() = _transcript.update { it.copy(save = Transcript.SaveResult.FAILED) }

    /**
     * Stops the writing, keeping the words so far. A ViewModel's work ends with its scope
     * https://developer.android.com/topic/libraries/architecture/viewmodel
     */
    fun cancel() {
        val step = _transcript.value.step
        if (step != Transcript.Step.READING && step != Transcript.Step.WRITING) return
        _transcript.update { it.copy(step = Transcript.Step.CANCELLED) }
        dictation.stop(false)
    }

    override fun onCleared() {
        dictation.stop(false)
    }
}
