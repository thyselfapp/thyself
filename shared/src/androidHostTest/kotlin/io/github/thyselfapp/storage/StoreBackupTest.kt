package io.github.thyselfapp.storage

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.addFragment
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.flow.first
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days

private const val ROOM_FOR_A_FEW = 20
private const val TOO_MUCH = 200_000

internal fun restored(id: String, daysLater: Int = 0): Session {
    val s = rich()
    return s.copy(id = id, startedAt = s.startedAt + daysLater.days).finished()
}

internal fun reworded(s: Session) = s.copy(notes = s.notes.map { it.copy(text = "Other") })

class StoreBackupTest : StoreTest() {
    private fun spoil(id: String) = sql("UPDATE session SET notes = 'x' WHERE id = ?", id)

    @Test
    fun whatIsAddedReadsBackEqualAndTheHistoryHasIt() {
        val sessions = listOf(restored("a"), restored("b", 1), rich(Mode.SHORT).withId("c"))
        assertEquals(listOf("a", "b", "c"), run { store().add(sessions) })
        val store = store()
        for (s in sessions) assertEquals(s, run { store.session(s.id) })
        assertEquals(Draft.Open(sessions[2]), run { store.draft() })
        assertEquals(listOf("b", "a"), run { store.history().first() }.map { it.id })
        assertEquals(emptyList(), run { store.add(sessions) })
    }

    @Test
    fun aRowThatIsThereStaysExactlyAsItWas() {
        val store = store()
        run { store.add(listOf(restored("a"), restored("bad"), rich().withId("open"))) }
        spoil("bad")
        val before = listOf("a", "bad", "open").map(::savedRow)
        val others = listOf(reworded(restored("a")), restored("bad"), reworded(restored("open")), restored("new"))
        assertEquals(listOf("new"), run { store.add(others) })
        assertEquals(before, listOf("a", "bad", "open").map(::savedRow))
    }

    @Test
    fun anIdTwiceIsAddedOnceAsItFirstCame() {
        val first = restored("a")
        assertEquals(listOf("a"), run { store().add(listOf(first, reworded(first))) })
        assertEquals(first, run { store().session("a") })
    }

    @Test
    fun anUnfinishedOneIsAddedOnlyWhereThereIsNone() {
        val open = rich()
        val store = store()
        assertEquals(listOf("x"), run { store.add(listOf(open.withId("x"), open.withId("y"))) })
        assertEquals(listOf("z"), run { store.add(listOf(open.withId("y"), restored("z"))) })
        spoil("x")
        assertEquals(emptyList(), run { store.add(listOf(open.withId("y"))) })
        run { store.delete("x") }
        assertEquals(listOf("y"), run { store.add(listOf(open.withId("y"))) })
    }

    @Test
    fun aFullDiskInTheMiddleAddsNone() {
        val here = restored("here")
        run { store().add(listOf(here)) }
        val before = savedRow("here")
        val store = store(maxPages = ROOM_FOR_A_FEW)
        val big = newSession().withId("big").addFragment(Question.ANXIOUS, "x".repeat(TOO_MUCH), "f0").finished()
        assertKind(Kind.FULL) { store.add(listOf(restored("small"), big)) }
        assertEquals(listOf("here"), rows("SELECT id FROM session") { it.getString(1) })
        assertEquals(before, savedRow("here"))
        assertEquals(listOf("small"), run { store.add(listOf(restored("small"))) })
        assertEquals(listOf("small", "here").toSet(), run { store.history().first() }.map { it.id }.toSet())
    }

    @Test
    fun aDamagedFileAddsNoneAndSaysSo() {
        run { store().add(listOf(restored("a"))) }
        file.writeBytes(ByteArray(file.length().toInt()) { 1 })
        val before = file.readBytes().toList()
        assertKind(Kind.DAMAGED) { store().add(listOf(restored("b"))) }
        assertKind(Kind.DAMAGED) { store().compare(listOf(restored("b"))) }
        assertKind(Kind.DAMAGED) { store().allFinished() }
        assertEquals(before, file.readBytes().toList())
    }

    @Test
    fun whatSqliteSaysIsInNoError() {
        run { store().add(listOf(restored("a"))) }
        sql("CREATE TRIGGER t BEFORE INSERT ON session BEGIN SELECT RAISE(ABORT, '$MARKER'); END")
        val error = assertFailsWith<StorageException> { run { store().add(listOf(restored("b"))) } }
        assertFalse(error.stackTraceToString().contains(MARKER))
        assertNull(error.cause)
        assertEquals(emptyList(), savedRow("b"))
    }
}
