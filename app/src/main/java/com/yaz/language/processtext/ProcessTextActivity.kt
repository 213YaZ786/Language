/*
 * Ported from DavidVentura/offline-translator v0.8.7 (commit e7716c6859e3d90b8883c667c1a3cfeef407df08), GPL-3.0:
 * https://github.com/DavidVentura/offline-translator/blob/e7716c6859e3d90b8883c667c1a3cfeef407df08/app/src/main/java/dev/davidv/translator/ProcessTextActivity.kt
 *
 * Copyright (C) 2024 David V
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * Kept: the reading of the incoming text (PROCESS_TEXT: EXTRA_PROCESS_TEXT, else EXTRA_TEXT, as a CharSequence; SEND
 * and TRANSLATE: EXTRA_TEXT), the read-only test (EXTRA_PROCESS_TEXT_READONLY, true when missing) and the reply
 * (EXTRA_PROCESS_TEXT in the result). Cut: OPEN_POPUP, a shared link, document or stream, the viewmodel and its theme,
 * and every Log (upstream logged the text; OWASP MASVS-STORAGE-2). Added: text capped at 50 000 characters and never kept;
 * the panel after this app's recognize/RecognizeActivity (translucent window, sheet at the bottom, tap outside
 * cancels, glass); iOS's Translate sheet actions (Copy Translation, Replace with Translation, Open in Translate) with
 * Listen and Share.
 *
 * Listen is Android's TextToSpeech client
 * https://developer.android.com/reference/android/speech/tts/TextToSpeech (upstream's SystemTtsText.kt is the SSML
 * reader of its own speech service, not a client; nothing of it is needed to read plain text).
 * Share excludes this panel from the chooser with Intent.EXTRA_EXCLUDE_COMPONENTS
 * https://developer.android.com/reference/android/content/Intent#EXTRA_EXCLUDE_COMPONENTS
 */
package com.yaz.language.processtext

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scrim
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.yaz.language.MainActivity
import com.yaz.language.R
import com.yaz.language.core.common.AdvancedProtection
import com.yaz.language.core.common.setSecureScreen
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.feature.home.PICK_NONE
import com.yaz.language.feature.home.PICK_SOURCE
import com.yaz.language.feature.home.PICK_TARGET
import com.yaz.language.feature.home.sourceName
import com.yaz.language.feature.thumbArrangement
import com.yaz.language.translate.Language
import com.yaz.language.translate.LanguageAvailabilityState
import com.yaz.language.translate.LanguageStateManager
import com.yaz.language.translate.TranslationCoordinator
import com.yaz.language.translate.TranslationResult
import com.yaz.language.translate.aidl.TranslateGuards
import com.yaz.language.translate.languageNameComparator
import com.yaz.language.translate.localizedName
import com.yaz.language.ui.component.BoldButton
import com.yaz.language.ui.component.ButtonGap
import com.yaz.language.ui.component.ChoiceDialog
import com.yaz.language.ui.component.LocalLeftHanded
import com.yaz.language.ui.component.PageGutter
import com.yaz.language.ui.component.WholeText
import com.yaz.language.ui.component.ZoneSurface
import com.yaz.language.ui.component.lineBreakParts
import com.yaz.language.ui.component.rememberHaptics
import com.yaz.language.ui.glass.LocalGlass
import com.yaz.language.ui.glass.rememberGlassLook
import com.yaz.language.ui.theme.AppTheme
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

/** What the panel shows. Only [Done] carries text, and it lives in memory. */
internal sealed interface Ui {
    /** [held]: what stood there when the text was asked again, whose place is kept until the answer. */
    data class Working(val held: Ui? = null) : Ui

    /** [to] is the target's name; [toCode] its catalogue code, for the voice. */
    data class Done(val to: String, val toCode: String, val translated: String, val source: String) : Ui

    /** A language to get before this text can be translated. */
    data class Missing(val name: String, val code: String) : Ui

