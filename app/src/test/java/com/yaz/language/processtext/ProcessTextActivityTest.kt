package com.yaz.language.processtext

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yaz.language.FakeEngine
import com.yaz.language.MainActivity
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.di.appModule
import com.yaz.language.fakeRepository
import com.yaz.language.translate.Language
import com.yaz.language.translate.LanguageAvailabilityState
import com.yaz.language.translate.aidl.TranslateGuards
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** The panel with the native engine stood in for: what it answers, and how often it was asked. */
class StoodInPanel : ProcessTextActivity() {
    override suspend fun translate(text: String): Ui {
        asked++
        given = text
        return if (asked <= failures) Ui.Failed else Ui.Done("English", "en", "Hello", text)
    }

    companion object {
        var asked = 0

        /** The text of the last ask. */
        var given = ""

        /** How many of the first asks fail. */
        var failures = 0
    }
}

/**
 * The panel's own translate() over the engine stood in for (EngineFakes.kt): only the detection, native, is given, as
 * StoodInPanel gives the translation
 * https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/test/java/com/yaz/language/processtext/ProcessTextActivityTest.kt#StoodInPanel
 */
class PanelOnFakeEngine : ProcessTextActivity() {
    override suspend fun detect(text: String, hint: Language?, availableLanguages: List<Language>): Language? =
        availableLanguages.firstOrNull { it.code == found }

    companion object {
        var found = "fr"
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
        StoodInPanel.given = ""
        StoodInPanel.failures = 0
        PanelOnFakeEngine.found = "fr"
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

    // Another app's request to translate, the same ActivityController protocol
    // https://robolectric.org/activity-lifecycle/
    private fun request() = Intent(Intent.ACTION_TRANSLATE)

    private fun asked(intent: Intent) = Robolectric.buildActivity(StoodInPanel::class.java, intent).setup().get()
        .also { compose.waitForIdle() }

    @Test
    fun theSystemOffersThePanelForARequestToTranslate() {
        val found = app.packageManager.queryIntentActivities(request(), PackageManager.MATCH_DEFAULT_ONLY)
        assertEquals(listOf(ProcessTextActivity::class.java.name), found.map { it.activityInfo.name })
    }

    @Test
    fun aRequestIsReadOnlyUnlessItSaysOtherwise() {
        asked(request().putExtra(Intent.EXTRA_TEXT, "Bonjour"))
        assertEquals("Bonjour", StoodInPanel.given)
        compose.onNodeWithText("Hello").assertExists()
        compose.onNodeWithText("Replace").assertDoesNotExist()
    }

    @Test
    fun aWritableRequestGetsItsTranslationBack() {
        val activity = asked(request().putExtra(Intent.EXTRA_TEXT, "Bonjour").putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false))
        compose.onNodeWithText("Replace").performClick()
        compose.waitForIdle()
        assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
        assertEquals("Hello", shadowOf(activity).resultIntent.getStringExtra(Intent.EXTRA_PROCESS_TEXT))
    }

