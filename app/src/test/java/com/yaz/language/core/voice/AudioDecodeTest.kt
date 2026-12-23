package com.yaz.language.core.voice

import android.app.Application
import android.media.MediaFormat
import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource

/**
 * A shared file's rate and channels are bounded: outside 8000..192000 Hz or 1..8 channels the read fails as a codec
 * does. The file stands in as a raw track of Robolectric's ShadowMediaExtractor, decoded by its pass-through codec
 * https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowMediaExtractor.java
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class AudioDecodeTest {

    private val app = RuntimeEnvironment.getApplication()

    @After
    fun tearDown() = ShadowMediaExtractor.reset()

    // ShadowMediaExtractor.addTrack as its javadoc gives it
    // https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowMediaExtractor.java
    private fun firstRead(rate: Int, channels: Int): Int {
        val uri = Uri.parse("content://other.app/sound-$rate-$channels")
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_RAW, rate, channels)
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(app, uri), format, ByteArray(4096))
        val source = AudioDecode.DecodedSource.open(app, uri)!!
        return source.read(ShortArray(160)).also { source.release() }
    }

    @Test
    fun aRateOrChannelsOutsideTheBoundsFailsCleanly() {
        assertTrue(firstRead(16_000, 1) > 0)
        assertTrue(firstRead(192_000, 8) > 0)
        listOf(7_999 to 1, 192_001 to 1, 16_000 to 9, 16_000 to 0).forEach { (rate, channels) ->
            assertEquals("$rate Hz, $channels channels", -2, firstRead(rate, channels))
        }
    }
}