    data object NotRecognised : Ui

    /** Nothing to translate with yet, and no single language to name. */
    data object NoLanguages : Ui

    data object Failed : Ui
}

/**
 * The panel's two languages and what each can be changed for, as offline-translator's LanguageSelectionRow takes them
 * (from, detectedInstalled, to, then its fromLanguages and toLanguages). [source] is null while the text's language is
 * the one [detected].
 * https://raw.githubusercontent.com/DavidVentura/offline-translator/v0.8.8/app/src/main/java/dev/davidv/translator/ui/components/LanguageSelectionRow.kt#L45-L70
 * not ported: LanguageSelectionRow (in ProcessTextActivity.kt#LanguageSelectionRow)
 */
internal data class PanelLanguages(
    val source: Language?,
    val detected: Language?,
    val to: Language,
    val fromLanguages: List<Language>,
    val toLanguages: List<Language>
)

/** Where a text in a language can go: a target, or nothing before a language is got (offline-translator's MainSelection). */
internal sealed interface MainSelection {
    data class Ready(val target: String) : MainSelection

    /** [code]: the language to get, null when no single one is to be named (the Models screen). */
    data class NoLanguages(val code: String?) : MainSelection
}

// offline-translator's MainSelectionRules.initial for a source already known: its default target then the others, and
// NoLanguages while no pair is installed. English needs no model of its own, so what to get for it is the other side
// https://raw.githubusercontent.com/DavidVentura/offline-translator/e7716c6859e3d90b8883c667c1a3cfeef407df08/app/src/main/java/dev/davidv/translator/MainSelection.kt#initial
internal fun initial(source: Language, availability: LanguageAvailabilityState, preferred: List<String>): MainSelection {
    if (!availability.canBeSource(source) && !source.isEnglish) return MainSelection.NoLanguages(source.code)
    val targets = availability.targetLanguages().map { it.code }
    val target = TranslateGuards.pickTarget(preferred, targets, source.code)
    return if (target != null && availability.canBeSource(source)) MainSelection.Ready(target)
    else MainSelection.NoLanguages(preferred.firstOrNull { it != source.code && it != "en" })
}

private const val COPIED_MILLIS = 2000L

/** How long the voice's answers stay, as a long Toast. */
private const val VOICE_NOTE_MILLIS = 3500L

private const val STATE_SOURCE = "source"
private const val STATE_TARGET = "target"

/** Open so a test stands in for the native engine in [translate] or in [detect]. */
open class ProcessTextActivity : ComponentActivity() {

    private val coordinator: TranslationCoordinator by inject()
    private val states: LanguageStateManager by inject()
    private val store: SettingsStore by inject()
    private val shown = MutableTransitionState(false)
    private var closing by mutableStateOf(false)
    private var ui by mutableStateOf<Ui>(Ui.Working())
    private var note by mutableStateOf<String?>(null)
    private var noteFor: Job? = null
    private var translationJob: Job? = null

    /** The pills' languages, null before the first answer or while the phone has no pair to pick from. */
    private var languages by mutableStateOf<PanelLanguages?>(null)
    private var picker by mutableIntStateOf(PICK_NONE)

