package com.yaz.language.ime

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.yaz.language.core.VoiceSpeech
import com.yaz.language.core.voice.Dictation
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.feature.home.Heard
import com.yaz.language.feature.home.Phase
import com.yaz.language.feature.home.noteFor
import com.yaz.language.punctuation.Command
import com.yaz.language.punctuation.SpokenCommands
import com.yaz.language.punctuation.SpokenPunctuation
import com.yaz.language.punctuation.SpokenTranscript
import com.yaz.language.recognize.Problem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the voice keyboard's panel shows: where the dictation stands, what stops it, and the field it writes in. */
data class ImeState(
    val heard: Heard = Heard(),
    /** What the dictation cannot go on without, and has a button for. */
    val problem: Problem? = null,
    /** The field hides what is typed: no dictation there. */
    val password: Boolean = false,
    /** The field's action (EditorInfo.IME_ACTION_*), for the action key's icon. */
    val action: Int = EditorInfo.IME_ACTION_NONE,
    val multiLine: Boolean = false,
)

/**
 * The dictation of the voice keyboard, held by the service and not by its view, so a turn of the screen or a view built
 * again never stops it (Transcribro issue 85, https://github.com/soupslurpr/Transcribro/issues/85). The pattern is our
 * Keyboard's DictationController (a fork of https://github.com/HeliBorg/HeliBoard, app/src/main/java/helium314/keyboard/
 * latin/dictation/DictationController.kt): the engine is chosen when listening starts and everything is released when
 * it ends; only finished phrases are written into the field, each committed once, as Transcribro writes what its
 * service hands over (VoiceInput.kt, onPartialResults): words still growing would be written twice once a key of the
 * panel had moved the text. The options (auto start, auto stop, auto send, back to the previous keyboard)
 * are Transcribro's (https://github.com/soupslurpr/Transcribro) and the text around the words is
 * Insertion's. The prompt is the last 200 characters before the cursor (Transcribro issue 44,
 * https://github.com/soupslurpr/Transcribro/issues/44). Dictation is used on the main thread, as its notes say.
 */
