package com.yaz.language.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One capsule for every list of people (the user, 2026-12-24): a person's face (ContactAvatar, FaceAvatar) drawn in a
 * Row inside a ZoneSurface of a feature file is a list line made by hand, and fails; the kit's ListCapsule draws it.
 * Read as MotionOnSchemeTest reads the sources: each call taken by its name in the code, comments and strings left out,
 * then what it lies in looked at. What is no list line is named in app/src/test/resources/person-lines-kept.txt.
 * https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/test/java/com/yaz/sms/ui/MotionOnSchemeTest.kt#offScheme
 * not ported: offScheme's specs, staggers and scales (in shared/checks/test/ui/MotionOnSchemeTest.kt.tpl#offScheme)
 */
class PersonOnCapsuleTest {

    private val main = File("src/main/java")
    private val pkg = "com.yaz.language".replace('.', '/') + "/"

    private val files = main.walkTopDown().filter { it.extension == "kt" }.sortedBy { it.path }.toList()

    private fun name(file: File) = file.relativeTo(main).invariantSeparatorsPath.removePrefix(pkg)

    /** A face kept in a zone of its own: the file it is in, a part of its call, why, and from whom. */
    private data class Kept(val file: String, val part: String, val reason: String, val source: String)

    private val face = Regex("\\b(ContactAvatar|FaceAvatar)\\s*\\(")
    private val holder = Regex("\\b(ZoneSurface|ListCapsule|Row)\\s*([({])")
    private val declaration = Regex("\\bfun\\s+(?:[\\w.<>]+\\.)?$")
    private val reader = MotionOnSchemeTest()

    /** One face off the rule: its line and its call with its arguments. */
    private data class Found(val line: Int, val call: String) {
        override fun toString() = "$line: ${call.take(100)}"
    }

    /** What a call holds: its arguments, and the lambda after them. */
    private data class Held(val name: String, val range: IntRange)

    /** Each face of [source] in a Row of a ZoneSurface, no ListCapsule between them. */
    private fun offScheme(source: String): List<Found> {
        val text = reader.code(source)
        fun line(at: Int) = text.substring(0, at).count { it == '\n' } + 1
        fun declared(at: Int) = declaration.containsMatchIn(text.substring(text.lastIndexOf('\n', at) + 1, at))
        val held = holder.findAll(text).filterNot { declared(it.range.first) }.map { m ->
            val bracket = m.groups[2]!!.range.first
            var end = bracket + reader.inside(text, bracket).length + 1
            if (text[bracket] == '(') {
                val next = (end + 1 until text.length).firstOrNull { !text[it].isWhitespace() }
                if (next != null && text[next] == '{') end = next + reader.inside(text, next).length + 1
            }
            Held(m.groupValues[1], m.range.first..end)
        }.toList()
        return face.findAll(text).filterNot { declared(it.range.first) }.mapNotNull { m ->
            val around = held.filter { m.range.first in it.range }.sortedBy { it.range.first }.map { it.name }
            val zone = around.lastIndexOf("ZoneSurface")
            val inside = around.drop(zone + 1)
            if (zone < 0 || "ListCapsule" in inside || "Row" !in inside) return@mapNotNull null
            Found(line(m.range.first), "${m.groupValues[1]}(${reader.inside(text, m.range.last).trim()})")
        }.toList()
    }

    // The app's own kept faces, "file | part of the call | reason | https source, or the user and a date" each line.
    // A line without all four fails the test rather than blind the check.
    // https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/test/java/com/yaz/sms/ui/MotionOnSchemeTest.kt#appKept
    private fun appKept(text: String): List<Kept> = text.lines().mapIndexedNotNull { index, line ->
        if (line.isBlank() || line.trimStart().startsWith("#")) return@mapIndexedNotNull null
        fun refused(why: String): Nothing = throw AssertionError("person-lines-kept.txt line ${index + 1}, $why: $line")
        val parts = line.split("|").map { it.trim() }
        if (parts.size != 4 || parts.any { it.isEmpty() }) refused("malformed")
        val (file, part, reason, source) = parts
        if (!Regex("https://\\S+|the user, \\d{4}-\\d{2}-\\d{2}").matches(source)) refused("no source")
        Kept(file, part, reason, source)
    }

    // https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/test/java/com/yaz/sms/ui/MotionOnSchemeTest.kt#covers
    private fun Kept.covers(name: String, found: Found) = file == name && part in found.call

    // The check itself first: a line by hand is found, the capsule and what is no line are let by.
    // https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/test/java/com/yaz/sms/ui/MotionOnSchemeTest.kt#theCheckFindsADefaultAndPassesTheScheme
    @Test
    fun theCheckFindsADefaultAndPassesTheScheme() {
        val byHand = """
            ZoneSurface(shape = shape, modifier = Modifier.clickable { onOpen() }) {
                Row(Modifier.padding(10.dp)) { Box { ContactAvatar(name, photo, 44.dp) } }
            }
            ZoneSurface(shape) { Row { FaceAvatar(name, photo, look, members, 48.dp) } }
        """.trimIndent()
        assertEquals(
            listOf("ContactAvatar(name, photo, 44.dp)", "FaceAvatar(name, photo, look, members, 48.dp)"),
            offScheme(byHand).map { it.call }
        )
        val fine = """
            ListCapsule(onClick = onOpen, face = { ContactAvatar(name, photo, ItemLeadingAvatarSize) }) { Row { Text(name) } }
            ZoneSurface(shape) { Column { ContactAvatar(name, photo, 88.dp) } }
            Row { ContactAvatar(name, photo, 40.dp) } // ZoneSurface { Row { ContactAvatar(a, b, c) } }
            ZoneSurface(shape) { Row { Text(name) } }
            fun ContactAvatar(name: String) { ZoneSurface(shape) { Row { Text(name) } } }
        """.trimIndent()
        assertEquals(emptyList<String>(), offScheme(fine).map { it.call })
    }

    // https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/test/java/com/yaz/sms/ui/MotionOnSchemeTest.kt#aKeptLineNeedsItsSource
    @Test
    fun aKeptLineNeedsItsSource() {
        assertEquals(1, appKept("# a note\n\na.kt | part | why | https://example.org/a\n").size)
        assertEquals(1, appKept("a.kt | part | why | the user, 2026-12-23").size)
        assertThrows(AssertionError::class.java) { appKept("a.kt | part | why") }
        assertThrows(AssertionError::class.java) { appKept("a.kt | part | why | because") }
    }

    // https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/test/java/com/yaz/sms/ui/MotionOnSchemeTest.kt#theNamedScreensMoveOnTheScheme
    @Test
    fun everyPersonOfAListIsOnTheCapsule() {
        assertTrue("the sources are read", files.size > 20)
        val own = appKept(
            PersonOnCapsuleTest::class.java.classLoader?.getResourceAsStream("person-lines-kept.txt")
                ?.use { it.bufferedReader().readText() } ?: ""
        )
        val used = mutableSetOf<Kept>()
        val off = files.filter { name(it).startsWith("feature/") }.flatMap { file ->
            val name = name(file)
            offScheme(file.readText()).filter { found ->
                val mine = own.filter { it.covers(name, found) }
                used += mine
                mine.isEmpty()
            }.map { "$name:$it" }
        }
        val stale = (own - used).map { "person-lines-kept.txt matches no face: ${it.file} | ${it.part}" }
        val wrong = off + stale
        assertTrue("a person's line made by hand, not on ListCapsule:\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }
}
