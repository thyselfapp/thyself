package io.github.thyselfapp.storage

import kotlin.test.Test
import kotlin.test.assertEquals

class StoreCompareTest : StoreTest() {
    private fun spoil(id: String) = sql("UPDATE session SET notes = 'x' WHERE id = ?", id)

    @Test
    fun comparingTellsTheSameFromOneThatDiffersOrCantBeRead() {
        val store = store()
        val open = rich().withId("open")
        assertEquals(Comparison(emptyMap(), false), run { store.compare(emptyList()) })
        run { store.add(listOf(restored("same"), restored("changed"), restored("bad"), restored("other"))) }
        spoil("bad")
        val asked = listOf(restored("same"), reworded(restored("changed")), restored("bad"), restored("new"), open)
        val expected = mapOf(
            "same" to Presence.SAME,
            "changed" to Presence.DIFFERENT,
            "bad" to Presence.DIFFERENT,
            "new" to Presence.ABSENT,
            "open" to Presence.ABSENT,
        )
        assertEquals(Comparison(expected, false), run { store.compare(asked) })
        run { store.add(listOf(open)) }
        assertEquals(Comparison(expected + ("open" to Presence.SAME), true), run { store.compare(asked) })
        val finishedNow = Comparison(mapOf("open" to Presence.DIFFERENT), true)
        assertEquals(finishedNow, run { store.compare(listOf(open.finished())) })
        spoil("open")
        assertEquals(true, run { store.compare(emptyList()) }.hasUnfinished)
    }

    @Test
    fun allFinishedHasEveryDateAndCountsWhatCantBeRead() {
        val store = store()
        val far = restored("far", daysLater = 40_000)
        val sessions = listOf(restored("a"), far, restored("bad"), restored("header"), rich().withId("open"))
        run { store.add(sessions) }
        spoil("bad")
        sql("UPDATE session SET mode = 'x' WHERE id = 'header'")
        val all = run { store.allFinished() }
        assertEquals(listOf(far, restored("a")), all.sessions)
        assertEquals(setOf("bad", "header"), all.unreadable.toSet())
    }
}
