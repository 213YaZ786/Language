package com.yaz.language

import com.yaz.language.translate.CatalogRepository
import com.yaz.language.translate.DeletePlan
import com.yaz.language.translate.DownloadPlan
import com.yaz.language.translate.DownloadTask
import com.yaz.language.translate.Feature
import com.yaz.language.translate.Script
import com.yaz.language.translate.TranslationWithAlternatives
import java.util.concurrent.CopyOnWriteArrayList
import uniffi.bindings.CatalogHandle
import uniffi.bindings.NoHandle
import uniffi.translator_core.LangAvailability
import uniffi.translator_core.Language
import uniffi.translator_core.LanguageAvailabilityRow
import uniffi.translator_core.TaskInstall
import uniffi.translator_core.WritingSystem

/**
 * The translation engine stood in for on the JVM: uniffi's own NoHandle constructor ("only used for tests"), and the
 * catalogue built by hand as offline-translator's MainSelectionRulesTest builds its own (both directions of each
 * installed language, X to Y through English)
 * https://raw.githubusercontent.com/DavidVentura/offline-translator/e7716c6859e3d90b8883c667c1a3cfeef407df08/app/src/test/java/dev/davidv/translator/MainSelectionRulesTest.kt
 */
internal class FakeEngine(private val installed: Set<String>) : CatalogHandle(NoHandle) {

    private val all = listOf("en" to "English", "fr" to "French", "de" to "German", "es" to "Spanish")

    /** Bytes the installed languages have lost, 0 when nothing is missing. */
    @Volatile
    var missingBytes = 0L

    /** A repair finds its file already back on the disk, so it ends without the network. */
    @Volatile
    var fileIsBack = false

    /** Every pair translated, "fr>en". */
    val asked = CopyOnWriteArrayList<String>()

    @Volatile
    var fails = false

    private val nothing = DeletePlan(emptyList(), emptyList())

    override fun baseDir() = ""
    override fun formatVersion() = 7
    override fun generatedAt() = 0L
    override fun refresh() = Unit
    override fun sizeBytes(languageCode: String, feature: Feature): ULong = 31_000_000uL

    override fun languageRows(): List<LanguageAvailabilityRow> = all.map { (code, name) ->
        LanguageAvailabilityRow(
            Language(code, name, name, Script.LATIN, WritingSystem.Single(Script.LATIN), code),
            LangAvailability(code == "en" || code in installed, code == "en" || code in installed, false, false, false)
        )
    }

    override fun canTranslate(fromCode: String, toCode: String): Boolean =
        listOf(fromCode, toCode).all { it == "en" || it in installed }

    override fun translateTextWithAlternatives(fromCode: String, toCode: String, text: String): TranslationWithAlternatives {
        asked += "$fromCode>$toCode"
        if (fails) throw uniffi.bindings.CatalogException.Other("stood in")
        return TranslationWithAlternatives(text, "$text, $fromCode to $toCode", emptyList())
    }

    override fun planRepair(): DownloadPlan = DownloadPlan(
        missingBytes.toULong(),
        if (missingBytes == 0L) emptyList()
        else listOf(DownloadTask("fr", "bin/fr.bin", "https://example.invalid/fr.bin", missingBytes.toULong(), TaskInstall.Raw)),
        nothing
    )

    override fun downloadTaskInstalled(task: DownloadTask) = fileIsBack

    // The end of an install: what was missing is there
    override fun applyDeletePlan(plan: DeletePlan) {
        missingBytes = 0L
    }
}

/** The catalogue over [engine], its constructor kept private by the app: only the bundled asset opens one there. */
internal fun fakeRepository(engine: FakeEngine): CatalogRepository =
    CatalogRepository::class.java.getDeclaredConstructor(CatalogHandle::class.java, Map::class.java)
        .apply { isAccessible = true }
        .newInstance(engine, emptyMap<String, Any>())
