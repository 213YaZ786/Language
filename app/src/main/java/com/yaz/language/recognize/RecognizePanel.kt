package com.yaz.language.recognize

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scrim
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.yaz.language.feature.home.Heard
import com.yaz.language.feature.home.MicButton
import com.yaz.language.feature.home.Phase
import com.yaz.language.ui.component.BoldButton
import com.yaz.language.ui.component.PageGutter
import com.yaz.language.ui.component.ZoneSurface
import com.yaz.language.ui.icon.AppIcons
import java.util.Locale

/**
 * The panel an app's mic opens (RecognizerIntent.ACTION_RECOGNIZE_SPEECH): a glass sheet at the bottom of a dimmed
 * window, over the app that asked. Content after Google's speech panel (a line to say what to speak, the language,
 * a mic that follows the voice, "Try again") and Apple's dictation (the words appear as they are said, a tap ends),
 * with the mic and the live words of HomeScreen's TryZone (swell by loudness, said words then the ones still coming
 * in a lighter colour, scrolled to the end); the slide and fade of Compose's AnimatedVisibility
 * https://developer.android.com/develop/ui/compose/animation/composables-modifiers#animatedvisibility
 * A tap outside the sheet cancels, as Transcribro's activity closes when left.
 */
@Composable
fun RecognizePanel(
    shown: MutableTransitionState<Boolean>,
    asked: Asked,
    heard: Heard,
    problem: Problem?,
    onMic: () -> Unit,
    onAction: () -> Unit,
    onCancel: () -> Unit,
) {
    // As ModalBottomSheet lays out: a group for TalkBack with the scrim beside the sheet, one named action, the window
    // already dimmed so the scrim draws nothing
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ModalBottomSheet.kt#L141-L160
    Box(
        Modifier
            .fillMaxSize()
            .semantics { isTraversalGroup = true },
        contentAlignment = Alignment.BottomCenter
    ) {
        Scrim(contentDescription = "Cancel", onClick = onCancel, color = Color.Transparent)
        // The sheet moves on the theme's motion scheme: the slide is spatial, the fade an effect
        val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        AnimatedVisibility(
            visibleState = shown,
            enter = slideInVertically(spatial, initialOffsetY = { it }) + fadeIn(effects),
            exit = slideOutVertically(spatial, targetOffsetY = { it }) + fadeOut(effects),
            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(start = PageGutter, end = PageGutter, bottom = PageGutter)
        ) {
            // Taps on the sheet itself are not "outside": they stop here, with no action of their own to be read.
            Box(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures {} }
            ) {
                Sheet(asked, heard, problem, onMic, onAction)
            }
        }
    }
}

@Composable
private fun Sheet(asked: Asked, heard: Heard, problem: Problem?, onMic: () -> Unit, onAction: () -> Unit) {
    val listening = heard.phase == Phase.LISTENING
    // Loudness 0 to 1 (Heard.loudness) swells the mic from 1.0 to 1.15, as the try zone's.
    val target = if (listening) 1f + 0.15f * heard.loudness else 1f
    val swell by animateFloatAsState(target, MaterialTheme.motionScheme.fastSpatialSpec(), label = "swell")
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val words = remember(heard.committed, heard.partial, quiet) {
        buildAnnotatedString {
            append(heard.committed)
            if (heard.partial.isNotBlank()) {
                if (heard.committed.isNotBlank()) append(" ")
                withStyle(SpanStyle(color = quiet)) { append(heard.partial) }
            }
        }
    }
    val scroll = rememberScrollState()
    LaunchedEffect(words) { scroll.animateScrollTo(scroll.maxValue) }
    val language = remember(asked.language) {
        asked.language.getDisplayName(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

    ZoneSurface(shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
        // Nothing is cut: a sheet taller than the window (a long caption, 200 % on a small phone) scrolls
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp)
        ) {
            asked.caption?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            }
            // The language does nothing when touched, so it is plain text, no pill (the user, 2026-10-30; M3 titles are text, not containers,
            // https://m3.material.io/components/top-app-bar/overview).
            Text(
                language,
                style = MaterialTheme.typography.labelLarge,
                color = quiet,
                textAlign = TextAlign.Center
            )
            // Home's mic at Material's large icon button size, its swell drawn over the room around it
            MicButton(
                onClick = onMic,
                modifier = Modifier.size(IconButtonDefaults.largeContainerSize()).graphicsLayer { scaleX = swell; scaleY = swell }
            ) {
                Icon(
                    if (listening) AppIcons.Stop else AppIcons.Mic,
                    contentDescription = if (listening) "Stop listening" else "Start listening",
                    modifier = Modifier.size(IconButtonDefaults.largeIconSize)
                )
            }
            // Four lines high with no words as with many: the sheet never grows while the words come. The four lines are
            // the text's own, laid at any font size (minLines), where a height worked out from the line height clipped
            // the first line at 200 %
            // https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/BasicText.kt#BasicText
            // not ported: the rest of BasicText (selection, autoSize's passes, the AnnotatedString form)
            Box(Modifier.fillMaxWidth()) {
                Text("", style = MaterialTheme.typography.bodyLarge, minLines = 4)
                Box(Modifier.matchParentSize().verticalScroll(scroll)) {
                    if (heard.text.isNotBlank()) {
                        Text(words, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            val failed = heard.note != null
            Text(
                heard.note ?: when (heard.phase) {
                    Phase.LISTENING -> "Listening…"
                    Phase.STOPPING -> "Writing out…"
                    Phase.STARTING -> "Starting…"
                    Phase.IDLE -> "Ready"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (failed) MaterialTheme.colorScheme.error else quiet,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            // The button's room is kept whether it shows or not (a glass button's 48 dp)
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                if (failed && heard.phase == Phase.IDLE) {
                    BoldButton(onClick = onAction, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            when (problem) {
                                Problem.MICROPHONE -> "Open settings"
                                Problem.ENGINE -> "Open Language"
                                null -> "Try again"
                            },
                            // Wraps between words in another language or at 200 %, never cut.
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
