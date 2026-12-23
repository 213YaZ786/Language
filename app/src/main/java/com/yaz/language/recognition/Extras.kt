package com.yaz.language.recognition

import android.content.Intent
import android.speech.RecognizerIntent
import com.yaz.language.core.voice.Dictation
import java.util.Locale

/**
 * What a caller asks for in the intent of a recognition (RecognizerIntent's extras
 * https://developer.android.com/reference/android/speech/RecognizerIntent), read the same way by the recognition
 * service (VoiceRecognitionService) and by the RECOGNIZE_SPEECH panel (RecognizeActivity). Any app writes them: each
 * is read by its type, and one of another type or that cannot be read counts as absent, never a crash.
 */
object Extras {

    /** The language asked (EXTRA_LANGUAGE, a BCP 47 tag), or null when none is named. */
    fun language(intent: Intent): Locale? =
        runCatching { intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE) }.getOrNull()
            ?.let { Locale.forLanguageTag(it) }
            ?.takeIf { it.language.isNotEmpty() }

    /** The silence that ends listening, as the app asks (half a second to ten), else the kit's three seconds. */
    fun silence(intent: Intent): Long {
        val asked = runCatching { intent.extras?.get(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS) }.getOrNull()
        val ms = (asked as? Number)?.toLong() ?: return Dictation.SILENCE_MS
        return ms.coerceIn(500L, 10_000L)
    }

    /** The words the app expects (EXTRA_BIASING_STRINGS), given to whisper as its prompt, 300 characters at most. */
    fun prompt(intent: Intent): String? =
        // getStringArrayListExtra trusts the sender for the items' type: a list is read as a list, its Strings kept
        (runCatching { intent.extras?.get(RecognizerIntent.EXTRA_BIASING_STRINGS) }.getOrNull() as? List<*>)
            ?.filterIsInstance<String>()
            ?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct()
            ?.joinToString(", ")?.take(300)?.takeIf { it.isNotEmpty() }
}
