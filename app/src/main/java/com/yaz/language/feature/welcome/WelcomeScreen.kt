/*
 * The welcome guide as tiles, after FlorisBoard's SetupScreen: every step is read from the system (what is enabled,
 * selected, allowed) and shown done or not, the tiles are Modules' SetupTiles.
 *
 * Copyright (C) 2021-2025 The FlorisBoard Contributors, Apache License 2.0
 * (http://www.apache.org/licenses/LICENSE-2.0), translated from
 * https://github.com/florisboard/florisboard/blob/main/app/src/main/kotlin/dev/patrickgold/florisboard/app/setup/SetupScreen.kt
 */
package com.yaz.language.feature.welcome

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yaz.language.core.VoiceSpeech
import com.yaz.language.core.update.StoreLink
import com.yaz.language.core.update.Updates
import com.yaz.language.core.voice.SpeechModel
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.feature.common.isPhoneVoiceInput
import com.yaz.language.feature.common.openVoiceInputSettings
import com.yaz.language.feature.common.rememberMicrophone
import com.yaz.language.translate.LanguageStateManager
import com.yaz.language.translate.localizedName
import com.yaz.language.ui.component.LoadingMark
import com.yaz.language.ui.component.PageGutter
import com.yaz.language.ui.component.SetupTile
import com.yaz.language.ui.component.SetupTileGrid
import com.yaz.language.ui.component.StartCookie
import com.yaz.language.ui.icon.AppIcons
import org.koin.compose.koinInject

/**
 * The few choices worth making, the best one already set, as tiles: each is read from the system again each time the
 * screen comes back (SetupScreen reads isFlorisBoardEnabled, isFlorisBoardSelected and hasNotificationPermission,
 * and sets the current step from them), and turns done by itself. [onLanguages] opens the Models screen,
 * [onSettings] Settings, where the Network switch is.
 * Ported from WelcomeScreen of SMS (the model for this phone chosen, fetched on a tap, its progress shown; our own
 * app, from which this screen was copied)
 * https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/feature/main/WelcomeScreen.kt#WelcomeScreen
 * Steps, only the choices that matter (the user, 2026-11-06; the rest takes the best preset, never asked): the
 * microphone, the engine, Language as the phone's voice input (these three required), the languages, and updates
 * only when the app does not update through Store (SetupScreen shows a step only when it applies, as its
 * notification step on API 33+). The voice keyboard stays on the Models screen, off by default. Last, the
 * Left-handed switch (the user).
 */
