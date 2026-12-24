package com.yaz.language.punctuation

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The marks said inside a phrase, in the six languages, and the names that stay words. Hex has no test file for them:
 * each case is one of the rules its own comments state
 * https://raw.githubusercontent.com/anomalyco/hex/HEAD/android/app/src/main/java/ly/anoma/hex/speech/SpokenPunctuation.kt#SpokenPunctuation
 */
class SpokenPunctuationTest {

    private fun written(language: String?, vararg cases: Pair<String, String>) = cases.forEach { (said, text) ->
        assertEquals("$language: $said", text, SpokenPunctuation.format(said, language))
    }

    @Test
    fun english() = written(
        "en",
        "Hello comma Paul question mark" to "Hello, Paul?",
        "It is over period" to "It is over.",
        // A mark the model wrote beside the name is replaced, never doubled
        "Hello, comma, Paul." to "Hello, Paul.",
        "Read it (now)." to "Read it (now).",
        "The trial period ends" to "The trial period ends",
        "Put a comma there" to "Put a comma there",
        "a comma-separated list" to "a comma-separated list",
        "John apostrophe S car" to "John's car",
    )

    @Test
    fun french() = written(
        "fr",
        "Bonjour virgule Paul" to "Bonjour, Paul",
        "Tu viens point d'interrogation" to "Tu viens?",
        "Tu viens point d’interrogation" to "Tu viens?",
        "C'est fini point à la ligne on reprend" to "C'est fini.\nOn reprend",
        "le point de vue" to "le point de vue",
        "Je partage le point de vue de Paul" to "Je partage le point de vue de Paul",
    )

    @Test
    fun spanish() = written(
        "es",
        "Hola coma Paul" to "Hola, Paul",
        "Vienes signo de interrogación" to "Vienes?",
        "el punto de vista" to "el punto de vista",
    )

    @Test
    fun german() = written(
        "de",
        "Hallo Komma Paul" to "Hallo, Paul",
        "Kommst du Fragezeichen" to "Kommst du?",
        "ein wichtiger Punkt" to "ein wichtiger Punkt",
    )

    @Test
    fun italian() = written(
        "it",
        "Ciao virgola Paul" to "Ciao, Paul",
        "Vieni punto interrogativo" to "Vieni?",
        "il punto di vista" to "il punto di vista",
    )

    @Test
    fun portuguese() = written(
        "pt",
        "Bom dia vírgula Paul" to "Bom dia, Paul",
        "Você vem ponto de interrogação" to "Você vem?",
        "o ponto de vista" to "o ponto de vista",
    )

    @Test
    fun aLanguageNotKnownOrWithoutMarksLeavesTheTextAsItIs() {
        for (language in listOf(null, "", "nl", "ar")) {
            written(language, "Hello comma Paul question mark" to "Hello comma Paul question mark")
        }
        // One language's names are words in another
        written("fr", "Hello comma Paul question mark" to "Hello comma Paul question mark")
    }
}
