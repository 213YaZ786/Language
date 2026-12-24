package com.yaz.language.ime

import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yaz.language.R
import com.yaz.language.feature.home.MicButton
import com.yaz.language.feature.thumbArrangement
import com.yaz.language.feature.home.Phase
import com.yaz.language.recognize.Problem
import com.yaz.language.ui.component.BoldButton
import com.yaz.language.ui.component.BoldIconButton
import com.yaz.language.ui.component.PageGutter
import com.yaz.language.ui.component.QuietButton
import com.yaz.language.ui.component.rememberHaptics
import com.yaz.language.ui.glass.LocalGlass
import com.yaz.language.ui.glass.glassGround
import com.yaz.language.ui.glass.rememberGlassLook
import com.yaz.language.ui.icon.AppIcons
import com.yaz.language.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** What the panel's buttons do; the service answers each. */
class PanelKeys(
    val onMic: () -> Unit,
    val onSettings: () -> Unit,
    val onKeyboard: () -> Unit,
    val onUndo: () -> Unit,
    val onRedo: () -> Unit,
    val onBackspace: () -> Unit,
    val onAction: () -> Unit,
    val onReturn: () -> Unit,
    val onClearUnselected: () -> Unit,
    /** The button of a problem: Language opens, where the microphone or the engine is settled. */
    val onProblem: () -> Unit,
    /** The dictation dropped, nothing written, the keyboard staying. */
    val onCancel: () -> Unit,
)

/** The panel's height at rest as while it listens: the top keys, the middle's button and the mic at its full swell. */
private val PanelMinHeight = 248.dp

/** The mic at the loudest voice. */
private const val FULL_SWELL = 1.15f

/**
 * The voice keyboard's panel: the mic big in the middle, swelling with the voice as HomeScreen's try zone does, round
 * glass keys around it (Transcribro's VoiceInput keys: settings, previous keyboard, undo, redo, backspace, the editor's
 * action, return, "Clear Unselected"), a line for where it stands. An input window has nothing behind it to blur, so the
 * panel paints the ground as AppSurface does (glassGround). Height 248 dp, 560 dp wide at most and centred on a tablet,
 * above the navigation bar. The theme and glass wrapper is AppSurface's (without its activity bars).
 */
@Composable
fun VoicePanel(state: ImeState, keys: PanelKeys) {
    val dark = isSystemInDarkTheme()
    AppTheme(darkTheme = dark) {
        val look = rememberGlassLook(MaterialTheme.colorScheme, true)
        CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .glassGround(look, MaterialTheme.colorScheme.background)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentAlignment = Alignment.TopCenter
            ) {
                // A minimum, not a fixed height: an input window may grow with a longer language or the 200 % font, up to
                // half the screen (heightIn, https://developer.android.com/develop/ui/compose/layouts/size); beyond that
                // the keys scroll up and down inside it, never sideways.
                val most = maxOf(PanelMinHeight, (LocalConfiguration.current.screenHeightDp / 2).dp)
                Box(
                    Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .heightIn(min = PanelMinHeight, max = most)
                        .padding(horizontal = PageGutter, vertical = 12.dp)
                ) {
                    if (state.password) PasswordPanel(keys) else Keys(state, keys)
                }
            }
        }
    }
}

/** A password field: no dictation, only the way back to the keyboard. */
@Composable
private fun PasswordPanel(keys: PanelKeys) {
    val haptics = rememberHaptics()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxWidth().heightIn(min = PanelMinHeight - 24.dp).verticalScroll(rememberScrollState())
    ) {
        Text(
            "No dictation in password fields",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Key(AppIcons.Keyboard, "Previous keyboard") { haptics.tick(); keys.onKeyboard() }
    }
}

