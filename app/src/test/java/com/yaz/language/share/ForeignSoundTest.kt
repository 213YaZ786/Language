package com.yaz.language.share

import android.app.Application
import android.net.Uri
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A shared sound, read from another app's address alone, a user written in it or not.
 * https://developer.android.com/privacy-and-security/risks/content-resolver#belongsToCurrentApplication
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class ForeignSoundTest {

    private val app = RuntimeEnvironment.getApplication()
    private val own = app.packageName

    private fun refused(address: String) = assertFalse(address, foreign(app, Uri.parse(address)))
    private fun taken(address: String) = assertTrue(address, foreign(app, Uri.parse(address)))

    @Test
    fun `our own address is refused`() {
        refused("content://$own/1")
        refused("content://$own.files/1")
    }

    @Test
    fun `our own address with a user is refused`() {
        refused("content://0@$own.files/1")
        refused("content://10@$own.files/1")
        refused("content://0%40$own.files/1")
    }

    @Test
    fun `a package that only looks like ours is another app`() = taken("content://${own}x.files/1")

    @Test
    fun `another app's address is taken`() {
        taken("content://com.example.files/1")
        taken("content://10@com.example.files/1")
    }

    @Test
    fun `no authority is refused`() {
        refused("content:///1")
        refused("content:/1")
        refused("content://0@/1")
    }

    @Test
    fun `a path on the phone is refused`() = refused("file:///sdcard/sound.ogg")
}