@Composable
fun rememberSetupTiles(onLanguages: () -> Unit, onSettings: () -> Unit): List<SetupTile> {
    val context = LocalContext.current
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val speech: VoiceSpeech = koinInject()
    val states: LanguageStateManager = koinInject()
    val model = speech.model
    val mic = rememberMicrophone()
    val state by model.state.collectAsState()
    @Suppress("UNUSED_VARIABLE") val system by model.system.collectAsState()
    val available by states.languageState.collectAsState()
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        model.recheck()
        onPauseOrDispose { }
    }
    val metered = remember { model.metered() }
    val isVoiceInput = remember(checks) { isPhoneVoiceInput(context) }
    // When Store installs the app's updates, the guide asks nothing about them.
    val viaStore = remember(checks) { StoreLink.viaStore(context) }
    val canInstall = remember(checks) { Updates.canInstall(context) }
    val hasNotificationPermission = remember(checks) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val requestNotification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { checks++ }

    // The phone's recognizer when it has the language, else the model for this phone, already chosen.
    val engine = if (model.usesSystem) "This phone's recognizer" else "Whisper ${model.pin.label}, ${model.pin.bytes / 1_000_000} MB"
    // Every language with a model in, English apart (it needs none).
    val installed = available.availableLanguages
        .filter { !it.language.isEnglish && it.availability.translatorFiles }
        .map { it.language.localizedName() }

    return listOfNotNull(
        SetupTile(
            id = "microphone", name = "Microphone", title = "Microphone", icon = AppIcons.Mic,
            state = when {
                mic.granted -> "Allowed"
                mic.refusedForGood -> "Refused"
                else -> "Not allowed"
            },
            summary = "",
            done = mic.granted, required = true, error = mic.refusedForGood,
            onClick = mic.request
        ),
        // Nothing is fetched with the Network switch off, a retry would do nothing: the tile opens Settings
        if (!settings.networkAllowed && (state == SpeechModel.State.Missing || state == SpeechModel.State.Failed)) SetupTile(
            id = "engine", name = "Speech engine", title = "Speech engine", icon = AppIcons.Memory,
            state = "Network off\nSettings",
            summary = "",
            done = false, required = true, error = true,
            onClick = onSettings
        ) else when (val s = state) {
            is SpeechModel.State.Fetching -> SetupTile(
                id = "engine", name = "Speech engine", title = "Speech engine", icon = AppIcons.Memory,
                state = "${(s.done * 100).toInt()} %",
                summary = "",
                done = false, required = true, progress = s.done,
                onClick = { model.cancel() }
            )
            SpeechModel.State.Failed -> SetupTile(
                id = "engine", name = "Speech engine", title = "Speech engine", icon = AppIcons.Memory,
                state = "Could not get it",
                summary = "",
                done = false, required = true, error = true,
                onClick = { model.fetch() }
            )
            SpeechModel.State.Missing, SpeechModel.State.Ready -> SetupTile(
                id = "engine", name = "Speech engine", title = "Speech engine", icon = AppIcons.Memory,
                state = if (s == SpeechModel.State.Missing && metered) "$engine\nOn mobile data" else engine,
                summary = "",
                done = s == SpeechModel.State.Ready, required = true,
                onClick = { if (s == SpeechModel.State.Missing) model.fetch() }
            )
        },
        SetupTile(
            id = "voiceInput", name = "Voice input", title = "Voice input", icon = AppIcons.GraphicEq,
            state = if (isVoiceInput) "Language" else "Not chosen",
            summary = "",
            done = isVoiceInput, required = true,
            onClick = { openVoiceInputSettings(context) }
        ),
        SetupTile(
            id = "languages", name = "Languages", title = "Languages", icon = AppIcons.Translate,
            state = installed.joinToString(", ").ifEmpty { "None yet" },
            summary = "",
            done = installed.isNotEmpty(), required = false,
            onClick = onLanguages
        ),
        if (!viaStore) SetupTile(
            id = "updates", name = "Updates", title = "Updates", icon = AppIcons.Update,
            state = when {
                !hasNotificationPermission -> "Notifications off"
                !canInstall -> "Installs not allowed"
                else -> "Allowed"
            },
            summary = "",
            done = hasNotificationPermission && canInstall, required = false,
            onClick = {
                if (!hasNotificationPermission) requestNotification.launch(Manifest.permission.POST_NOTIFICATIONS)
                else if (!canInstall) Updates.allowInstalls(context)
            }
        ) else null,
        SetupTile(
            id = "leftHanded", name = "Left-handed", title = "Left-handed", icon = AppIcons.SwipeLeft,
            state = if (settings.leftHanded) "On" else "Off",
            summary = "",
            done = true, required = false,
            onClick = { store.update { it.copy(leftHanded = !it.leftHanded) } }
        )
    )
}

/**
 * The guide: the mark, what the app does in one line, the tiles, then Start (Done when reopened from Settings), open
 * whatever is left (a tile can wait). Laid out as SetupScreen: header, steps, footer with the one button.
 * Ported from SetupScreen#SetupScreen of
 * https://github.com/florisboard/florisboard/blob/main/app/src/main/kotlin/dev/patrickgold/florisboard/app/setup/SetupScreen.kt
 */
@Composable
fun WelcomeScreen(reopened: Boolean, onLanguages: () -> Unit, onSettings: () -> Unit, onStart: (origin: Offset) -> Unit) {
    val steps = rememberSetupTiles(onLanguages, onSettings)
    WelcomeContent(steps, reopened, onStart)
}

/**
 * What the guide draws from the tiles it is given: the layout of SetupScreen (header, steps, footer with the one
 * button) as one block centred on the screen, split from [WelcomeScreen] as HomeScreen is from HomeContent, so that a
 * picture can be taken with fixed tiles, without the system checks. Ported from
 * https://github.com/florisboard/florisboard/blob/main/app/src/main/kotlin/dev/patrickgold/florisboard/app/setup/SetupScreen.kt#SetupScreen
 * and split as
 * https://github.com/213YaZ786/Language/blob/main/app/src/main/java/com/yaz/language/feature/home/HomeScreen.kt#HomeContent
 */
@Composable
internal fun WelcomeContent(tiles: List<SetupTile>, reopened: Boolean, onStart: (origin: Offset) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = maxHeight
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                // At least the screen's height, so a short guide sits in its middle and a long one scrolls.
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().heightIn(min = screen)
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                // The mark turning, Language's own size, 140 dp (the user, 2026-11-07).
                LoadingMark(size = 140.dp)
                Spacer(Modifier.height(16.dp))
                Text(
                    "Dictation and translation",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = PageGutter)
                )
                Spacer(Modifier.height(24.dp))
                SetupTileGrid(tiles)
                Spacer(Modifier.height(40.dp))
                StartCookie(if (reopened) "Done" else "Start", onClick = onStart)
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}
