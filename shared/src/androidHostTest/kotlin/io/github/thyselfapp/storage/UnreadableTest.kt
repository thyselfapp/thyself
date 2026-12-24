package io.github.thyselfapp.storage

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private fun doc(vararg questions: String) = questions.joinToString(",", "[", "]")

private fun anxious(fields: String) = """{"question":"anxious",$fields}"""

class UnreadableTest : StoreTest() {
    private fun fragment(id: String = "f", text: String = "t", extra: String = "") =
        """{"id":"$id","text":"$text","chosen":false,"answers":[],"comesTo":""$extra}"""
    private fun withFragments(vararg fragments: String) =
        doc(anxious("\"text\":\"A\",\"fragments\":[${fragments.joinToString(",")}]"), upset, excited)

    private val anxious = """{"question":"anxious","text":"A","fragments":[]}"""
    private val upset = """{"question":"upset","text":"U","fragments":[]}"""
    private val excited = """{"question":"excited","text":"E","fragments":[]}"""

    private val badNotes = mapOf(
        "not json" to "not json",
        "empty" to "",
        "an object" to "{}",
        "trailing text" to doc(anxious, upset, excited) + " x",
        "unknown field" to doc(anxious("\"text\":\"A\",\"fragments\":[],\"extra\":1"), upset, excited),
        "missing field" to doc(anxious("\"fragments\":[]"), upset, excited),
        "null field" to doc(anxious("\"text\":null,\"fragments\":[]"), upset, excited),
        "wrong type" to doc(anxious("\"text\":\"A\",\"fragments\":\"none\""), upset, excited),
        "number for text" to doc(anxious("\"text\":5,\"fragments\":[]"), upset, excited),
        "quoted boolean" to withFragments(fragment().replace("false", "\"false\"")),
        "unknown question" to doc(anxious, upset, excited.replace("excited", "angry")),
        "questions out of order" to doc(upset, anxious, excited),
        "two questions" to doc(anxious, upset),
        "blank fragment" to withFragments(fragment(text = " ")),
        "one id twice" to withFragments(fragment(), fragment()),
        "unknown field in an answer" to withFragments(
            fragment().replace(
                """"answers":[]""",
                """"answers":[{"prompt":"p","promptText":"t","text":"x","more":1}]""",
            ),
        ),
        "one prompt answered twice" to withFragments(
            fragment().replace(
                """"answers":[]""",
                """"answers":[{"prompt":"p","promptText":"t","text":"x"},{"prompt":"p","promptText":"t","text":"y"}]""",
            ),
        ),
    )

    private fun finishedWith(id: String): String {
        val s = newSession().withId(id)
        run { store().start(s) }
        run { store().save(s.finished()) }
        return id
    }

    @Test
    fun everyKindOfBadNotesIsUnreadableAndUntouched() {
        val good = rich().withId("good").finished()
        run { store().start(good.copy(finishedAt = null)) }
        run { store().save(good) }
        for ((name, notes) in badNotes) {
            val id = finishedWith("bad")
            sql("UPDATE session SET notes = ? WHERE id = ?", notes, id)
            val before = savedRow(id)
            assertKind(Kind.UNREADABLE) { store().session(id) }
            assertEquals(good, run { store().session("good") }, name)
            assertTrue(run { store().history().first() }.any { it.id == id }, name)
            val export = run { store().finishedBetween(LocalDate.parse("2000-01-01"), LocalDate.parse("2100-01-01")) }
            assertEquals(listOf(id), export.unreadable, name)
            assertEquals(listOf("good"), export.sessions.map { it.id }, name)
            assertEquals(before, savedRow(id), name)
            run { store().delete(id) }
            assertEquals(emptyList(), savedRow(id), name)
        }
    }