    @Test
    fun aMalformedReadOnlyExtraIsReadOnly() {
        asked(request().putExtra(Intent.EXTRA_TEXT, "Bonjour").putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, "false"))
        compose.onNodeWithText("Hello").assertExists()
        compose.onNodeWithText("Replace").assertDoesNotExist()
    }

    @Test
    fun aRequestWithoutATextOpensLanguage() {
        val without = listOf(
            request(),
            request().putExtra(Intent.EXTRA_TEXT, " \n"),
            // Malformed: not a text
            request().putExtra(Intent.EXTRA_TEXT, 42),
            request().putExtra(Intent.EXTRA_TEXT, arrayOf("Bonjour"))
        )
        without.forEach { intent ->
            val activity = Robolectric.buildActivity(StoodInPanel::class.java, intent).create().get()
            assertTrue(activity.isFinishing)
            val opened = shadowOf(activity).nextStartedActivity
            assertEquals(MainActivity::class.java.name, opened.component?.className)
            assertNull(opened.extras)
        }
        assertEquals(0, StoodInPanel.asked)
    }

    @Test
    fun aRequestOverTheCapIsCutAndNeverReplaced() {
        val long = "a".repeat(TranslateGuards.MAX_CHARS + 1)
        asked(request().putExtra(Intent.EXTRA_TEXT, long).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false))
        assertEquals(TranslateGuards.MAX_CHARS, StoodInPanel.given.length)
        compose.onNodeWithText("Only the first 50 000 characters are translated.").assertExists()
        compose.onNodeWithText("Replace").assertDoesNotExist()
    }

    // The panel's languages, on an engine with French, German and no Spanish; the phone is in English
    private val engine = FakeEngine(setOf("fr", "de"))

    private fun panelOnFakeEngine(): ActivityController<PanelOnFakeEngine> {
        GlobalContext.get().loadModules(listOf(module { single { fakeRepository(engine) } }))
        return Robolectric.buildActivity(
            PanelOnFakeEngine::class.java,
            Intent(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, "Bonjour")
        ).setup()
    }

    private fun waitFor(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    // A list opened by its pill, an option taken: the dialog's own node comes after the pill of the same name
    private fun pick(pill: String, option: String) {
        compose.onNodeWithText(pill).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(option).onLast().performClick()
        compose.waitForIdle()
    }

    @Test
    fun aSourcePickedInThePanelTranslatesAgainAndTheSettingsStay() {
        val before = GlobalContext.get().get<SettingsStore>().current
        panelOnFakeEngine()
        waitFor("Bonjour, fr to en")
        pick("French, detected", "German")
        waitFor("Bonjour, de to en")
        compose.onNodeWithText("German").assertExists()
        compose.onNodeWithText("French, detected").assertDoesNotExist()
        // Detect gives the language found back
        pick("German", "Detect")
        waitFor("French, detected")
        waitFor("Bonjour, fr to en")
        assertEquals(listOf("fr>en", "de>en", "fr>en"), engine.asked)
        assertEquals(before, GlobalContext.get().get<SettingsStore>().current)
    }

    @Test
    fun aTargetPickedInThePanelTranslatesAgainAndTheSettingsStay() {
        val before = GlobalContext.get().get<SettingsStore>().current
        panelOnFakeEngine()
        waitFor("Bonjour, fr to en")
        compose.onNodeWithText("English").performClick()
        compose.waitForIdle()
        // Only what French reaches on this phone
        compose.onNodeWithText("Spanish").assertDoesNotExist()
        compose.onNodeWithText("German").performClick()
        waitFor("Bonjour, fr to de")
        assertEquals(listOf("fr>en", "fr>de"), engine.asked)
        assertEquals(before, GlobalContext.get().get<SettingsStore>().current)
    }

    @Test
    fun aSourceThatIsTheTargetTakesAnotherTarget() {
        PanelOnFakeEngine.found = "de"
        panelOnFakeEngine()
        waitFor("Bonjour, de to en")
        pick("German, detected", "English")
        // English to English is nothing: the first other target of the phone
        waitFor("Bonjour, en to fr")
        compose.onNodeWithText("French").assertExists()
    }

    @Test
    fun thePicksOutliveThePanelMadeAgain() {
        val controller = panelOnFakeEngine()
        waitFor("Bonjour, fr to en")
        pick("French, detected", "German")
        waitFor("Bonjour, de to en")
        controller.recreate()
        compose.waitUntil(10_000) { engine.asked.size == 3 }
        waitFor("Bonjour, de to en")
        assertEquals("de>en", engine.asked.last())
    }

    @Test
    fun aFailureStillOffersTheLanguages() {
        engine.fails = true
        panelOnFakeEngine()
        waitFor("Translation failed.")
        engine.fails = false
        pick("French, detected", "German")
        waitFor("Bonjour, de to en")
    }

    @Test
    fun aLanguageToGetStillOffersTheOthers() {
        PanelOnFakeEngine.found = "es"
        panelOnFakeEngine()
        waitFor("To translate this text, get the language Spanish.")
        pick("Spanish, detected", "French")
        waitFor("Bonjour, fr to en")
        assertEquals(listOf("fr>en"), engine.asked)
    }

    // Nothing recognised: Detect and the phone's language stand on the pills, and a source picked translates at once,
    // the same protocol as aFailedTranslationIsTriedAgainOrOpenedInLanguage
    // https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/test/java/com/yaz/language/processtext/ProcessTextActivityTest.kt#aFailedTranslationIsTriedAgainOrOpenedInLanguage
    @Test
    fun aTextNotRecognisedIsTranslatedFromTheSourcePicked() {
        PanelOnFakeEngine.found = ""
        panelOnFakeEngine()
        waitFor("The language of this text was not recognised.")
        compose.onNodeWithText("English").assertExists()
        compose.onNodeWithText("Open in Language").assertExists()
        assertTrue(engine.asked.isEmpty())
        pick("Detect", "German")
        waitFor("Bonjour, de to en")
        compose.onNodeWithText("The language of this text was not recognised.").assertDoesNotExist()
        assertEquals(listOf("de>en"), engine.asked)
    }

    @Test
    fun aPhoneWithNoLanguageHasNoPills() {
        GlobalContext.get().loadModules(listOf(module { single { fakeRepository(FakeEngine(emptySet())) } }))
        Robolectric.buildActivity(
            PanelOnFakeEngine::class.java,
            Intent(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, "Bonjour")
        ).setup()
        waitFor("To translate this text, get the language French.")
        compose.onNodeWithText("French, detected").assertDoesNotExist()
    }

    // Read aloud each language button says what it asks; on a narrow phone the two stay one row of one height. Bounds as in
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/androidDeviceTest/kotlin/androidx/compose/material3/TextFieldTest.kt#testTextField_heightDoesNotChange_duringFocusAnimation
    @Test
    @Config(qualifiers = "w320dp-h640dp-420dpi")
    fun theLanguageButtonsAreNamedAndOfOneHeight() {
        panelOnFakeEngine()
        waitFor("Bonjour, fr to en")
        val from = compose.onNodeWithContentDescription("Translate from, French, detected").getBoundsInRoot()
        val to = compose.onNodeWithContentDescription("Translate to, English").getBoundsInRoot()
        assertEquals(from.top, to.top)
        assertEquals(from.bottom, to.bottom)
    }

    // What a tap answers stands over the original: nothing moves, on the bounds as PanelSemanticsTest keeps the
    // dictation sheet's height
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/androidDeviceTest/kotlin/androidx/compose/material3/TextFieldTest.kt#testTextField_heightDoesNotChange_duringFocusAnimation
    @Test
    fun copiedMovesNothing() {
        panelOnFakeEngine()
        waitFor("Bonjour, fr to en")
        val texts = listOf("French, detected", "Bonjour, fr to en", "Copy", "Open in Language")
        val before = texts.map { compose.onNodeWithText(it).getBoundsInRoot() }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Copy").performClick()
        // The tap's state is told to the composition on the main looper, which a stopped clock does not empty
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithText("Copied").assertExists()
        compose.onNodeWithText("Bonjour").assertDoesNotExist()
        assertEquals(before, texts.map { compose.onNodeWithText(it).getBoundsInRoot() })
        compose.mainClock.autoAdvance = true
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