@Composable
private fun Keys(state: ImeState, keys: PanelKeys) {
    val haptics = rememberHaptics()
    val heard = state.heard
    val listening = heard.phase == Phase.LISTENING

    // A feel for listening starting and ending, and for a failure, as the panel of an app's mic.
    var wasListening by remember { mutableStateOf(listening) }
    LaunchedEffect(listening) {
        if (listening != wasListening) {
            if (listening) haptics.firm() else haptics.done()
            wasListening = listening
        }
    }
    LaunchedEffect(heard.note) { if (heard.note != null) haptics.reject() }

    // Loudness 0 to 1 (Heard.loudness) swells the mic from 1.0 to 1.15, as the try zone's.
    val target = if (listening) 1f + (FULL_SWELL - 1f) * heard.loudness else 1f
    val swell by animateFloatAsState(target, MaterialTheme.motionScheme.fastSpatialSpec(), label = "swell")

    Column(Modifier.fillMaxWidth().heightIn(min = PanelMinHeight - 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = thumbArrangement(), verticalAlignment = Alignment.CenterVertically) {
            Key(AppIcons.Settings, "Settings") { haptics.tick(); keys.onSettings() }
            Spacer(Modifier.size(8.dp))
            Key(AppIcons.Keyboard, "Previous keyboard") { haptics.tick(); keys.onKeyboard() }
            // The state between the keys, so the row has no hole (the user's rule: rows fill their width)
            Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                val failed = heard.note != null
                Text(
                    heard.note ?: when (heard.phase) {
                        Phase.LISTENING -> "Listening…"
                        Phase.STOPPING -> "Writing out…"
                        Phase.STARTING -> "Starting…"
                        Phase.IDLE -> "Ready"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    // Wraps between words on as many lines as it needs, never cut.
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            Key(AppIcons.DeleteSweep, "Clear unselected text") { haptics.tick(); keys.onClearUnselected() }
            Spacer(Modifier.size(8.dp))
            Key(AppIcons.KeyboardReturn, "Return") { haptics.tick(); keys.onReturn() }
        }

        val problem = state.problem
        // The middle keeps a button's height (its label's line and Material's 8 dp above and under it, 48 dp at least)
        // while it is empty, so nothing moves when one comes or goes
        val line = with(LocalDensity.current) { MaterialTheme.typography.labelLarge.lineHeight.toDp() }
        Box(Modifier.fillMaxWidth().heightIn(min = maxOf(48.dp, line + 16.dp)), contentAlignment = Alignment.Center) {
            // Transcribro's "Cancel Recognition", there only while there is something to cancel
            // https://raw.githubusercontent.com/soupslurpr/Transcribro/main/app/src/main/kotlin/dev/soupslurpr/transcribro/ui/voiceinput/VoiceInput.kt#L519-L536
            val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            androidx.compose.animation.AnimatedVisibility(
                visible = heard.phase != Phase.IDLE,
                enter = fadeIn(effects),
                exit = fadeOut(effects)
            ) {
                QuietButton(onClick = keys.onCancel) {
                    Text(stringResource(R.string.cancel), textAlign = TextAlign.Center)
                }
            }
            if (problem != null && heard.phase == Phase.IDLE) {
                BoldButton(onClick = { haptics.tick(); keys.onProblem() }) {
                    Text(if (problem == Problem.MICROPHONE) "Allow the microphone" else "Choose an engine", textAlign = TextAlign.Center)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = thumbArrangement(Arrangement.SpaceEvenly), verticalAlignment = Alignment.CenterVertically) {
            RepeatKey(AppIcons.Undo, "Undo") { keys.onUndo() }
            RepeatKey(AppIcons.Redo, "Redo") { keys.onRedo() }
            // As high as the full swell: the scroll cuts what passes its top or foot. As wide as the mic at rest, or the
            // five keys would not fit in 320 dp; nothing cuts it on the sides.
            val mic = IconButtonDefaults.largeContainerSize()
            Box(Modifier.width(mic.width).height(mic.height * FULL_SWELL), contentAlignment = Alignment.Center) {
                MicButton(
                    onClick = { haptics.tick(); keys.onMic() },
                    modifier = Modifier.size(mic).graphicsLayer { scaleX = swell; scaleY = swell }
                ) {
                    Icon(
                        if (listening) AppIcons.Stop else AppIcons.Mic,
                        contentDescription = if (listening) "Stop listening" else "Start listening",
                        modifier = Modifier.size(IconButtonDefaults.largeIconSize)
                    )
                }
            }
            RepeatKey(AppIcons.Backspace, "Backspace") { keys.onBackspace() }
            ActionKey(state.action) { haptics.tick(); keys.onAction() }
        }
    }
}

/** A round glass key of 48 dp. */
@Composable
private fun Key(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    BoldIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(24.dp))
    }
}

/**
 * The editor's action key, its icon by the action as Transcribro's mapping (next, go, send, done, previous, search; a
 * field with none shows a barred circle and the key is off). A field that leaves the action to the keyboard is Done.
 */
@Composable
private fun ActionKey(action: Int, onClick: () -> Unit) {
    val (icon, description) = when (action) {
        EditorInfo.IME_ACTION_NEXT -> AppIcons.NavigateNext to "Next"
        EditorInfo.IME_ACTION_GO -> AppIcons.ArrowRightAlt to "Go"
        EditorInfo.IME_ACTION_SEND -> AppIcons.Send to "Send"
        EditorInfo.IME_ACTION_PREVIOUS -> AppIcons.NavigateBefore to "Previous"
        EditorInfo.IME_ACTION_SEARCH -> AppIcons.Search to "Search"
        EditorInfo.IME_ACTION_NONE -> AppIcons.Block to "No action"
        else -> AppIcons.Done to "Done"
    }
    Key(icon, description, enabled = action != EditorInfo.IME_ACTION_NONE, onClick = onClick)
}

/**
 * A key that repeats while it is held, as Transcribro's backspace, undo and redo do (its longPressableKey waits for
 * the press, then repeats at the platform's key repeat delay)
 * https://github.com/soupslurpr/Transcribro/blob/main/app/src/main/kotlin/dev/soupslurpr/transcribro/ui/reusablecomposables/LongPressable.kt
 * with ViewConfiguration.getKeyRepeatTimeout and getKeyRepeatDelay
 * https://developer.android.com/reference/android/view/ViewConfiguration#getKeyRepeatTimeout()
 * The press is watched in the initial pointer pass, so the button's own tap is untouched; a tap that ends a hold that
 * repeated does not act once more.
 */
@Composable
private fun RepeatKey(icon: ImageVector, description: String, onKey: () -> Unit) {
    val haptics = rememberHaptics()
    val act by rememberUpdatedState(onKey)
    var pressed by remember { mutableStateOf(false) }
    var repeated by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (pressed) {
            delay(ViewConfiguration.getKeyRepeatTimeout().toLong())
            repeated = true
            haptics.firm()
            while (isActive) {
                act()
                delay(ViewConfiguration.getKeyRepeatDelay().toLong())
            }
        }
    }
    BoldIconButton(
        onClick = {
            if (!repeated) { haptics.tick(); act() }
            repeated = false
        },
        modifier = Modifier
            .size(48.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    repeated = false
                    pressed = true
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                    pressed = false
                }
            }
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(24.dp))
    }
}
