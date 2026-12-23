package com.yaz.language.feature.home

import com.yaz.language.translate.Language
import com.yaz.language.translate.Script
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/**
 * A source never its own target, after offline-translator's MainSelectionTest (normalized and its alternate target)
 * https://raw.githubusercontent.com/DavidVentura/offline-translator/e7716c6859e3d90b8883c667c1a3cfeef407df08/app/src/main/java/dev/davidv/translator/MainSelection.kt
 */
class TranslateSelectionTest {

    private fun language(code: String, name: String) = Language(code, name, name, Script.LATIN)

    private val english = language("en", "English")
    private val french = language("fr", "French")
    private val german = language("de", "German")
    private val chinese = language("zh_hant", "Chinese")
    private val all = listOf(english, french, german, chinese)

    @Test
    fun aPickThatIsTheTargetTakesAnotherTarget() {
        // French picked with French as the target and nothing detected: the phone's language, else English
        assertEquals(english, normalized(french, french, all, listOf("fr", "en")))
        assertEquals(german, normalized(french, french, listOf(german), listOf("fr", "en")))
        assertEquals(french, normalized(english, french, all, listOf("fr", "en")))
        assertEquals(french, normalized(null, french, all, listOf("fr", "en")))
    }

    @Test
    fun aTraditionalChinesePhoneGetsTraditionalChinese() {
        val byCode = all.associateBy { it.code }
        assertEquals(chinese, defaultTarget(Locale.forLanguageTag("zh-TW"), byCode::get))
        assertEquals(french, defaultTarget(Locale.FRANCE, byCode::get))
        assertEquals(english, defaultTarget(Locale.forLanguageTag("kab"), byCode::get))
    }
}