    // The languages picked in this panel, as catalogue codes: null for Detect, and for the phone's language. The
    // settings keep Home's own.
    private var pickedSource: String? = null
    private var pickedTarget: String? = null
    private var clipped = false
    private var replaceable = false
    private var voice: TextToSpeech? = null
    private var voiceReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Out of screenshots under Android's Advanced Protection alone (core/common/AdvancedProtection)
        window.setSecureScreen(AdvancedProtection.isOn(this))
        val clip = TranslateGuards.clip(incomingText())
        if (clip == null) {
            // Another app's request to translate with nothing to translate: Language itself, where a text is typed
            if (intent.action == Intent.ACTION_TRANSLATE) startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }
        pickedSource = savedInstanceState?.getString(STATE_SOURCE)
        pickedTarget = savedInstanceState?.getString(STATE_TARGET)
        clipped = clip.clipped
        // Upstream: READONLY is true when the extra is missing.
        replaceable = TranslateGuards.canReplace(
            intent.action,
            runCatching { intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true) }.getOrDefault(true)
        )
        setContent { Panel() }
        // The text is not saved, so a panel made again translates again, with the languages picked; a turn of the
        // screen does not make it again (configChanges)
        replaceJob { ui = translate(clip.text) }
    }

    /**
     * One translation at a time: the one before is dropped with its answer
     * https://raw.githubusercontent.com/DavidVentura/offline-translator/v0.8.8/app/src/main/java/dev/davidv/translator/ui/TranslationSession.kt#replaceJob
     */
    private fun replaceJob(block: suspend () -> Unit) {
        translationJob?.cancel()
        translationJob = lifecycleScope.launch { block() }
    }

    // The two codes alone, never the text
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SOURCE, pickedSource)
        outState.putString(STATE_TARGET, pickedTarget)
    }

    // The panel is no longer in front: nothing keeps speaking, no engine stays bound.
    override fun onStop() {
        releaseVoice()
        super.onStop()
    }

    override fun onDestroy() {
        releaseVoice()
        super.onDestroy()
    }

    /**
     * The incoming text as upstream reads it: PROCESS_TEXT carries EXTRA_PROCESS_TEXT (EXTRA_TEXT when absent), SEND
     * and TRANSLATE carry EXTRA_TEXT. A malformed extra reads as nothing.
     * https://raw.githubusercontent.com/DavidVentura/offline-translator/v0.8.8/app/src/main/java/dev/davidv/translator/ProcessTextActivity.kt#handleIntent
     * not ported: handleIntent (in ProcessTextActivity.kt#incomingText)
     */
    private fun incomingText(): CharSequence? = runCatching {
        when (intent.action) {
            Intent.ACTION_PROCESS_TEXT ->
                if (intent.hasExtra(Intent.EXTRA_PROCESS_TEXT)) intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
                else intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_SEND, Intent.ACTION_TRANSLATE -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
            else -> null
        }
    }.getOrNull()

    /**
     * Finds the language among all of the catalogue (a text in a language that is not installed is named, not
     * mistaken for an installed one), with the source picked in Language as the hint, and translates from that source
     * when nothing is recognised, as upstream translates from its own; then the target (the phone's language, then
     * English), and translates when the pair is installed. A missing language is named for the Models screen. A source
     * picked in the panel stands instead of the detection, a target picked there comes before the phone's language.
     */
    internal open suspend fun translate(text: String): Ui {
        val catalog = states.catalog.value
        val availability = states.languageState.value
        val source = pickedSource?.let(catalog::languageByCode)
        val picked = catalog.languageByCode(store.current.sourceLanguage)
        val detected = if (source == null) detect(text, picked, catalog.languageList) else null
        val from = source
            ?: detected
            ?: picked?.takeIf(availability::canBeSource)
        val preferred = listOfNotNull(pickedTarget, TranslateGuards.codeOf(Locale.getDefault()), "en")
        if (from == null) {
            languages = panelLanguages(null, null, null, availability, preferred)
            return Ui.NotRecognised
        }

        val selection = initial(from, availability, preferred)
        languages = panelLanguages(from, detected, selection, availability, preferred)
        val to = when (selection) {
            is MainSelection.Ready -> catalog.languageByCode(selection.target) ?: return Ui.Failed
            is MainSelection.NoLanguages -> {
                val wanted = selection.code?.let(catalog::languageByCode) ?: return Ui.NoLanguages
                return Ui.Missing(wanted.localizedName(), wanted.code)
            }
        }
        if (!states.canTranslate(from, to)) return Ui.Missing(to.localizedName(), to.code)

        return when (val result = coordinator.translateText(from, to, text)) {
            is TranslationResult.Success ->
                Ui.Done(to.localizedName(), to.code, result.result.translated, text)
            is TranslationResult.Error -> Ui.Failed
        }
    }

    /** The language found in the text, the native engine's alone, so a test stands in for it. */
    internal open suspend fun detect(text: String, hint: Language?, availableLanguages: List<Language>): Language? =
        coordinator.detectLanguageRobust(text, hint, availableLanguages)

    /**
     * The pills for a text in [from]: the target it goes to, or the one it would go to once a language is got, the
     * sources on the phone and the targets [from] reaches, the lists of offline-translator's LanguageSelectionRow. The
     * target shown is always in its list. A text not recognised has no [from] and no [selection]: Detect, and every
     * target on the phone. Null when the phone has nothing to pick from.
     * https://raw.githubusercontent.com/DavidVentura/offline-translator/v0.8.8/app/src/main/java/dev/davidv/translator/ui/components/LanguageSelectionRow.kt#LanguageSelectionRow
     * not ported: LanguageSelectionRow (in ProcessTextActivity.kt#LanguageSelectionRow)
     */
    private suspend fun panelLanguages(
        from: Language?,
        detected: Language?,
        selection: MainSelection?,
        languageState: LanguageAvailabilityState,
        preferred: List<String>
    ): PanelLanguages? = withContext(Dispatchers.Default) {
        val byName = compareBy(languageNameComparator()) { language: Language -> language.localizedName() }
        val fromLanguages = languageState.sourceLanguages().sortedWith(byName)
        val to = when (selection) {
            is MainSelection.Ready -> states.languageByCode(selection.target)
            is MainSelection.NoLanguages -> preferred.filter { it != from?.code }.firstNotNullOfOrNull(states::languageByCode)
            null -> TranslateGuards.pickTarget(preferred, languageState.targetLanguages().map { it.code }, "")?.let(states::languageByCode)
        }
        if (fromLanguages.isEmpty() || to == null) return@withContext null
        val toLanguages = languageState.targetLanguages()
            .filter { it != from && it != to && (from == null || states.canTranslate(from, it)) }
        PanelLanguages(
            source = from?.takeIf { it != detected },
            detected = detected,
            to = to,
            fromLanguages = fromLanguages,
            toLanguages = (toLanguages + to).sortedWith(byName)
        )
    }

    /** A source picked in the panel, null for Detect: the pill reads it at once and the text is translated again. */
    private fun pickSource(language: Language?) {
        pickedSource = language?.code
        languages = languages?.copy(source = language, detected = null)
        retranslate()
    }

    private fun pickTarget(language: Language) {
        pickedTarget = language.code
        languages = languages?.copy(to = language)
        retranslate()
    }

    /**
     * The same text asked again, read from the intent as at first; what is shown keeps its place meanwhile
     * https://raw.githubusercontent.com/DavidVentura/offline-translator/v0.8.8/app/src/main/java/dev/davidv/translator/ui/TranslationSession.kt#retranslate
     */
    private fun retranslate() {
        voice?.stop()
        note = null
        val current = ui
        ui = current as? Ui.Working ?: Ui.Working(current)
        replaceJob { TranslateGuards.clip(incomingText())?.let { ui = translate(it.text) } }
    }

    private fun copy(done: Ui.Done) {
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText(null, done.translated))
        // "Copied" for as long as a short Toast
        say(getString(R.string.process_copied), COPIED_MILLIS)
    }

    /** What a tap answers, for as long as a Toast, then the original it stands over comes back. */
    private fun say(text: String, millis: Long) {
        note = text
        noteFor?.cancel()
        noteFor = lifecycleScope.launch {
            delay(millis)
            note = null
        }
    }

    /** Hands the translation back to the app that selected the text (iOS: Replace with Translation). */
    private fun replace(done: Ui.Done) {
        setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, done.translated))
        close()
    }

    private fun share(done: Ui.Done) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, done.translated)
        val chooser = Intent.createChooser(send, null)
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, ProcessTextActivity::class.java)))
        runCatching { startActivity(chooser) }
    }

    /** Android's TextToSpeech: the engine is bound on the first tap and released when the panel leaves the front. */
    private fun listen(done: Ui.Done) {
        val engine = voice
        if (engine != null) {
            if (voiceReady) speak(engine, done)
            return
        }
        voice = TextToSpeech(this) { status ->
            val made = voice
            if (status == TextToSpeech.SUCCESS && made != null) {
                voiceReady = true
                // Nothing is read while the text is translated again
                (ui as? Ui.Done)?.let { speak(made, it) }
            } else {
                say(getString(R.string.process_voice_failed), VOICE_NOTE_MILLIS)
                releaseVoice()
            }
        }
    }

    private fun speak(engine: TextToSpeech, done: Ui.Done) {
        val locale = Locale.forLanguageTag(TranslateGuards.tagOf(done.toCode))
        val available = engine.setLanguage(locale)
        if (available == TextToSpeech.LANG_MISSING_DATA || available == TextToSpeech.LANG_NOT_SUPPORTED) {
            say(getString(R.string.process_no_voice, done.to), VOICE_NOTE_MILLIS)
            return
        }
        // speak() refuses more than this; a longer text is told, not cut.
        if (done.translated.length > TextToSpeech.getMaxSpeechInputLength()) {
            say(getString(R.string.process_too_long_aloud), VOICE_NOTE_MILLIS)
            return
        }
        note = null
        if (engine.speak(done.translated, TextToSpeech.QUEUE_FLUSH, null, "translation") == TextToSpeech.ERROR) {
            say(getString(R.string.process_voice_failed), VOICE_NOTE_MILLIS)
        }
    }

    private fun releaseVoice() {
        voice?.run {
            stop()
            shutdown()
        }
        voice = null
        voiceReady = false
    }

    /** Language's own screens: Models for a missing language, else the app. */
    private fun openLanguage(modelsFor: String?) {
        val open = Intent(this, MainActivity::class.java)
        if (modelsFor != null) {
            open.putExtra(TranslateGuards.EXTRA_OPEN_MODELS, true)
            open.putExtra(TranslateGuards.EXTRA_MODELS_LANGUAGE, modelsFor)
        } else {
            // The text goes with it, one past the cap when it was longer, so Home says it was cut
            incomingText()?.let { open.putExtra(TranslateGuards.EXTRA_HOME_TEXT, it.toString().take(TranslateGuards.MAX_CHARS + 1)) }
        }
        startActivity(open)
        cancel()
    }

    private fun cancel() {
        setResult(RESULT_CANCELED)
        close()
    }

    /** The sheet slides down, then the activity ends (Panel). */
    private fun close() {
        closing = true
        shown.targetState = false
    }

    /**
     * The window of the panel, as RecognizeActivity's: the app's theme and glass over a window that stays see-through,
     * bars transparent.
     */
    @Composable
    private fun Panel() {
        val dark = isSystemInDarkTheme()
        DisposableEffect(dark) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
            )
            onDispose { }
        }
        AppTheme(darkTheme = dark) {
            val look = rememberGlassLook(MaterialTheme.colorScheme, true)
            val hand = LocalLeftHanded provides store.current.leftHanded
            CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground, hand) {
                val haptics = rememberHaptics()
                LaunchedEffect(Unit) { shown.targetState = true }
                LaunchedEffect(closing, shown.currentState, shown.targetState) {
                    if (closing && !shown.currentState && !shown.targetState) finish()
                }
                BackHandler(enabled = !closing, onBack = ::cancel)
                // A feel for each tap, then the action, unless the sheet is already leaving (as RecognizeActivity's onMic).
                PanelSheet(
                    shown = shown,
                    state = ui,
                    note = note,
                    clipped = clipped,
                    canReplace = replaceable,
                    onCopy = { done -> if (!closing) { haptics.tick(); copy(done) } },
                    onReplace = { done -> if (!closing) { haptics.tick(); replace(done) } },
                    onShare = { done -> if (!closing) { haptics.tick(); share(done) } },
                    onListen = { done -> if (!closing) { haptics.tick(); listen(done) } },
                    onOpen = { modelsFor -> if (!closing) { haptics.tick(); openLanguage(modelsFor) } },
                    // A failed translation asked again, the text read from the intent as at first
                    onRetry = { if (!closing && ui == Ui.Failed) { haptics.tick(); retranslate() } },
                    onCancel = { if (!closing) cancel() },
                    languages = languages,
                    onSource = { if (!closing) picker = PICK_SOURCE },
                    onTarget = { if (!closing) picker = PICK_TARGET },
                    picker = picker,
                    onPickSource = { language -> if (!closing) pickSource(language) },
                    onPickTarget = { language -> if (!closing) pickTarget(language) },
                    onPickerDismiss = { picker = PICK_NONE },
                )
            }
        }
    }
}

