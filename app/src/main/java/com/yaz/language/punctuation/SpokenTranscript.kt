// SPDX-FileCopyrightText: 2026 overpolish
// SPDX-License-Identifier: GPL-3.0-or-later

package com.yaz.language.punctuation

/**
 * The text a dictation comes to while "Spoken punctuation" is on, its phrases and commands kept as said: the words
 * spaced, the commands carried out, then the marks said inside the phrases written over the whole
 * (SpokenPunctuation). The recognition service and the RECOGNIZE_SPEECH panel both hold one per listening.
 * https://raw.githubusercontent.com/overpolish/screenwide/HEAD/src-tauri/crates/dictation/src/commands/render.rs#render
 * One change: "scratch that" takes the phrase before it, not the sentence.
 * not ported: push_recased, corrects_after_pause, scratch_last_sentence (point 32)
 * not ported: push_break (platform: Kotlin names it pushBreak)
 * [before] is the text already there, which no command takes away; [language] the one asked for, then the one heard:
 * while it is not known the words stay as they are.
 */
internal class SpokenTranscript(private val before: String = "", var language: String? = null) {

    /** A phrase of words as heard, or a command. */
    private sealed interface Step {
        class Word(val text: String) : Step
        class Said(val command: Command) : Step
    }

    private val steps = mutableListOf<Step>()

    /** Takes a finished phrase in; gives what it writes by itself, empty when it only takes words away. */
    fun commit(text: String): String {
        when (val command = SpokenCommands.command(text, language)) {
            null -> {
                steps += Step.Word(text)
                return SpokenPunctuation.format(text, language)
            }
            Command.ScratchThat -> {
                if (steps.isNotEmpty()) steps.removeAt(steps.lastIndex)
                return ""
            }
            is Command.Break -> {
                steps += Step.Said(command)
                return command.lines
            }
            is Command.Mark -> {
                steps += Step.Said(command)
                return command.mark.toString()
            }
        }
    }

    /** Everything said so far, then the words still growing. */
    fun text(partial: String = ""): String {
        val said = if (partial.isEmpty()) steps else steps + Step.Word(partial)
        return SpokenPunctuation.format(render(said), language)
    }

    /** The text of [steps]. */
    private fun render(steps: List<Step>): String {
        val text = StringBuilder(before)
        for (step in steps) when (step) {
            is Step.Word -> {
                val lineStart = text.isEmpty() || text.endsWith('\n')
                if (!lineStart) text.append(' ')
                text.append(step.text)
            }
            is Step.Said -> when (val command = step.command) {
                is Command.Break -> pushBreak(text, command.lines)
                is Command.Mark -> {
                    text.setLength(text.trimEnd { it == ' ' || it in MARKS }.length)
                    if (text.isNotEmpty() && !text.endsWith('\n')) text.append(command.mark)
                }
                Command.ScratchThat -> Unit
            }
        }
        return text.toString()
    }

    /** Ends the line with [lines], unless nothing is written yet. */
    private fun pushBreak(text: StringBuilder, lines: String) {
        text.setLength(text.trimEnd(' ').length)
        if (text.isNotEmpty()) text.append(lines)
    }

    companion object {
        /** What a mark said by name takes the place of at the end of the text. */
        const val MARKS = ".,?!:;。，、？！：；"
    }
}
