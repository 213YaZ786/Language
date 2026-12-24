// SPDX-FileCopyrightText: 2026 overpolish
// SPDX-License-Identifier: GPL-3.0-or-later

package com.yaz.language.punctuation

import java.util.Locale

/** A command, by what it does. */
internal sealed interface Command {
    /** The phrase before it goes. */
    data object ScratchThat : Command

    /** A new line, or a new paragraph. */
    data class Break(val lines: String) : Command

    /** The mark, set against the word before it. */
    data class Mark(val mark: Char) : Command
}

/**
 * Spoken commands: "scratch that", "new line" and "new paragraph", a punctuation mark said by name. A command is one
 * only when said on its own; inside a sentence its words are just words. Here the engine's own phrase is that: it is cut
 * at the speaker's pauses, so a phrase that is a command and nothing else had its silence before and after.
 * https://raw.githubusercontent.com/overpolish/screenwide/HEAD/src-tauri/crates/dictation/src/commands.rs#matched
 * https://raw.githubusercontent.com/overpolish/screenwide/HEAD/src-tauri/crates/dictation/src/commands/phrases.rs#ENGLISH
 * https://raw.githubusercontent.com/overpolish/screenwide/HEAD/src-tauri/crates/dictation/src/commands/phrases/western.rs#FRENCH
 * The languages are SpokenPunctuation's six. Ending a list, adding and removing a word, corrections, numbers, hashtags
 * and quotes stay out.
 * not ported: text, shape, steps, gap, paused, silent_after, is_letter, named, common_prefix, listed (point 32)
 */
internal object SpokenCommands {

    /** The command [text] is, said in [language] (a code such as "fr"), or null: words, or a language without commands. */
    fun command(text: String, language: String?): Command? {
        val plain = text.split(whitespace).filter(String::isNotEmpty).map(::plain)
        val (command, length) = matched(plain, phrases(language)) ?: return null
        // Alone: nothing said after it
        return command.takeIf { length == plain.size }
    }

    private val whitespace = Regex("\\s+")

    /**
     * The command [words] start with in [phrases], and how many words it takes: the longest that matches, so "point
     * d'interrogation" is not taken for "point". A doubled letter counts once, as a model may write it once across a
     * pause.
     */
    private fun matched(words: List<String>, phrases: List<Pair<String, Command>>): Pair<Command, Int>? {
        val said = phrases.map { (said, command) -> single(plain(said)) to command }
        val longest = said.maxOfOrNull { (letters, _) -> letters.length } ?: return null
        val letters = StringBuilder()
        var found: Pair<Command, Int>? = null
        for ((taken, word) in words.withIndex()) {
            letters.append(word)
            val heard = single(letters.toString())
            if (heard.length > longest) break
            said.find { (letters, _) -> letters == heard }?.let { (_, command) -> found = command to taken + 1 }
        }
        return found
    }

    /** [letters] with each run of one letter taken once. */
    private fun single(letters: String): String {
        val kept = StringBuilder(letters.length)
        for (letter in letters) {
            if (!kept.endsWith(letter)) kept.append(letter)
        }
        return kept.toString()
    }

    /** A word as compared with a command's: lower case, without punctuation. */
    private fun plain(word: String): String = word.filter(Char::isLetterOrDigit).lowercase(Locale.ROOT)

    private val NEW_LINE = Command.Break("\n")
    private val NEW_PARAGRAPH = Command.Break("\n\n")

    /** The commands said in [language], a code such as "fr"; none for a language without commands, or not known. */
    private fun phrases(language: String?): List<Pair<String, Command>> =
        when (language?.let { Locale.forLanguageTag(it.replace('_', '-')).language }) {
            "en" -> ENGLISH
            "fr" -> FRENCH
            "de" -> GERMAN
            "es" -> SPANISH
            "it" -> ITALIAN
            "pt" -> PORTUGUESE
            else -> emptyList()
        }

    private val ENGLISH = listOf(
        "scratch that" to Command.ScratchThat,
        "new line" to NEW_LINE,
        "next line" to NEW_LINE,
        "new paragraph" to NEW_PARAGRAPH,
        "comma" to Command.Mark(','),
        "full stop" to Command.Mark('.'),
        "period" to Command.Mark('.'),
        "dot" to Command.Mark('.'),
        "question mark" to Command.Mark('?'),
        "exclamation mark" to Command.Mark('!'),
        "exclamation point" to Command.Mark('!'),
        "colon" to Command.Mark(':'),
        "semicolon" to Command.Mark(';'),
    )

    private val FRENCH = listOf(
        "efface ça" to Command.ScratchThat,
        "à la ligne" to NEW_LINE,
        "nouvelle ligne" to NEW_LINE,
        "nouveau paragraphe" to NEW_PARAGRAPH,
        "virgule" to Command.Mark(','),
        "point" to Command.Mark('.'),
        "point final" to Command.Mark('.'),
        "point d'interrogation" to Command.Mark('?'),
        "point d'exclamation" to Command.Mark('!'),
    )

    private val GERMAN = listOf(
        "streich das" to Command.ScratchThat,
        "lösch das" to Command.ScratchThat,
        "neue Zeile" to NEW_LINE,
        "neuer Absatz" to NEW_PARAGRAPH,
        "Komma" to Command.Mark(','),
        "Punkt" to Command.Mark('.'),
        "Fragezeichen" to Command.Mark('?'),
        "Ausrufezeichen" to Command.Mark('!'),
        "Doppelpunkt" to Command.Mark(':'),
        "Semikolon" to Command.Mark(';'),
    )

    private val SPANISH = listOf(
        "borra eso" to Command.ScratchThat,
        "nueva línea" to NEW_LINE,
        "nuevo párrafo" to NEW_PARAGRAPH,
        "coma" to Command.Mark(','),
        "punto" to Command.Mark('.'),
        "punto final" to Command.Mark('.'),
        "signo de interrogación" to Command.Mark('?'),
        "signo de exclamación" to Command.Mark('!'),
        "dos puntos" to Command.Mark(':'),
        "punto y coma" to Command.Mark(';'),
    )

    private val ITALIAN = listOf(
        "cancella questo" to Command.ScratchThat,
        "a capo" to NEW_LINE,
        "nuova riga" to NEW_LINE,
        "nuovo paragrafo" to NEW_PARAGRAPH,
        "virgola" to Command.Mark(','),
        "punto" to Command.Mark('.'),
        "punto interrogativo" to Command.Mark('?'),
        "punto esclamativo" to Command.Mark('!'),
        "due punti" to Command.Mark(':'),
        "punto e virgola" to Command.Mark(';'),
    )

    private val PORTUGUESE = listOf(
        "apaga isso" to Command.ScratchThat,
        "nova linha" to NEW_LINE,
        "novo parágrafo" to NEW_PARAGRAPH,
        "vírgula" to Command.Mark(','),
        "ponto" to Command.Mark('.'),
        "ponto final" to Command.Mark('.'),
        "ponto de interrogação" to Command.Mark('?'),
        "ponto de exclamação" to Command.Mark('!'),
        "dois pontos" to Command.Mark(':'),
        "ponto e vírgula" to Command.Mark(';'),
    )
}
