package com.yaz.language

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.State
import com.yaz.language.translate.aidl.TranslateGuards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The text handed to the exported activity, read as hostile: cut past the cap, nothing from recents or from what is not
 * text. The activity is built and not created (its screens need the native engine), in the ActivityController protocol
 * of Robolectric's lifecycle guide https://robolectric.org/activity-lifecycle/
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class MainActivityTest {

    private fun handed(intent: Intent): String? {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        MainActivity::class.java.getDeclaredMethod("modelsRequest", Intent::class.java)
            .apply { isAccessible = true }
            .invoke(activity, intent)
        val shared = MainActivity::class.java.getDeclaredField("shared\$delegate").apply { isAccessible = true }.get(activity)
        @Suppress("UNCHECKED_CAST")
        return (shared as State<String?>).value
    }

    private fun carrying(text: CharSequence) = Intent().putExtra(TranslateGuards.EXTRA_HOME_TEXT, text)

    @Test
    fun theTextIsTakenOnceAndCutPastTheCap() {
        val intent = carrying("a".repeat(TranslateGuards.MAX_CHARS + 100))
        assertEquals(TranslateGuards.MAX_CHARS + 1, handed(intent)?.length)
        assertNull(intent.getStringExtra(TranslateGuards.EXTRA_HOME_TEXT))
    }

    @Test
    fun whatIsNotATextFromTheUserIsNothing() {
        assertNull(handed(carrying("   ")))
        assertNull(handed(Intent().putExtra(TranslateGuards.EXTRA_HOME_TEXT, 7)))
        assertNull(handed(carrying("old").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
    }
}
