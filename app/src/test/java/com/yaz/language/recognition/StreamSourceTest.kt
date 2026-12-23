package com.yaz.language.recognition

import android.app.Application
import android.os.ParcelFileDescriptor
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.io.FileDescriptor
import java.time.Duration

/**
 * A read of a stream with nothing to give returns at once, so a stop or a cancel is seen; the pipe stands in as a file
 * and the wait is given, as Robolectric's ParcelFileDescriptor is a file and its Os.poll answers nothing
 * https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowSpeechRecognizerTest.java
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class StreamSourceTest {

    private fun stream(bytes: ByteArray): ParcelFileDescriptor {
        val file = File(RuntimeEnvironment.getApplication().cacheDir, "pipe").apply { writeBytes(bytes) }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    @Test
    fun anIdleStreamGivesTheTurnBack() {
        var asked = 0
        val source = StreamSource(stream(ByteArray(0)), 16_000, 1, waiting = { _: FileDescriptor, _: Int -> asked++; false })
        source.start()
        assertEquals(0, source.read(ShortArray(160)))
        assertEquals(1, asked)
        source.release()
    }

    // The clock moved by Robolectric's ShadowSystemClock
    // https://robolectric.org/javadoc/latest/org/robolectric/shadows/ShadowSystemClock.html
    @Test
    fun aStreamThatSendsNothingForThirtySecondsIsOver() {
        val source = StreamSource(stream(ByteArray(0)), 16_000, 1, waiting = { _: FileDescriptor, _: Int -> false })
        source.start()
        val buffer = ShortArray(160)
        assertEquals(0, source.read(buffer))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(29))
        assertEquals(0, source.read(buffer))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        assertEquals(-1, source.read(buffer))
        source.release()
    }

    @Test
    fun soundThatCameIsReadAndTheEndIsTold() {
        val source = StreamSource(stream(ByteArray(640) { 1 }), 16_000, 1, waiting = { _, _ -> true })
        source.start()
        val buffer = ShortArray(1_000)
        assertEquals(319, source.read(buffer))
        assertEquals(-1, source.read(buffer))
        source.release()
    }
}
