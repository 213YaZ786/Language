package com.yaz.language.processtext

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yaz.language.di.appModule
import com.yaz.language.translate.Language
import com.yaz.language.translate.LanguageAvailabilityState
import com.yaz.language.translate.aidl.TranslateGuards
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The panel with the native engine stood in for: what it answers, and how often it was asked. */
class StoodInPanel : ProcessTextActivity() {
    override suspend fun translate(text: String): Ui {
        asked++
        return if (asked <= failures) Ui.Failed else Ui.Done("French", "English", "en", "Hello", text)
    }

    companion object {
        var asked = 0

        /** How many of the first asks fail. */
        var failures = 0
    }
}

/**
 * The text panel made again, opened in Language, and its manifest entry, in the ActivityController protocol of
 * Robolectric's lifecycle guide https://robolectric.org/activity-lifecycle/
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class ProcessTextActivityTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        stopKoin()
        startKoin {
            androidContext(app)
            modules(appModule)
        }
        StoodInPanel.asked = 0
        StoodInPanel.failures = 0
    }

    @After
    fun tearDown() = stopKoin()

    private fun panel() = Robolectric.buildActivity(
        StoodInPanel::class.java,
        Intent(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, "Bonjour"),
    ).setup()

    @Test
    fun aPanelMadeAgainTranslatesAgain() {
        val controller = panel()
        compose.waitForIdle()
        controller.recreate()
        compose.waitForIdle()
        assertEquals(2, StoodInPanel.asked)
        compose.onNodeWithText("Hello").assertExists()
    }

    @Test
    fun openInLanguageCarriesTheText() {
        val activity = panel().get()
        compose.onNodeWithText("Open in Language").performClick()
        compose.waitForIdle()
        val opened = shadowOf(activity).nextStartedActivity
        assertEquals("Bonjour", opened.getStringExtra(TranslateGuards.EXTRA_HOME_TEXT))
    }

    // The same protocol as openInLanguageCarriesTheText: a tap on the button found by its words
    // https://developer.android.com/develop/ui/compose/testing/interactions
    @Test
    fun aFailedTranslationIsTriedAgainOrOpenedInLanguage() {
        StoodInPanel.failures = 1
        panel()
        compose.onNodeWithText("Open in Language").assertExists()
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()
        assertEquals(2, StoodInPanel.asked)
        compose.onNodeWithText("Hello").assertExists()
    }

    @Test
    fun thePanelHasATaskAffinityOfItsOwn() {
        val info = app.packageManager.getActivityInfo(ComponentName(app, ProcessTextActivity::class.java), 0)
        assertTrue(info.taskAffinity.isNullOrEmpty())
    }

    private fun language(code: String) = Language(code, code, code, com.yaz.language.translate.Script.LATIN)

    // With nothing installed the catalogue offers no source, English included
    private val empty = LanguageAvailabilityState()

    @Test
    fun englishWithNothingInstalledNeverAsksForEnglish() {
        assertEquals(MainSelection.NoLanguages("fr"), initial(language("en"), empty, listOf("fr", "en")))
        assertEquals(MainSelection.NoLanguages(null), initial(language("en"), empty, listOf("en", "en")))
    }

    @Test
    fun aLanguageNotOnThePhoneIsNamed() {
        assertEquals(MainSelection.NoLanguages("fr"), initial(language("fr"), empty, listOf("en", "en")))
    }
}