class ImeDictation(
    private val context: Context,
    private val speech: VoiceSpeech,
    private val store: SettingsStore,
    private val scope: CoroutineScope,
    /** The field's connection now, null when there is none. */
    private val connection: () -> InputConnection?,
    /** Gives the keyboard back to the one used before (InputMethodService.switchToPreviousInputMethod). */
    private val switchBack: () -> Unit,
    private val dictation: Dictation = Dictation(context.applicationContext),
) : Dictation.Listener {

    private val _state = MutableStateFlow(ImeState())
    val state: StateFlow<ImeState> = _state.asStateFlow()

    private var info: EditorInfo? = null
    private var starting: Job? = null

    /** Words may still arrive (a tap on stop lets the last phrase be written out first). */
    private var accepting = false
    private var wrote = false

    /** What this dictation wrote, phrase by phrase, for "scratch that". */
    private val written = mutableListOf<String>()

    /** The language spoken (a code such as "fr"): the one asked for, else the one heard; empty while not known. */
    private var spoken = ""

    /** The keyboard was put away over a field that stays: the words still held are written, nothing is sent. */
    private var hidden = false

    private val phase: Phase get() = _state.value.heard.phase

    /** A field takes the keyboard: listening starts if asked to, but only for a new field and never in a password. */
    fun fieldStarted(editor: EditorInfo, restarting: Boolean) {
        info = editor
        hidden = false
        val password = Insertion.isPassword(editor.inputType)
        _state.update {
            it.copy(
                password = password,
                action = FieldKeys.action(editor),
                multiLine = FieldKeys.multiLine(editor),
                problem = if (it.problem == Problem.MICROPHONE && granted()) null else it.problem,
            )
        }
        if (password) {
            stop(flush = false)
            return
        }
        if (!restarting && store.current.imeAutoStart && phase == Phase.IDLE) start()
    }

    /** The field or the keyboard is gone: nothing is kept, the words held are dropped. */
    fun fieldFinished() {
        stop(flush = false)
        info = null
    }

    /**
     * The keyboard's view is put away. The field stays ([finishingInput] false: Back, or the keyboard hidden): the
     * phrase still held is written into it. The field goes too: nothing is kept.
     * https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/master/core/java/android/inputmethodservice/InputMethodService.java#finishViews
     */
    fun finishViews(finishingInput: Boolean) {
        if (finishingInput) return fieldFinished()
        hidden = true
        stop(flush = true)
    }

    /** The service ends: nothing of the engines stays. */
    fun release() {
        stop(flush = false)
    }

    /** The mic: ends listening (the words held are written out), or starts it. */
    fun mic() {
        when (phase) {
            Phase.LISTENING -> stop(flush = true)
            Phase.IDLE -> start()
            else -> Unit
        }
    }

    /** The keyboard button: stops without writing out what is held and gives the previous keyboard back. */
    fun leave() {
        stop(flush = false)
        switchBack()
    }

    private fun granted() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun start() {
        if (_state.value.password || phase != Phase.IDLE) return
        if (!granted()) {
            _state.update { it.copy(problem = Problem.MICROPHONE, heard = it.heard.copy(note = noteFor(Dictation.Why.NO_MICROPHONE_RIGHT))) }
            return
        }
        _state.update { it.copy(problem = null, heard = Heard(phase = Phase.STARTING)) }
        starting = scope.launch {
            // A dictation just cancelled (the field left) is still letting the microphone go: its end is waited for
            while (dictation.busy) delay(BUSY_POLL_MS)
            // Debug builds may hear a recorded file instead of the microphone (TestSound), release builds never
            val sound = com.yaz.language.recognize.TestSound.forKeyboard(context)
            val language = info?.hintLocales?.takeIf { !it.isEmpty }?.get(0) ?: speech.language()
            val engine = if (sound != null) Dictation.Engine.WHISPER else speech.engine(language)
            if (engine == null) {
                _state.update { it.copy(problem = Problem.ENGINE, heard = it.heard.copy(phase = Phase.IDLE, note = "No speech engine yet")) }
                return@launch
            }
            // Transcribro issue 44 (the words before the cursor as whisper's prompt) was tried on 2026-10-18 and left
            // out: after "Hello" whisper wrote the jfk sample without its capitals and stops, copying the prompt's style
            val prompt: String? = null
            val silence = if (store.current.imeAutoStop) Dictation.SILENCE_MS else NO_AUTO_STOP_MS
            accepting = true
            wrote = false
            written.clear()
            spoken = language.language
            _state.update { it.copy(heard = it.heard.copy(phase = Phase.LISTENING, whisper = engine == Dictation.Engine.WHISPER)) }
            if (!dictation.start(engine, language, speech.model.file, this@ImeDictation, source = sound?.invoke(), silenceMs = silence, prompt = prompt, shortContext = speech.model.pin.shortContext)) {
                accepting = false
                _state.update { it.copy(heard = it.heard.copy(phase = Phase.IDLE)) }
            }
        }
    }

    /**
     * Ends listening. With [flush] the words still held are written out first (the user tapped the mic); without,
     * they are dropped and nothing more is reported (the field or the keyboard was left).
     */
    fun stop(flush: Boolean) {
        val now = phase
        // A cancel cuts even the writing out; only a second flush has nothing to add
        if (now == Phase.IDLE || (flush && now == Phase.STOPPING)) return
        if (flush && now == Phase.LISTENING) {
            _state.update { it.copy(heard = it.heard.copy(phase = Phase.STOPPING)) }
            dictation.stop(true)
        } else {
            starting?.cancel()
            accepting = false
            dictation.stop(false)
            _state.update { it.copy(heard = it.heard.copy(phase = Phase.IDLE, partial = "", level = 0f)) }
        }
    }

    /** Words still growing are not written: only what [committed] hands over. */
    override fun partial(text: String) = Unit

    override fun committed(text: String) {
        if (!accepting) return
        val ic = connection() ?: return
        if (!store.current.spokenPunctuation) return write(ic, fit(ic, text))
        when (val command = SpokenCommands.command(text, spoken)) {
            null -> {
                val said = SpokenPunctuation.format(text, spoken)
                // The breaks a phrase ends on ("point à la ligne") stay: Insertion trims what it is given
                write(ic, fit(ic, said) + said.takeLastWhile { it == '\n' })
            }
            is Command.Break -> write(ic, command.lines)
            is Command.Mark -> mark(ic, command.mark)
            Command.ScratchThat -> scratchThat(ic)
        }
    }

    // The language heard, once whisper found it by itself
    override fun language(code: String) {
        spoken = code
    }

    private fun write(ic: InputConnection, words: String) {
        ic.commitText(words, 1)
        if (words.isNotEmpty()) written += words
        if (words.isNotBlank()) wrote = true
    }

    /**
     * A mark said alone, against the word before it: the spaces between go, and the stop the engine itself put at the
     * end of the last phrase, never one the user typed. Nothing at the start of a line, as the commands' own render
     * https://raw.githubusercontent.com/overpolish/screenwide/HEAD/src-tauri/crates/dictation/src/commands/render.rs#L116-L125
     */
    private fun mark(ic: InputConnection, mark: Char) {
        val last = written.lastOrNull().orEmpty()
        val text = ic.getTextBeforeCursor(last.length + MARK_REACH, 0)?.toString().orEmpty()
        val ours = last.isNotEmpty() && text.endsWith(last)
        val kept = if (ours) text.dropLast(last.length) + last.trimEnd { it == ' ' || it in SpokenTranscript.MARKS } else text
        val word = kept.trimEnd(' ')
        if (word.isEmpty() || word.endsWith('\n')) return
        val gone = text.length - word.length
        batch(ic) {
            ic.deleteSurroundingText(gone, 0)
            if (ours) {
                written.removeAt(written.lastIndex)
                last.dropLast(gone).takeIf { it.isNotEmpty() }?.let { written += it }
            }
            write(ic, mark.toString())
        }
    }

    /**
     * Takes the last phrase written away, only while the text before the cursor still ends with it: the user's own
     * words are never touched. One batch, as marmalade's keyboard writes its commands
     * https://raw.githubusercontent.com/maxwhipw/marmalade-stt-android/HEAD/app/src/main/java/app/marmalade/stt/ime/ImeTextWriter.kt#batch
     */
    private fun scratchThat(ic: InputConnection) {
        val last = written.lastOrNull() ?: return
        if (ic.getTextBeforeCursor(last.length, 0)?.toString() != last) return
        batch(ic) { ic.deleteSurroundingText(last.length, 0) }
        written.removeAt(written.lastIndex)
        wrote = written.any { it.isNotBlank() }
    }

    private inline fun batch(ic: InputConnection, edits: () -> Unit) {
        ic.beginBatchEdit()
        try {
            edits()
        } finally {
            ic.endBatchEdit()
        }
    }

    override fun stopped(why: Dictation.Why) {
        accepting = false
        val handed = wrote && (why == Dictation.Why.USER || why == Dictation.Why.SILENCE)
        _state.update {
            it.copy(
                problem = when (why) {
                    Dictation.Why.NO_MICROPHONE_RIGHT -> Problem.MICROPHONE
                    // The recognizer lacks the language: another engine is the way out, not another try
                    Dictation.Why.UNAVAILABLE -> Problem.ENGINE
                    else -> it.problem
                },
                heard = it.heard.copy(
                    phase = Phase.IDLE, partial = "", level = 0f,
                    note = noteFor(why) ?: if (!wrote && why != Dictation.Why.USER) "Nothing heard" else null,
                ),
            )
        }
        if (why != Dictation.Why.USER && why != Dictation.Why.SILENCE) return
        // The words are in: sent if the field's action is Send and asked for, then the previous keyboard comes back.
        if (handed && !hidden && store.current.imeAutoSend && _state.value.action == EditorInfo.IME_ACTION_SEND) {
            connection()?.performEditorAction(EditorInfo.IME_ACTION_SEND)
        }
        if (store.current.imeSwitchBack) switchBack()
    }

    // Android's onRmsChanged passed on by the kit
    // https://developer.android.com/reference/android/speech/RecognitionListener#onRmsChanged(float)
    override fun level(rmsDb: Float) = _state.update {
        if (it.heard.phase == Phase.LISTENING) it.copy(heard = it.heard.copy(level = rmsDb)) else it
    }

    /** The words fitted to what is around their place now (a key of the panel may have moved it). */
    private fun fit(ic: InputConnection, text: String): String = Insertion.words(
        text,
        before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty(),
        selected = ic.getSelectedText(0)?.toString(),
        spaces = Insertion.languageHasSpaces((info?.hintLocales?.takeIf { !it.isEmpty }?.get(0) ?: speech.language()).language),
    )

    companion object {
        /** Silence never ends the dictation: ten minutes, and the user ends it with the mic. */
        private const val NO_AUTO_STOP_MS = 10 * 60 * 1000L
        private const val BUSY_POLL_MS = 50L
        /** How far before the last phrase a mark looks for the word it goes against, past the spaces between. */
        private const val MARK_REACH = 32
    }
}
