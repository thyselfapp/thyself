package io.github.thyselfapp.storage

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.addFragment
import io.github.thyselfapp.session.choose
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.setComesTo
import io.github.thyselfapp.storage.StorageException.Kind
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PrivacyAndSizeTest : StoreTest() {
    private fun contains(f: File, text: String) = String(f.readBytes(), Charsets.ISO_8859_1).contains(text)

    @Test
    fun deletingRemovesTheRowAndTheTextIsInNeitherTheFileNorItsJournal() {
        val s = newSession()
        val first = s.addFragment(Question.ANXIOUS, "first-$MARKER", "f0")
        val second = s.addFragment(Question.ANXIOUS, "second-$MARKER", "f0")
        val store = store()
        run { store.start(first) }
        assertTrue(contains(file, "first-$MARKER"))
        run { store.save(second) }
        assertFalse(contains(file, "first-$MARKER"))
        assertTrue(contains(file, "second-$MARKER"))
        run { store.delete(s.id) }
        assertEquals(emptyList(), savedRow(s.id))
        assertFalse(contains(file, MARKER))
        assertFalse(File(dir, "thyself.db-journal").let { it.exists() && contains(it, MARKER) })
    }

    @Suppress("MagicNumber") // Sizes, positions and offsets that only this uses.
    @Test
    fun aDocumentOfSeveralPiecesReadsBackWholeWithAnEmojiWhereTwoMeet() {
        val base = newSession().addFragment(Question.ANXIOUS, "x", "f0").choose("f0")
        val encoded = encodeNotes(base.setComesTo("f0", "").notes)
        val prefix = encoded.codePointCount(0, encoded.indexOf("\"comesTo\":\"\"") + "\"comesTo\":\"".length)
        for (emojiAt in listOf(262_143, 262_144, 524_287, 524_288)) {
            val text = "é".repeat(emojiAt - prefix) + "\uD83D\uDE00" + "ü".repeat(300_000)
            val s = base.setComesTo("f0", text)
            file.delete()
            run { store().start(s) }
            val stored = rows("SELECT length(notes) FROM session") { it.getLong(1) }.single()
            assertTrue(stored > 524_288, "$stored")
            assertEquals(s, run { store().session(s.id) }, "emoji at $emojiAt")
        }
    }

    @Test
    fun threeMegabytesNotAllAsciiReadBack() {
        val base = newSession(Mode.FULL).addFragment(Question.UPSET, "x", "f0").choose("f0")
        val s = base.setComesTo("f0", "añ\uD83D\uDE00z".repeat(750_000))
        run { store().start(s) }
        assertEquals(s, run { store().session(s.id) })
    }

    @Suppress("MagicNumber") // Sizes, positions and offsets that only this uses.
    @Test
    fun noUserTextIsInAnyErrorItsMessageItsCauseItsSuppressedOrItsStackTrace() {
        val s = newSession().addFragment(Question.ANXIOUS, MARKER, "f0")
        val store = store()
        run { store.start(s) }
        run { store.save(s.finished()) }
        sql("UPDATE session SET notes = ? WHERE id = ?", """[{"question":"$MARKER"}]""", s.id)
        val failures = listOf<suspend () -> Any?>(
            { store.start(s.copy(finishedAt = null).addFragment(Question.UPSET, MARKER, "f1")) },
            { store.save(s.copy(finishedAt = null)) },
            { store.session(s.id) },
            {
                store.finishedBetween(
                    kotlinx.datetime.LocalDate.parse("2000-01-01"),
                    kotlinx.datetime.LocalDate.parse("2100-01-01"),
                )
            },
        ).mapNotNull { runCatching { run { it() } }.exceptionOrNull() }.toMutableList()
        val d = newSession().addFragment(Question.UPSET, MARKER, "g0").choose("g0")
        run { store().start(d) }
        val pages = (file.length() / 4096).toInt()
        val big = d.setComesTo("g0", MARKER.repeat(20_000))
        failures += assertFailsWith<StorageException> { run { store(maxPages = pages).save(big) } }
        val bytes = file.readBytes()
        file.writeBytes(bytes.copyOf(4096) + "$MARKER ".repeat(1000).toByteArray())
        failures += assertFailsWith<StorageException> { run { store().draft() } }
        file.writeBytes("$MARKER ".repeat(100).toByteArray())
        failures += assertFailsWith<StorageException> { run { store().draft() } }
        assertEquals(
            setOf(Kind.OTHER, Kind.GONE, Kind.UNREADABLE, Kind.FULL, Kind.DAMAGED),
            failures.map {
                (it as StorageException).kind
            }.toSet(),
        )
        for (e in failures) {
            assertTrue(e is StorageException)
            assertEquals("Storage failed: ${e.kind}", e.message)
            assertNull(e.cause)
            assertTrue(e.suppressed.isEmpty())
            assertFalse(MARKER in e.toString() || MARKER in e.stackTraceToString())
        }
    }
}