/**
 * The sheet: a glass pane at the bottom of a dimmed window, over the app that asked (RecognizePanel's layout). A tap
 * outside cancels. The original is text, not a zone (nothing to tap); the languages, each opening its list, and the
 * actions are glass buttons.
 */
@Composable
internal fun PanelSheet(
    shown: MutableTransitionState<Boolean>,
    state: Ui,
    note: String?,
    clipped: Boolean,
    canReplace: Boolean,
    onCopy: (Ui.Done) -> Unit,
    onReplace: (Ui.Done) -> Unit,
    onShare: (Ui.Done) -> Unit,
    onListen: (Ui.Done) -> Unit,
    onOpen: (String?) -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    // The pills and their lists, named as HomeContent's
    // https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/main/java/com/yaz/language/feature/home/HomeScreen.kt#L269-L285
    languages: PanelLanguages? = null,
    onSource: () -> Unit = {},
    onTarget: () -> Unit = {},
    picker: Int = PICK_NONE,
    onPickSource: (Language?) -> Unit = {},
    onPickTarget: (Language) -> Unit = {},
    onPickerDismiss: () -> Unit = {},
) {
    // RecognizePanel's layout, ModalBottomSheet's: the scrim beside the sheet is one named action for TalkBack
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ModalBottomSheet.kt#L141-L160
    Box(
        Modifier
            .fillMaxSize()
            .semantics { isTraversalGroup = true },
        contentAlignment = Alignment.BottomCenter
    ) {
        Scrim(
            contentDescription = stringResource(R.string.process_close),
            onClick = onCancel,
            color = androidx.compose.ui.graphics.Color.Transparent
        )
        // The sheet moves on the theme's motion scheme: the slide and its height are spatial, the fade an effect
        val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val height = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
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
                ZoneSurface(shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
                    // The height changes smoothly from "Translating" to the translation; a sheet taller than the
                    // window scrolls
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.animateContentSize(height).verticalScroll(rememberScrollState()).padding(16.dp)
                    ) {
                        SheetContent(state, note, clipped, canReplace, onCopy, onReplace, onShare, onListen, onOpen, onRetry, languages, onSource, onTarget)
                    }
                }
            }
        }
    }
    if (languages != null) LanguagePicker(languages, picker, onPickSource, onPickTarget, onPickerDismiss)
}

