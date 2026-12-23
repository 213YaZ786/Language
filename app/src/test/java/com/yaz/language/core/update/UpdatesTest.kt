package com.yaz.language.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class UpdatesTest {

    @Test
    fun `a later version is newer, number by number, suffixes aside`() {
        assertTrue(Updates.isNewer("2.10.0", "2.9.22"))
        assertTrue(Updates.isNewer("0.3.10", "0.3.9"))
        assertTrue(Updates.isNewer("1.0", "0.9.9"))
        assertFalse(Updates.isNewer("2.9.22", "2.10.0"))
        assertFalse(Updates.isNewer("0.3.4", "0.3.4"))
        assertFalse(Updates.isNewer("0.3.4", "0.3.4-debug"))
        assertTrue(Updates.isNewer("0.3.5", "0.3.4-debug"))
        // The calendar scheme YYYY.M.N (Suite.md U17): above the old one, then release after release in a month.
        assertTrue(Updates.isNewer("2026.12.0", "2.15.40"))
        assertTrue(Updates.isNewer("2026.12.1", "2026.12.0"))
        assertFalse(Updates.isNewer("2026.12.0", "2026.12.0"))
    }

    @Test
    fun `only files of this app's own releases are fetched`() {
        assertTrue(Updates.fromRepo("https://github.com/213YaZ786/Language/releases/download/v1.0.0/Language-1.0.0.apk"))
        assertFalse(Updates.fromRepo("http://github.com/213YaZ786/Language/releases/download/v1.0.0/a.apk"))
        assertFalse(Updates.fromRepo("https://github.com/someone/Language/releases/download/v1.0.0/a.apk"))
        assertFalse(Updates.fromRepo("https://github.com.evil.example/213YaZ786/Language/releases/download/a.apk"))
    }

    // The cases of Store's sums check on the kit's own reading: a release's sums file read as Store's fromApk reads it, its
    // lines as Store's apkNames reads them, the file hashed as Store's ReleaseNet.sha256 hashes it.
    @get:Rule val folder = TemporaryFolder()

    private val name = "Language-1.0.0.apk"
    private val base = "https://github.com/213YaZ786/Language/releases/download/v1.0.0/"

    // https://github.com/213YaZ786/Store/blob/main/app/src/main/java/com/yaz/store/data/net/ReleaseNet.kt#sha256
    private fun apk(): File = folder.newFile(name).apply { writeBytes(ByteArray(70_000) { (it % 251).toByte() }) }

    // https://github.com/213YaZ786/Store/blob/main/app/src/main/java/com/yaz/store/data/net/ReleaseNet.kt#sha256
    private fun hex(file: File, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm)
        return digest.digest(file.readBytes()).joinToString("") { "%02x".format(it) }
    }

    // https://github.com/213YaZ786/Store/blob/main/app/src/main/java/com/yaz/store/data/catalog/Catalog.kt#fromApk
    @Test
    fun `both sums files present, the SHA-512 one is read and checked`() {
        val assets = mapOf("SHA512SUMS.txt" to base + "SHA512SUMS.txt", "SHA256SUMS.txt" to base + "SHA256SUMS.txt")
        val (digest, sums) = Updates.strongestSums { assets[it] }!!
        assertEquals(SumsDigest.SHA512, digest)
        assertEquals(base + "SHA512SUMS.txt", sums)
        val file = apk()
        val text = "${hex(file, "SHA-512")}  ./$name\n"
        assertTrue(Updates.verified(file, text, name, digest, null))
        assertTrue(Updates.verified(file, text, name, digest, SumsDigest.SHA512))
    }

    // https://github.com/213YaZ786/Store/blob/main/app/src/main/java/com/yaz/store/data/catalog/Catalog.kt#fromApk
    @Test
    fun `a release with SHA256SUMS alone still updates`() {
        val assets = mapOf("SHA256SUMS.txt" to base + "SHA256SUMS.txt")
        val (digest, _) = Updates.strongestSums { assets[it] }!!
        assertEquals(SumsDigest.SHA256, digest)
        val file = apk()
        val text = "${hex(file, "SHA-256")}  ./$name\n"
        assertTrue(Updates.verified(file, text, name, digest, null))
        assertTrue(Updates.verified(file, text, name, digest, SumsDigest.SHA256))
        assertNull(Updates.strongestSums { null })
    }

    // https://github.com/213YaZ786/Store/blob/main/app/src/main/java/com/yaz/store/data/catalog/Catalog.kt#apkNames
    @Test
    fun `a wrong SHA-512 is refused, whatever SHA-256 line stands beside it`() {
        val file = apk()
        val wrong = "0".repeat(128)
        val right256 = hex(file, "SHA-256")
        // SHA512SUMS.txt is the one read: its wrong line refuses, the right SHA-256 file is never a way around it.
        assertFalse(Updates.verified(file, "$wrong  ./$name\n", name, SumsDigest.SHA512, null))
        // A right SHA-256 line inside SHA512SUMS.txt is not of SHA-512's length: it never counts.
        assertFalse(Updates.verified(file, "$wrong  ./$name\n$right256  ./$name\n", name, SumsDigest.SHA512, null))
        assertFalse(Updates.verified(file, "$right256  ./$name\n", name, SumsDigest.SHA512, null))
    }

    // https://github.com/213YaZ786/Store/blob/main/app/src/main/java/com/yaz/store/data/catalog/Catalog.kt#fromApk
    @Test
    fun `a release that lost its SHA-512 file is refused`() {
        val file = apk()
        val text = "${hex(file, "SHA-256")}  ./$name\n"
        assertFalse(Updates.verified(file, text, name, SumsDigest.SHA256, SumsDigest.SHA512))
    }

    // https://github.com/213YaZ786/Store/blob/main/app/src/main/java/com/yaz/store/data/catalog/Catalog.kt#apkNames
    @Test
    fun `the line of another file never gives the digest`() {
        val sums = "${"a".repeat(64)}  ./other-$name\n${"b".repeat(64)}  *./$name\n"
        assertEquals("b".repeat(64), Updates.expectedSum(sums, name, SumsDigest.SHA256))
        assertNull(Updates.expectedSum("${"a".repeat(64)}  ./x-$name\n", name, SumsDigest.SHA256))
    }
}
