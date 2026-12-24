package com.yaz.language.screenshot

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.language.core.voice.SpeechModel
import com.yaz.language.feature.models.LanguageRow
import com.yaz.language.feature.models.ModelsActions
import com.yaz.language.feature.models.ModelsContent
import com.yaz.language.feature.models.RepairRow
import com.yaz.language.feature.models.SpeechUi
import com.yaz.language.translate.DownloadStatus
import com.yaz.language.translate.Language
import com.yaz.language.translate.Script
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Models screen as drawn on a phone and a tablet, by day and by night, with fixed data. Written as SMS's
 * PersonPageScreenshotTest
 * https://github.com/213YaZ786/SMS/blob/main/app/src/test/java/com/yaz/sms/feature/thread/PersonPageScreenshotTest.kt
 * (the capture itself is ScreenshotBase's): the speech section with nothing done and with everything done, and the
 * languages with English, one on the phone, one to get, one that failed, and the Network switch off.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ModelsScreenshotTest : ScreenshotBase() {

    private fun language(code: String, name: String, script: Script = Script.LATIN) = Language(code, name, name, script)

    private val rows = listOf(
        LanguageRow(language("en", "English"), installed = true, bytes = 0L, status = null),
        LanguageRow(language("fr", "French"), installed = true, bytes = 31_000_000L, status = null),
        LanguageRow(language("ar", "Arabic", Script.ARABIC), installed = false, bytes = 33_500_000L, status = null),
        LanguageRow(language("de", "German"), installed = false, bytes = 30_200_000L, status = DownloadStatus.Failed("offline"))
    )

    private val todo = SpeechUi(
        micGranted = false, micRefusedForGood = false, voiceInput = false, voiceKeyboard = false,
        phoneRecognizer = false, usesSystem = false, pin = SpeechModel.BASE, state = SpeechModel.State.Missing, metered = false
    )

    private val done = SpeechUi(
        micGranted = true, micRefusedForGood = false, voiceInput = true, voiceKeyboard = true,
        phoneRecognizer = true, usesSystem = false, pin = SpeechModel.SMALL, state = SpeechModel.State.Ready, metered = false
    )

    // The Whisper model on its way, at 42 %.
    private val fetching = SpeechUi(
        micGranted = true, micRefusedForGood = false, voiceInput = true, voiceKeyboard = true,
        phoneRecognizer = false, usesSystem = false, pin = SpeechModel.BASE, state = SpeechModel.State.Fetching(0.42f), metered = false
    )

    // The speech model's fetch failed.
    private val failed = SpeechUi(
        micGranted = true, micRefusedForGood = false, voiceInput = false, voiceKeyboard = true,
        phoneRecognizer = false, usesSystem = false, pin = SpeechModel.BASE, state = SpeechModel.State.Failed, metered = false
    )

    // Arabic downloading, at 60 %.
    private val rowsGetting = rows.map {
        if (it.language.code == "ar") it.copy(status = DownloadStatus.Running(done = 60L, total = 100L)) else it
    }

    // The screen with nothing wired: a tap does nothing, the pictures show the state.
    @Composable
    private fun Models(speech: SpeechUi, networkAllowed: Boolean = true, rows: List<LanguageRow> = this.rows) =
        ModelsContent(speech = speech, rows = rows, networkAllowed = networkAllowed, focus = null, actions = ModelsActions())

    @Test
    fun toDo() = capture("models_to_do") { Models(todo) }

    @Test
    fun allDone() = capture("models_all_done") { Models(done) }

    @Test
    fun networkOff() = capture("models_network_off") { Models(todo, networkAllowed = false) }

    // With the Network switch off, a failed fetch offers Settings, never a Retry that could do nothing: the case above
    // with a failed fetch (https://github.com/213YaZ786/Language/blob/main/app/src/test/java/com/yaz/language/screenshot/ModelsScreenshotTest.kt#ModelsScreenshotTest)
    @Test
    fun networkOffNeverOffersRetry() = capture(
        "models_network_off_failed",
        screens = listOf("phone" to "w411dp-h914dp-420dpi"),
        interact = {
            compose.onNodeWithText("Retry").assertDoesNotExist()
            // The speech row and the two languages not on the phone
            compose.onAllNodesWithText("Settings").assertCountEquals(3)
        }
    ) { Models(failed, networkAllowed = false) }

    // A running download, taken from this test's own cases above (https://github.com/213YaZ786/Language/blob/main/app/src/test/java/com/yaz/language/screenshot/ModelsScreenshotTest.kt#ModelsScreenshotTest)
    @Test
    fun fetching() = capture("models_fetching") { Models(fetching, rows = rowsGetting) }

    // The repair's row at the head of the languages, the list brought up to it: missing files, their way back, a
    // failure, the Network switch off (this test's own cases above)
    // https://github.com/213YaZ786/Language/blob/main/app/src/test/java/com/yaz/language/screenshot/ModelsScreenshotTest.kt#ModelsScreenshotTest
    private val phone = listOf("phone" to "w411dp-h914dp-420dpi")
    private val missing = RepairRow(18_400_000L, null)

    private fun repairing(
        name: String,
        repair: RepairRow,
        networkAllowed: Boolean = true,
        fontScale: Float = 1f,
        screens: List<Pair<String, String>> = phone
    ) = capture(name, screens = screens, interact = { compose.onNodeWithText("German").performScrollTo() }) {
        DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(fontScale)) {
            ModelsContent(
                speech = done, rows = rows, networkAllowed = networkAllowed, focus = null, actions = ModelsActions(), repair = repair
            )
        }
    }

    @Test
    fun repair() = repairing(
        "models_repair", missing, screens = phone + ("tablet" to "w1280dp-h800dp-320dpi") + ("phone320" to "w320dp-h640dp-420dpi")
    )

    @Test
    fun repairRunning() = repairing("models_repair_running", missing.copy(status = DownloadStatus.Running(done = 42L, total = 100L)))

    @Test
    fun repairFailed() = repairing("models_repair_failed", missing.copy(status = DownloadStatus.Failed("offline")))

    @Test
    fun repairNetworkOff() = repairing("models_repair_network_off", missing, networkAllowed = false)

    @Test
    fun repairHugeFont() = repairing("models_repair_huge_font", missing, fontScale = 2f)
}
