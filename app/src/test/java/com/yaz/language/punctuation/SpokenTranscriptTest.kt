package com.yaz.language.punctuation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The commands' own cases, a phrase of the engine between each bar, then what is ours
 * https://raw.githubusercontent.com/overpolish/screenwide/HEAD/src-tauri/crates/dictation/src/commands/tests.rs#a_command_said_on_its_own_is_carried_out
 * https://raw.githubusercontent.com/overpolish/screenwide/HEAD/src-tauri/crates/dictation/src/commands/tests.rs#each_language_takes_its_own_commands
 */
class SpokenTranscriptTest {

    private fun text(said: String, language: String? = "en", before: String = ""): String {
        val transcript = SpokenTranscript(before, language)
        said.split(" | ").forEach { transcript.commit(it) }
        return transcript.text()
    }

    @Test
    fun aCommandSaidOnItsOwnIsCarriedOut() {
        assertEquals("Let's meet Friday.", text("Let's meet Thursday. | Scratch that. | Let's meet Friday."))
        assertEquals("Thanks for the update.\n\nI'll review it.", text("Thanks for the update. | New paragraph. | I'll review it."))
        assertEquals("Hi Sarah, How are you?", text("Hi Sarah | comma. | How are you?"))
        assertEquals("Dear Sam\nThanks for coming.", text("Dear Sam | next line. | Thanks for coming | dot."))
    }

    @Test
    fun aCommandInsideASentenceIsJustWords() {
        assertEquals("I had to scratch that itch.", text("I had to scratch that itch."))
        assertEquals("Put a comma there. Thanks.", text("Put a comma there. | Thanks."))
        assertEquals("New line of clothes", text("New line of clothes"))
    }

    @Test
    fun eachLanguageTakesItsOwnCommands() {
        assertEquals("Bonjour Claire\nTu viens?", text("Bonjour Claire | À la ligne. | Tu viens | point d'interrogation", "fr"))
        assertEquals("Bonjour new line merci", text("Bonjour | new line | merci", "fr"))
        assertEquals("Bonjour à la ligne merci", text("Bonjour | à la ligne | merci", null))
        assertEquals("Hallo\nPaul!", text("Hallo | neue Zeile | Paul | Ausrufezeichen", "de"))
        assertEquals("Hola\nPaul;", text("Hola | nueva línea | Paul | punto y coma", "es"))
        assertEquals("Ciao\nPaul:", text("Ciao | a capo | Paul | due punti", "it"))
        assertEquals("Olá\nPaul.", text("Olá | nova linha | Paul | ponto final", "pt"))
    }

    @Test
    fun scratchThatIsSaidInEachLanguage() {
        for ((language, said) in listOf("en" to "Scratch that.", "fr" to "Efface ça.", "de" to "Streich das.", "de" to "Lösch das.", "es" to "Borra eso.", "it" to "Cancella questo.", "pt" to "Apaga isso.")) {
            assertEquals("$language: $said", "One", text("One | two | $said", language))
        }
    }

    // "point d'interrogation" is never "point" with words after it
    @Test
    fun theLongestCommandIsTheOneTaken() {
        assertEquals(Command.Mark('?'), SpokenCommands.command("Point d'interrogation.", "fr"))
        assertEquals(Command.Mark('.'), SpokenCommands.command("Point.", "fr-FR"))
        assertNull(SpokenCommands.command("Point de vue", "fr"))
        assertNull(SpokenCommands.command("...", "fr"))
        assertNull(SpokenCommands.command("", "fr"))
    }

    // What the panel already held is not the new listening's to take away, and nothing is written before the first word
    @Test
    fun whatWasThereStaysAndNothingStartsWithACommand() {
        assertEquals("Kept", text("Scratch that. | Scratch that.", before = "Kept"))
        assertEquals("Kept new", text("new", before = "Kept"))
        assertEquals("", text("comma | new line"))
        assertEquals("", text("One | Scratch that. | Scratch that."))
    }

    @Test
    fun aPhraseGivesWhatItWritesByItselfAndTheGrowingWordsComeLast() {
        val transcript = SpokenTranscript(language = "fr")
        assertEquals("Bonjour, Paul", transcript.commit("Bonjour virgule Paul"))
        assertEquals("\n", transcript.commit("À la ligne"))
        assertEquals("?", transcript.commit("point d'interrogation"))
        assertEquals("", transcript.commit("Efface ça"))
        assertEquals("Bonjour, Paul\nTu viens", transcript.text("Tu viens"))
        assertEquals("Bonjour, Paul\n", transcript.text())
    }
}
