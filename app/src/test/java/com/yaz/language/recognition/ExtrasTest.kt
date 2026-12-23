package com.yaz.language.recognition

import android.app.Application
import android.content.Intent
import android.speech.RecognizerIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The extras are any app's: a list of another type than asked is read for its Strings, never a crash. The hostile
 * values go in by Intent's own typed putters https://developer.android.com/reference/android/content/Intent#putIntegerArrayListExtra(java.lang.String,%20java.util.ArrayList%3Cjava.lang.Integer%3E)
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class ExtrasTest {

    @Test
    fun biasingStringsKeepOnlyTheStrings() {
        val numbers = Intent().putIntegerArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, arrayListOf(1, 2))
        assertNull(Extras.prompt(numbers))
        val mixed = Intent().putExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, arrayListOf<Any>("Sefrou", 7, "Fez"))
        assertEquals("Sefrou, Fez", Extras.prompt(mixed))
        assertNull(Extras.prompt(Intent().putExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, "no list")))
        assertNull(Extras.language(Intent().putExtra(RecognizerIntent.EXTRA_LANGUAGE, 3)))
    }
}