@Composable
private fun SheetContent(
    state: Ui,
    note: String?,
    clipped: Boolean,
    canReplace: Boolean,
    onCopy: (Ui.Done) -> Unit,
    onReplace: (Ui.Done) -> Unit,
    onShare: (Ui.Done) -> Unit,
    onListen: (Ui.Done) -> Unit,
    onOpen: (String?) -> Unit,
    onRetry: () -> Unit,
    languages: PanelLanguages?,
    onSource: () -> Unit,
    onTarget: () -> Unit,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    if (languages != null) LanguageSelectionRow(languages, onSource, onTarget)
    // Asked again: what stood there keeps its place, its words unseen and its buttons off, until the answer
    val busy = state is Ui.Working
    when (val shown = if (state is Ui.Working) state.held else state) {
        null, is Ui.Working -> Message(stringResource(R.string.process_working), quiet)
        Ui.NotRecognised -> {
            Held(busy) { Message(stringResource(R.string.process_not_recognised), MaterialTheme.colorScheme.onSurface) }
            Actions(listOf(Action(stringResource(R.string.process_open)) { onOpen(null) }), enabled = !busy)
        }
        Ui.NoLanguages -> {
            Message(stringResource(R.string.process_no_languages), MaterialTheme.colorScheme.onSurface)
            // No language named: Models opens plainly
            Actions(listOf(Action(stringResource(R.string.process_get_languages)) { onOpen("") }))
        }
        Ui.Failed -> {
            Held(busy) { Message(stringResource(R.string.process_failed), MaterialTheme.colorScheme.error) }
            Actions(
                listOf(
                    Action(stringResource(R.string.process_try_again), onRetry),
                    Action(stringResource(R.string.process_open)) { onOpen(null) }
                ),
                enabled = !busy
            )
        }
        is Ui.Missing -> {
            Held(busy) { Message(stringResource(R.string.process_get_language, shown.name), MaterialTheme.colorScheme.onSurface) }
            Actions(listOf(Action(stringResource(R.string.process_get_languages)) { onOpen(shown.code) }), enabled = !busy)
        }
        is Ui.Done -> {
            // The original, short: a minimum of words, never a fixed box. What a tap answers ("Copied", no voice)
            // takes its place for a moment, so nothing under it moves
            Box(contentAlignment = Alignment.Center) {
                Text(
                    shown.source,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    color = if (note == null) quiet else androidx.compose.ui.graphics.Color.Transparent,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (note == null) Modifier else Modifier.clearAndSetSemantics {}
                )
                if (note != null) {
                    Text(
                        note,
                        // The original's own style: another's line is a dp higher
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
            val line = MaterialTheme.typography.bodyLarge.lineHeight
            val eightLines = with(LocalDensity.current) { line.toDp() * 8 }
            Held(busy) {
                // Another translation is read from its start
                val scroll = key(shown.translated) { rememberScrollState() }
                Box(Modifier.fillMaxWidth().heightIn(max = eightLines).verticalScroll(scroll)) {
                    Text(
                        shown.translated,
                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            if (clipped) {
                Text(
                    stringResource(R.string.process_clipped),
                    style = MaterialTheme.typography.bodyMedium,
                    color = quiet,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            val actions = buildList {
                add(Action(stringResource(R.string.process_copy)) { onCopy(shown) })
                // A cut text replaced would lose what was past the cap
                if (canReplace && !clipped) add(Action(stringResource(R.string.process_replace)) { onReplace(shown) })
                add(Action(stringResource(R.string.process_share)) { onShare(shown) })
                add(Action(stringResource(R.string.process_listen)) { onListen(shown) })
                add(Action(stringResource(R.string.process_open)) { onOpen(null) })
            }
            Actions(actions, enabled = !busy)
        }
    }
}

/**
 * The two languages, each on the kit's button, which opens its list (offline-translator's LanguageSelectionRow without
 * its swap, a selected text goes one way, nor its settings button). The row is BalancedButtons', fitted to the widest
 * word instead of the widest label: one row, both as high as the taller, a name wrapping between its words; a row each
 * only where a word is wider than half the panel, so none is ever broken.
 * https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/main/java/com/yaz/language/feature/home/BalancedButtons.kt#BalancedButtons
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageSelectionRow(languages: PanelLanguages, onSource: () -> Unit, onTarget: () -> Unit) {
    val style = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // The label, what its list asks, its action
    val buttons = listOf(
        Triple(sourceName(languages.source, languages.detected), stringResource(R.string.pick_source), onSource),
        Triple(languages.to.localizedName(), stringResource(R.string.pick_target), onTarget)
    )
    val widest = remember(buttons.map { it.first }, style, density) {
        with(density) { buttons.flatMap { lineBreakParts(it.first) }.maxOf { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width.toDp() } }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val available = maxWidth
        val gap = ButtonGap
        val tile = widest + 48.dp
        val fit = ((available + gap) / (tile + gap)).toInt().coerceAtLeast(1)
        val rows = (buttons.size + fit - 1) / fit
        val perRow = (buttons.size + rows - 1) / rows
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            maxItemsInEachRow = perRow
        ) {
            buttons.forEach { (label, title, onClick) ->
                // Read aloud: "Translate from, French"
                val description = stringResource(R.string.process_language_button, title, label)
                BoldButton(onClick = onClick, modifier = Modifier.weight(1f).fillMaxRowHeight()) {
                    WholeText(label, style, Modifier.semantics { contentDescription = description }, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/**
 * The language lists over the panel, as Home opens its own: Detect then the sources on the phone, or the targets the
 * source reaches
 * https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/main/java/com/yaz/language/feature/home/HomeScreen.kt#L389-L416
 */
@Composable
private fun LanguagePicker(
    languages: PanelLanguages,
    picker: Int,
    onPickSource: (Language?) -> Unit,
    onPickTarget: (Language) -> Unit,
    onPickerDismiss: () -> Unit
) {
    if (picker == PICK_SOURCE) {
        val detect = stringResource(R.string.detect)
        ChoiceDialog(
            title = stringResource(R.string.pick_source),
            options = listOf("" to detect) + languages.fromLanguages.map { it.code to it.localizedName() },
            selected = languages.source?.code ?: "",
            onPick = { code -> onPickSource(languages.fromLanguages.firstOrNull { it.code == code }) },
            onDismiss = onPickerDismiss
        )
    }
    if (picker == PICK_TARGET) {
        ChoiceDialog(
            title = stringResource(R.string.pick_target),
            options = languages.toLanguages.map { it.code to it.localizedName() },
            selected = languages.to.code,
            onPick = { code -> languages.toLanguages.firstOrNull { it.code == code }?.let(onPickTarget) },
            onDismiss = onPickerDismiss
        )
    }
}

/**
 * [content] in its place, unseen and unread while [busy], "Translating" over it, as this panel's own answer line did
 * for the languages
 * https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/main/java/com/yaz/language/processtext/ProcessTextActivity.kt#L514-L532
 */
@Composable
private fun Held(busy: Boolean, content: @Composable () -> Unit) {
    Box(contentAlignment = Alignment.Center) {
        Box(if (busy) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier) { content() }
        if (busy) Message(stringResource(R.string.process_working), MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Message(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

private class Action(val label: String, val onClick: () -> Unit)

/**
 * Glass buttons two to a row, filling the width; an odd last one takes the whole row. The first is the main action.
 * Words wrap, nothing has a fixed size.
 */
@Composable
private fun Actions(actions: List<Action>, enabled: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(ButtonGap), modifier = Modifier.fillMaxWidth()) {
        var first = true
        actions.chunked(2).forEach { row ->
            Row(horizontalArrangement = thumbArrangement(Arrangement.spacedBy(ButtonGap)), modifier = Modifier.fillMaxWidth()) {
                row.forEach { action ->
                    BoldButton(onClick = action.onClick, enabled = enabled, filled = first, modifier = Modifier.weight(1f)) {
                        Text(action.label, textAlign = TextAlign.Center)
                    }
                    first = false
                }
            }
        }
    }
}
