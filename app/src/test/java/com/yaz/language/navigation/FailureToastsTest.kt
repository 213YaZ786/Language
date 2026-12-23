package com.yaz.language.navigation

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import com.yaz.language.translate.FileEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * A download's failure is said, the toast read as Robolectric's ShadowToast keeps it
 * https://robolectric.org/javadoc/latest/org/robolectric/shadows/ShadowToast.html
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class FailureToastsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theReasonIsShown() {
        val events = MutableSharedFlow<FileEvent>(extraBufferCapacity = 1)
        compose.setContent { FailureToasts(events) }
        compose.waitForIdle()
        runBlocking { events.emit(FileEvent.Error("Could not download French.")) }
        compose.waitForIdle()
        assertEquals("Could not download French.", ShadowToast.getTextOfLatestToast())
    }
}
