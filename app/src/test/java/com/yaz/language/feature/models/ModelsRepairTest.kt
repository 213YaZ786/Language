package com.yaz.language.feature.models

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.yaz.language.FakeEngine
import com.yaz.language.core.voice.SpeechModel
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.fakeRepository
import com.yaz.language.idle
import com.yaz.language.pumpUntil
import com.yaz.language.translate.DownloadId
import com.yaz.language.translate.DownloadManager
import com.yaz.language.translate.DownloadStatus
import com.yaz.language.translate.FilePathManager
import com.yaz.language.translate.Language
import com.yaz.language.translate.LanguageStateManager
import com.yaz.language.translate.Script
import com.yaz.language.ui.glass.LocalGlass
import com.yaz.language.ui.glass.rememberGlassLook
import com.yaz.language.ui.theme.AppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Files lost by the languages on the phone: the row and what its button does in each state, a tap on the button found by
 * its words as ProcessTextActivityTest, then the plan and the download behind it, on the engine stood in for
 * https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/test/java/com/yaz/language/processtext/ProcessTextActivityTest.kt#aFailedTranslationIsTriedAgainOrOpenedInLanguage
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class ModelsRepairTest {

    @get:Rule
    val compose = createComposeRule()

    private val app = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = scope.cancel()

    private var repairs = 0
    private var cancels = 0
    private var settings = 0

    private fun draw(repair: RepairRow?, networkAllowed: Boolean = true) = compose.setContent {
        AppTheme {
            CompositionLocalProvider(LocalGlass provides rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)) {
                ModelsContent(
                    speech = SpeechUi(
                        micGranted = true, micRefusedForGood = false, voiceInput = true, voiceKeyboard = true, phoneRecognizer = true,
                        usesSystem = true, pin = SpeechModel.BASE, state = SpeechModel.State.Ready, metered = false
                    ),
                    rows = listOf(LanguageRow(Language("fr", "French", "French", Script.LATIN), true, 31_000_000L, null)),
                    networkAllowed = networkAllowed,
                    focus = null,
                    actions = ModelsActions(
                        onSettings = { settings++ }, onRepair = { repairs++ }, onCancelRepair = { cancels++ }
                    ),
                    repair = repair
                )
            }
        }
    }

    private fun tap(label: String) {
        compose.onNodeWithText(label).performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun nothingMissingShowsNoRow() {
        draw(null)
        compose.onNodeWithText("Some files are missing").assertDoesNotExist()
        compose.onNodeWithText("Repair").assertDoesNotExist()
    }

    @Test
    fun missingFilesHeadTheLanguagesAndAreGotOnTheTap() {
        draw(RepairRow(18_000_000L, null))
        val row = compose.onNodeWithText("Some files are missing").performScrollTo().getBoundsInRoot()
        assertTrue(row.top < compose.onNodeWithText("French").getBoundsInRoot().top)
        compose.onNodeWithText("18 MB").assertExists()
        assertEquals(0, repairs)
        tap("Repair")
        assertEquals(1, repairs)
        assertEquals(0, settings)
    }

    @Test
    fun aRepairOnItsWayIsCancelled() {
        draw(RepairRow(18_000_000L, DownloadStatus.Running(done = 42L, total = 100L)))
        compose.onNodeWithText("Getting it, 42%").assertExists()
        compose.onNodeWithText("Repair").assertDoesNotExist()
        tap("Cancel")
        assertEquals(1, cancels)
    }

    @Test
    fun aFailedRepairIsTriedAgain() {
        draw(RepairRow(18_000_000L, DownloadStatus.Failed("offline")))
        compose.onNodeWithText("Could not get it").assertExists()
        tap("Retry")
        assertEquals(1, repairs)
    }

    @Test
    fun withTheNetworkOffTheRowLeadsToSettings() {
        draw(RepairRow(18_000_000L, DownloadStatus.Failed("offline")), networkAllowed = false)
        compose.onNodeWithText("Retry").assertDoesNotExist()
        compose.onAllNodesWithText("The network is off").assertCountEquals(1)
        tap("Settings")
        assertEquals(1, settings)
        assertEquals(0, repairs)
    }

    private inner class Core(val engine: FakeEngine) {
        val store = SettingsStore(app)
        private val repository = fakeRepository(engine)
        private val states = LanguageStateManager(scope, repository)
        val downloads = DownloadManager(scope, repository, FilePathManager(app), store)
        val model = ModelsViewModel(store, states, downloads)

        /** The disk read again, as each opening of the screen does. */
        fun refresh() = states.refreshLanguageAvailability()
    }

    @Test
    fun thePlanFollowsTheCatalogue() {
        val core = Core(FakeEngine(setOf("fr")))
        idle()
        assertNull(core.model.repair.value)
        core.engine.missingBytes = 18_000_000L
        core.refresh()
        pumpUntil("the missing files are seen") { core.model.repair.value == RepairRow(18_000_000L, null) }
        // Nothing is fetched before the tap
        assertTrue(core.downloads.state.value.isEmpty())
    }

    @Test
    fun aRepairThatEndsTakesTheRowAway() {
        val core = Core(FakeEngine(setOf("fr")).apply { missingBytes = 18_000_000L; fileIsBack = true })
        pumpUntil("the missing files are seen") { core.model.repair.value != null }
        core.model.repair()
        pumpUntil("the row leaves") { core.model.repair.value == null }
    }

    @Test
    fun aRefusedFileIsAFailureAndCancelForgetsIt() {
        val core = Core(FakeEngine(setOf("fr")).apply { missingBytes = 18_000_000L })
        pumpUntil("the missing files are seen") { core.model.repair.value != null }
        // The file stood in for is in no catalogue: the installer's own checks refuse it before any connection
        core.model.repair()
        pumpUntil("the failure shows") { core.model.repair.value?.status is DownloadStatus.Failed }
        core.model.cancelRepair()
        pumpUntil("the row is as at first") { core.model.repair.value == RepairRow(18_000_000L, null) }
    }

    @Test
    fun withTheNetworkOffNothingIsQueued() {
        val core = Core(FakeEngine(setOf("fr")).apply { missingBytes = 18_000_000L })
        core.store.update { it.copy(networkAllowed = false) }
        core.model.repair()
        assertNull(core.downloads.state.value[DownloadId.Repair])
    }
}