    @Test
    fun anUnknownModeOrAnImpossibleOffsetIsUnreadableAndListedByItsStartInUtc() {
        val columns = mapOf(
            "unknown mode" to ("mode" to "tiny"),
            "offset too big" to ("offsetSeconds" to 99_999L),
            "offset too small" to ("offsetSeconds" to -99_999L),
        )
        val good = rich().withId("good").finished()
        run { store().start(good.copy(finishedAt = null)) }
        run { store().save(good) }
        for ((name, change) in columns) {
            val id = finishedWith("odd")
            sql("UPDATE session SET ${change.first} = ? WHERE id = ?", change.second, id)
            val before = savedRow(id)
            assertKind(Kind.UNREADABLE) { store().session(id) }
            val entry = run { store().history().first() }.single { it.id == id }
            assertIs<HistoryEntry.Unreadable>(entry, name)
            assertEquals(LocalDate.parse("2026-12-08"), entry.date, name)
            assertEquals(
                listOf(id),
                run {
                    store().finishedBetween(LocalDate.parse("2026-12-08"), LocalDate.parse("2026-12-08"))
                }.unreadable,
                name,
            )
            assertEquals(good, run { store().session("good") }, name)
            assertEquals(before, savedRow(id), name)
            run { store().delete(id) }
            assertEquals(emptyList(), savedRow(id), name)
        }
    }

    @Test
    fun anAbsurdStartDoesNotHideTheOthers() {
        val good = rich().withId("good").finished()
        run { store().start(good.copy(finishedAt = null)) }
        run { store().save(good) }
        for (start in listOf(Long.MAX_VALUE, Long.MIN_VALUE)) {
            val id = finishedWith("odd")
            sql("UPDATE session SET startedAtMillis = ? WHERE id = ?", start, id)
            val before = savedRow(id)
            assertEquals(setOf("good", id), run { store().history().first() }.map { it.id }.toSet())
            val export = run { store().finishedBetween(LocalDate.parse("2000-01-01"), LocalDate.parse("2100-01-01")) }
            assertEquals(listOf(good), export.sessions)
            assertEquals(before, savedRow(id))
            run { store().delete(id) }
        }
    }

    @Test
    fun anUnreadableHeaderIsReportedOnlyForTheDatesItIsListedOn() {
        val id = finishedWith("odd")
        sql("UPDATE session SET mode = 'tiny' WHERE id = ?", id)
        val day = LocalDate.parse("2026-12-08")
        assertEquals(
            emptyList(),
            run {
                store().finishedBetween(LocalDate.parse("2026-12-09"), LocalDate.parse("2026-12-09"))
            }.unreadable,
        )
        assertEquals(
            emptyList(),
            run {
                store().finishedBetween(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-07"))
            }.unreadable,
        )
        assertEquals(listOf(id), run { store().finishedBetween(day, day) }.unreadable)
    }

    @Test
    fun anUnreadableDraftIsReportedByIdBlocksANewOneAndCanBeDeleted() {
        val s = newSession(Mode.SHORT)
        run { store().start(s) }
        sql("UPDATE session SET notes = 'garbage' WHERE id = ?", s.id)
        val before = savedRow(s.id)
        assertEquals(Draft.Unreadable(s.id), run { store().draft() })
        assertKind(Kind.DRAFT_EXISTS) { store().start(newSession()) }
        assertEquals(before, savedRow(s.id))
        run { store().delete(s.id) }
        assertEquals(null, run { store().draft() })
        run { store().start(newSession()) }
    }

    @Test
    fun savingAWholeCopyOfAnUnreadableDraftPutsItRight() {
        val s = rich()
        run { store().start(s) }
        sql("UPDATE session SET notes = 'garbage' WHERE id = ?", s.id)
        assertKind(Kind.UNREADABLE) { store().session(s.id) }
        run { store().save(s) }
        assertEquals(s, run { store().session(s.id) })
    }

    @Test
    fun savingOverAnUnreadableFinishedSessionIsGoneAndChangesNothing() {
        val s = rich()
        run { store().start(s) }
        run { store().save(s.finished()) }
        sql("UPDATE session SET notes = 'garbage' WHERE id = ?", s.id)
        val before = savedRow(s.id)
        assertKind(Kind.GONE) { store().save(s) }
        assertKind(Kind.GONE) { store().save(s.finished()) }
        assertEquals(before, savedRow(s.id))
    }
}
