@file:Suppress("MagicNumber")

package io.github.thyselfapp.storage

import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StartAndSaveTest : StoreTest() {
    @Test
    fun startIsRefusedWhileAnotherSessionIsUnfinished() {
        val store = store()
        run { store.start(newSession()) }
        assertKind(Kind.DRAFT_EXISTS) { store.start(newSession()) }
        assertKind(Kind.DRAFT_EXISTS) { store().start(newSession()) }
        assertEquals(1, rows("SELECT count(*) FROM session") { it.getInt(1) }.single())
    }

    @Test
    fun theDatabaseItselfRefusesASecondUnfinishedSession() {
        run { store().start(newSession()) }
        val failure = runCatching {
            sql("INSERT INTO session VALUES ('other', 0, 0, 'full', NULL, '[]')")
        }.exceptionOrNull()
        assertTrue(failure != null)
    }

    @Test
    fun startRefusesAKnownIdAndAFinishedSession() {
        val s = newSession()
        val store = store()
        run { store.start(s) }
        run { store.save(s.finished()) }
        assertKind(Kind.OTHER) { store.start(s) }
        assertKind(Kind.OTHER) { store.start(newSession().finished()) }
        val draft = newSession()
        run { store.start(draft) }
        assertKind(Kind.OTHER) { store.start(draft) }
    }

    @Test
    fun saveChangesAnUnfinishedSessionAndFinishingIsASave() {
        val s = newSession()
        run { store().start(s) }
        val written = rich(offset = s.offset).withId(s.id)
        run { store().save(written) }
        assertEquals(written, run { store().session(s.id) })
        run { store().save(written.finished()) }
        assertEquals(written.finished(), run { store().session(s.id) })
        assertNull(run { store().draft() })
    }

    @Test
    fun saveToAFinishedSessionChangesNothingAndIsGone() {
        val s = newSession()
        val store = store()
        run { store.start(s) }
        run { store.save(s.finished()) }
        val before = savedRow(s.id)
        val stale = rich().withId(s.id)
        assertKind(Kind.GONE) { store.save(stale) }
        assertKind(Kind.GONE) { store().save(stale) }
        assertKind(Kind.GONE) { store().save(s) }
        assertEquals(before, savedRow(s.id))
    }

    @Test
    fun saveToADeletedSessionDoesNotBringItBack() {
        val s = newSession()
        run { store().start(s) }
        run { store().delete(s.id) }
        assertKind(Kind.GONE) { store().save(rich().withId(s.id)) }
        assertKind(Kind.GONE) { store().save(rich().withId(s.id).finished()) }
        assertEquals(0, rows("SELECT count(*) FROM session") { it.getInt(1) }.single())
    }
}
