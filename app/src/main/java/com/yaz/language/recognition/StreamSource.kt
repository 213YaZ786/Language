package com.yaz.language.recognition

import android.media.AudioFormat
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import com.yaz.language.core.voice.Dictation
import com.yaz.language.core.voice.PcmSource
import java.io.FileDescriptor
import java.io.InputStream

/**
 * The sound an app hands in itself instead of the microphone: RecognizerIntent.EXTRA_AUDIO_SOURCE, a stream of PCM
 * whose encoding, rate and channels come in EXTRA_AUDIO_SOURCE_ENCODING, _SAMPLING_RATE and _CHANNEL_COUNT
 * https://developer.android.com/reference/android/speech/RecognizerIntent#EXTRA_AUDIO_SOURCE
 * Only 16-bit PCM is read (the documented default); it is mixed down to mono and brought to 16 kHz by SMS's
 * Transcriber.Resampler (linear, across buffers)
 * https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/core/voice/Transcriber.kt
 * The end of the stream ends the dictation as a file does (-1). At most [MAX_SECONDS] are read, unless [capped] is
 * false: a segmented session on the audio source lasts as long as the audio (RecognizerIntent.EXTRA_SEGMENTED_SESSION
 * https://developer.android.com/reference/android/speech/RecognizerIntent#EXTRA_SEGMENTED_SESSION), a recording of
 * hours handed in by Recorder. A stream that sends nothing for [IDLE_MS] ends as one that is over: the service has one
 * session, and an app that leaves its pipe open and idle would keep it.
 */
class StreamSource(
    private val stream: ParcelFileDescriptor,
    private val rate: Int,
    private val channels: Int,
    private val capped: Boolean = true,
    // The wait for the stream before a read, a test standing in for the pipe: waitForData below
    // https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/os/Process.java#waitForProcessDeath
    private val waiting: (FileDescriptor, Int) -> Boolean = ::waitForData,
) : PcmSource {
    private var input: InputStream? = null
    private val ch = channels.coerceIn(1, 8)
    private val raw = ByteArray(4096 * ch)
    private var carry = -1 // a byte left over from an odd read
    private val ready = ShortArray(Dictation.SAMPLE_RATE)
    private var readyFrom = 0
    private var readyTo = 0
    private var position = 0.0
    private var last = 0f
    private var given = 0L
    private var over = false
    private var idleSince = -1L // when a read first found nothing since sound last came, -1 while it comes

    override fun start() {
        input = ParcelFileDescriptor.AutoCloseInputStream(stream)
    }

    override fun read(buffer: ShortArray): Int {
        while (readyFrom == readyTo) {
            if (over) return -1
            // Nothing has come: 0, so a stop or a cancel is seen and an idle pipe holds no thread
            if (!waiting(stream.fileDescriptor, POLL_MS)) {
                val now = SystemClock.elapsedRealtime()
                if (idleSince < 0) idleSince = now
                if (now - idleSince < IDLE_MS) return 0
                over = true
                return -1
            }
            idleSince = -1L
            fill()
        }
        val n = minOf(buffer.size, readyTo - readyFrom)
        System.arraycopy(ready, readyFrom, buffer, 0, n)
        readyFrom += n
        given += n
        if (capped && given >= MAX_SECONDS * Dictation.SAMPLE_RATE) over = true
        return n
    }

    /** Reads the next bytes, little-endian 16-bit, into mono 16 kHz samples (SMS's Resampler.push). */
    private fun fill() {
        readyFrom = 0
        readyTo = 0
        val got = runCatching { input?.read(raw) ?: -1 }.getOrDefault(-1)
        if (got <= 0) {
            over = true
            return
        }
        val bytes = if (carry >= 0) byteArrayOf(carry.toByte()) + raw.copyOf(got) else raw.copyOf(got)
        carry = if (bytes.size % 2 == 1) bytes.last().toInt() and 0xFF else -1
        val samples = bytes.size / 2
        val frames = samples / ch
        if (frames == 0) return
        val mono = FloatArray(frames) { f ->
            var sum = 0f
            for (c in 0 until ch) {
                val i = (f * ch + c) * 2
                sum += ((bytes[i].toInt() and 0xFF) or (bytes[i + 1].toInt() shl 8)).toShort().toFloat()
            }
            sum / ch
        }
        val step = rate.toDouble() / Dictation.SAMPLE_RATE
        // Position runs in input frames; -1 is the last frame of the buffer before.
        while (position < frames - 1 && readyTo < ready.size) {
            val i = kotlin.math.floor(position).toInt()
            val t = (position - i).toFloat()
            val a = if (i < 0) last else mono[i]
            val b = mono[i + 1]
            ready[readyTo++] = (a + (b - a) * t).toInt().coerceIn(-32768, 32767).toShort()
            position += step
        }
        position -= frames
        last = mono[frames - 1]
    }

    override fun release() {
        runCatching { input?.close() ?: stream.close() }
        input = null
    }

    companion object {
        /** Ten minutes, as SMS caps a voice message. */
        const val MAX_SECONDS = 600

        /** How long a stream may send nothing before it is over. */
        const val IDLE_MS = 30_000L

        /** Whether the stream's encoding is one this source reads (16-bit PCM, the default). */
        fun readable(encoding: Int): Boolean = encoding == AudioFormat.ENCODING_PCM_16BIT || encoding == AudioFormat.ENCODING_DEFAULT

        /** How long one read waits for sound before it gives the turn back. */
        private const val POLL_MS = 100

        // Os.poll on a StructPollfd with a timeout, as AOSP's Process waits on a descriptor
        // https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/os/Process.java#waitForProcessDeath
        private fun waitForData(fd: FileDescriptor, timeout: Int): Boolean {
            val fds = arrayOf(StructPollfd())
            fds[0].fd = fd
            fds[0].events = OsConstants.POLLIN.toShort()
            fds[0].revents = 0
            fds[0].userData = null
            return try {
                val res = Os.poll(fds, timeout)
                res > 0
            } catch (e: ErrnoException) {
                // EINTR: asked again; anything else is left to the read, which sees the failure
                e.errno != OsConstants.EINTR
            }
        }
    }
}
