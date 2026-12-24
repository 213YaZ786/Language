package com.yaz.language.share

import android.app.Application
import android.net.Uri
import com.yaz.language.core.VoiceSpeech
import com.yaz.language.core.voice.Dictation
import com.yaz.language.core.voice.Whisper
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.pumpUntil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * A sound's words as subtitles, the format's cases after anti-vocale's own
 * https://raw.githubusercontent.com/RisorseArtificiali/anti-vocale/HEAD/app/src/test/java/com/antivocale/app/util/SubtitleFormatterTest.kt#srt_cueSyntaxExact
 * https://raw.githubusercontent.com/RisorseArtificiali/anti-vocale/HEAD/app/src/test/java/com/antivocale/app/util/SubtitleFormatterTest.kt#vtt_headerAndSyntaxExact
 * then the long phrase cut, the file's name and the file written.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class SubtitlesTest {

    private val app = RuntimeEnvironment.getApplication()

    /** One phrase, its first and last words at its two ends. */
    private fun phrase(startMs: Long, endMs: Long, first: String, last: String) =
        TimedSegment(startMs, endMs, "$first $last", listOf(Whisper.Word(first, startMs, startMs + 500), Whisper.Word(last, endMs - 500, endMs)))

    private val twoCues = listOf(phrase(0, 4_000, "prima", "frase"), phrase(61_500, 3_661_230, "seconda", "frase"))

    @Test
    fun srtCueSyntaxExact() = assertEquals(
        "1\n00:00:00,000 --> 00:00:04,000\nprima frase\n\n" +
            "2\n00:01:01,500 --> 01:01:01,230\nseconda frase\n",
        Subtitles.render(twoCues, Subtitles.Format.SRT),
    )

    @Test
    fun vttHeaderAndSyntaxExact() = assertEquals(
        "WEBVTT\n\n" +
            "00:00:00.000 --> 00:00:04.000\nprima frase\n\n" +
            "00:01:01.500 --> 01:01:01.230\nseconda frase\n",
        Subtitles.render(twoCues, Subtitles.Format.VTT),
    )

    @Test
    fun emptyListRendersEmpty() {
        assertEquals("", Subtitles.render(emptyList(), Subtitles.Format.SRT))
        assertEquals("WEBVTT\n\n", Subtitles.render(emptyList(), Subtitles.Format.VTT))
    }

    // Thirty words of six letters, one a second: 12 words hold in 84 characters (12 x 6 + 11 spaces), a 13th does not
    @Test
    fun aLongPhraseIsCutBetweenWordsEachPieceTimedByItsOwn() {
        val words = List(30) { Whisper.Word("word%02d".format(it), it * 1_000L, it * 1_000L + 600) }
        val srt = Subtitles.render(listOf(TimedSegment(0, 29_600, words.joinToString(" ") { it.text }, words)), Subtitles.Format.SRT)
        val cues = srt.trimEnd().split("\n\n").map { it.lines() }
        assertEquals(
            listOf("00:00:00,000 --> 00:00:11,600", "00:00:12,000 --> 00:00:23,600", "00:00:24,000 --> 00:00:29,600"),
            cues.map { it[1] },
        )
        assertEquals(words.map { it.text }, cues.flatMap { it[2].split(" ") })
        assertTrue(cues.all { it.size == 3 && it[2].length <= 84 })
    }

    @Test
    fun aWordLongerThanTheScreenStaysWhole() {
        val long = "a".repeat(100)
        val words = listOf(Whisper.Word("un", 0, 500), Whisper.Word(long, 600, 900), Whisper.Word("deux", 1_000, 1_200))
        val vtt = Subtitles.render(listOf(TimedSegment(0, 1_200, "un $long deux", words)), Subtitles.Format.VTT)
        assertEquals(listOf("un", long, "deux"), vtt.lines().filter { it.isNotEmpty() && "-->" !in it && it != "WEBVTT" })
    }

    @Test
    fun theFileIsNamedAfterTheSound() {
        fun srt(name: String?) = Subtitles.fileName(name, Subtitles.Format.SRT)
        assertEquals("Interview.srt", srt("Interview.m4a"))
        assertEquals("Interview du 3.5.srt", srt("Interview du 3.5.ogg"))
        assertEquals("Interview.vtt", Subtitles.fileName("Interview.m4a", Subtitles.Format.VTT))
        for (none in listOf(null, "", "  ", ".", "..", "/")) assertEquals("Subtitles.srt", srt(none))
        // Another app gives the name: no folder, no line break, never too long
        assertEquals("passwd.srt", srt("../../etc/passwd"))
        assertEquals("ab.srt", srt("a\nb.mp3"))
        assertTrue(srt("é".repeat(400) + ".mp3").toByteArray().size <= 255)
    }

    // The writing as the dictation tells it, then the file named by the user: Robolectric keeps the stream a provider gives
    // https://robolectric.org/javadoc/latest/org/robolectric/shadows/ShadowContentResolver.html
    private fun written(timed: Boolean): TranscribeViewModel {
        val model = TranscribeViewModel(app, VoiceSpeech(app, SettingsStore(app), false))
        val listener = TranscribeViewModel::class.java.getDeclaredField("listener").apply { isAccessible = true }.get(model) as Dictation.Listener
        if (timed) twoCues.forEach { listener.committedWords(it.text, it.words) } else listener.committed("prima frase")
        listener.stopped(Dictation.Why.SILENCE)
        return model
    }

    private val file = Uri.parse("content://org.example.files/Interview.srt")

    private fun saved(model: TranscribeViewModel): Transcript.SaveResult {
        model.save(file, Subtitles.Format.SRT)
        pumpUntil("the file is written or refused") { model.transcript.value.save != Transcript.SaveResult.NONE }
        return model.transcript.value.save
    }

    @Test
    fun theFileHoldsTheSubtitles() {
        val out = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(file, out)
        val model = written(timed = true)
        assertEquals(Transcript.Step.DONE, model.transcript.value.step)
        assertEquals("prima frase seconda frase", model.transcript.value.text)
        assertEquals(Transcript.SaveResult.SAVED, saved(model))
        assertEquals(Subtitles.render(twoCues, Subtitles.Format.SRT), out.toString("UTF-8"))
    }

    @Test
    fun aWriteRefusedIsTold() {
        shadowOf(app.contentResolver).registerOutputStream(file, object : OutputStream() {
            override fun write(b: Int) = throw IOException("No space left")
        })
        val model = written(timed = true)
        assertEquals(Transcript.SaveResult.FAILED, saved(model))
        assertEquals("the words stay", "prima frase seconda frase", model.transcript.value.text)
    }

    @Test
    fun wordsWithoutTimesGiveNoSubtitles() {
        val model = written(timed = false)
        assertEquals("prima frase", model.transcript.value.text)
        assertEquals(emptyList<TimedSegment>(), model.transcript.value.segments)
        assertEquals(Transcript.SaveResult.FAILED, saved(model))
    }
}
