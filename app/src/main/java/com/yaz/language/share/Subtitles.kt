package com.yaz.language.share

import com.yaz.language.core.voice.Whisper
import java.util.Locale

/** A phrase with where it begins and ends in the sound, in milliseconds, and its words' own times. */
data class TimedSegment(val startMs: Long, val endMs: Long, val text: String, val words: List<Whisper.Word>)

/**
 * A sound's phrases as a subtitle file, SRT or WebVTT: timestamps are durations from the sound's start.
 * https://raw.githubusercontent.com/RisorseArtificiali/anti-vocale/HEAD/app/src/main/java/com/antivocale/app/util/SubtitleFormatter.kt#renderCues
 * https://raw.githubusercontent.com/RisorseArtificiali/anti-vocale/HEAD/app/src/main/java/com/antivocale/app/util/SubtitleFormatter.kt#fullClock
 * Its speakers and its karaoke line are left out: whisper names no speaker here.
 */
object Subtitles {

    enum class Format(val extension: String, val mime: String) {
        SRT("srt", "application/x-subrip"),
        VTT("vtt", "text/vtt"),
    }

    private const val CUE_TIME_SEPARATOR = "-->"
    private const val VTT_HEADER = "WEBVTT"

    /** The file's text: phrases too long for a screen cut first, then one cue each. */
    fun render(segments: List<TimedSegment>, format: Format): String {
        val cues = segments.flatMap { wrapSegment(it, MAX_LEN) }
        return when (format) {
            Format.SRT -> renderCues(cues, decimal = ",", header = null, numbered = true)
            Format.VTT -> renderCues(cues, decimal = ".", header = VTT_HEADER, numbered = false)
        }
    }

    /** Shared SRT/VTT body: the two differ only in the decimal mark, the header, and cue numbering. */
    private fun renderCues(segments: List<TimedSegment>, decimal: String, header: String?, numbered: Boolean): String =
        with(StringBuilder(segments.sumOf { it.text.length } + segments.size * 48)) {
            if (header != null) append(header).append('\n').append('\n')
            segments.forEachIndexed { index, segment ->
                if (index > 0) append('\n')
                if (numbered) append(index + 1).append('\n')
                append(fullClock(segment.startMs, decimal)).append(' ').append(CUE_TIME_SEPARATOR)
                    .append(' ').append(fullClock(segment.endMs, decimal)).append('\n')
                append(segment.text).append('\n')
            }
            toString()
        }

    /** SRT and VTT clock: HH:MM:SS with [decimal] (comma or dot) plus milliseconds. */
    private fun fullClock(ms: Long, decimal: String): String {
        val t = ms.coerceAtLeast(0L)
        return String.format(
            Locale.US, "%02d:%02d:%02d%s%03d",
            t / 3_600_000L, t / 60_000L % 60L, t / 1000L % 60L, decimal, t % 1000L,
        )
    }

    /** Two lines of 42 characters, what a subtitle holds on the screen. */
    private const val MAX_LEN = 84

    /**
     * [segment] cut between words into pieces of [maxLen] characters at most, each with its own words' times: where the
     * source ends a piece at the next token's start, the piece ends here with its last word, so a pause shows nothing.
     * A word longer than [maxLen] stays whole.
     * https://raw.githubusercontent.com/ggml-org/whisper.cpp/master/src/whisper.cpp#whisper_wrap_segment
     * not ported: whisper_wrap_segment (platform: Kotlin names it wrapSegment)
     */
    private fun wrapSegment(segment: TimedSegment, maxLen: Int): List<TimedSegment> {
        val resultAll = mutableListOf<TimedSegment>()
        val tokens = segment.words
        var from = 0
        var acc = 0
        val text = StringBuilder()
        tokens.forEachIndexed { i, token ->
            var txt = if (i > from) " " + token.text else token.text
            if (acc + utf8Len(txt) > maxLen && i > from) {
                resultAll += TimedSegment(tokens[from].startMs, tokens[i - 1].endMs, text.toString(), tokens.subList(from, i))
                from = i
                acc = 0
                text.setLength(0)
                txt = token.text
            }
            acc += utf8Len(txt)
            text.append(txt)
        }
        if (from < tokens.size) {
            resultAll += TimedSegment(tokens[from].startMs, tokens.last().endMs, text.toString(), tokens.subList(from, tokens.size))
        }
        return resultAll
    }

    /** Characters, not bytes nor UTF-16 halves. */
    private fun utf8Len(str: String): Int = str.codePointCount(0, str.length)

    /**
     * The file's name after the sound's own, "Interview.m4a" giving "Interview.srt", else "Subtitles.srt". The sound's
     * name comes from another app: its last part alone, no control character, 255 bytes at most.
     * https://raw.githubusercontent.com/RisorseArtificiali/anti-vocale/HEAD/app/src/main/java/com/antivocale/app/util/ExportFileNamer.kt#fileName
     */
    fun fileName(audioName: String?, format: Format): String {
        val base = sanitizeBaseName(audioName)?.let(::stem) ?: "Subtitles"
        val budget = MAX_NAME_BYTES - ".${format.extension}".toByteArray(Charsets.UTF_8).size - DEDUP_RESERVE_BYTES
        return "${fitUtf8Bytes(base, budget)}.${format.extension}"
    }

    private fun sanitizeBaseName(raw: String?): String? {
        val name = raw
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.filterNot(Char::isISOControl)
            ?.trim()
            .orEmpty()
        return if (name.isEmpty() || name == "." || name == "..") null else name
    }

    /** Everything before the last extension, without the dots and spaces left at its end. */
    private fun stem(name: String): String? {
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        return base.trim().trimEnd('.', ' ').ifEmpty { null }
    }

    /** 255 bytes: the display name every provider takes, room kept for its own "(1)". */
    private const val MAX_NAME_BYTES = 255
    private const val DEDUP_RESERVE_BYTES = 5

    /** [text] cut to at most [maxBytes] UTF-8 bytes on whole code points. */
    private fun fitUtf8Bytes(text: String, maxBytes: Int): String {
        if (text.toByteArray(Charsets.UTF_8).size <= maxBytes) return text
        var bytes = 0
        var cut = 0
        while (cut < text.length) {
            val c = text.codePointAt(cut)
            val width = when {
                c < 0x80 -> 1
                c < 0x800 -> 2
                c < 0x10000 -> 3
                else -> 4
            }
            if (bytes + width > maxBytes) break
            bytes += width
            cut += Character.charCount(c)
        }
        return text.substring(0, cut).trimEnd()
    }
}
