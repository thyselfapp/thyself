package io.github.thyselfapp.storage

import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.storage.StorageException.Kind
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SetAsideTest : StoreTest() {
    private fun writeSomething() = newSession().also { run { store().start(it) } }

    @Suppress("MagicNumber") // Sizes, positions and offsets that only this uses.
    @Test
    fun setAsideKeepsTheBytesAndTheAppCanSaveAgain() {
        writeSomething()
        file.writeBytes(file.readBytes().also { for (i in 4096 until it.size) it[i] = 0x7f })
        val bytes = file.readBytes()
        val store = store()
        assertKind(Kind.DAMAGED) { store.draft() }
        val journal = File(dir, "thyself.db-journal").also { it.writeBytes(byteArrayOf(1, 2, 3)) }
        run { store.setAside() }
        assertContentEquals(bytes, File(dir, "thyself.db.damaged-1").readBytes())
        assertContentEquals(byteArrayOf(1, 2, 3), File(dir, "thyself.db.damaged-1-journal").readBytes())
        assertFalse(journal.exists())
        assertNull(run { store.draft() })
        val s = newSession()
        run { store.start(s) }
        assertEquals(s, run { store().session(s.id) })
    }

    @Test
    fun setAsideAsksForADamagedFileOnly() {
        val s = writeSomething()
        val store = store()
        assertKind(Kind.OTHER) { store.setAside() }
        assertEquals(s, run { store.session(s.id) })
        assertFalse(File(dir, "thyself.db.damaged-1").exists())
    }

    @Suppress("MagicNumber") // Sizes, positions and offsets that only this uses.
    @Test
    fun tryingAgainHalfWayKeepsTheFileWithItsJournal() {
        file.writeBytes(ByteArray(300) { 7 })
        File(dir, "thyself.db.damaged-1-journal").writeBytes(byteArrayOf(1))
        val store = store()
        assertKind(Kind.DAMAGED) { store.draft() }
        run { store.setAside() }
        assertTrue(File(dir, "thyself.db.damaged-1").exists())
        assertContentEquals(byteArrayOf(1), File(dir, "thyself.db.damaged-1-journal").readBytes())
    }

    @Suppress("MagicNumber") // Sizes, positions and offsets that only this uses.
    @Test
    fun aJournalLeftHalfWayIsNotOverwrittenByANewerOne() {
        file.writeBytes(ByteArray(300) { 7 })
        File(dir, "thyself.db.damaged-1-journal").writeBytes(byteArrayOf(1))
        val store = store()
        assertKind(Kind.DAMAGED) { store.draft() }
        File(dir, "thyself.db-journal").writeBytes(byteArrayOf(2))
        run { store.setAside() }
        assertContentEquals(byteArrayOf(1), File(dir, "thyself.db.damaged-1-journal").readBytes())
        assertContentEquals(byteArrayOf(2), File(dir, "thyself.db.damaged-2-journal").readBytes())
        assertTrue(File(dir, "thyself.db.damaged-2").exists())
    }

    @Suppress("MagicNumber") // Sizes, positions and offsets that only this uses.
    @Test
    fun aLateErrorFromTheOldFileDoesNotStopTheNewOne() {
        file.writeBytes(ByteArray(300) { 7 })
        val connection = Connection(source())
        val old = connection.epoch.value
        val error = assertFailsWith<StorageException> { connection.queries() }
        assertEquals(Kind.DAMAGED, connection.translate(error, old).kind)
        connection.setAside()
        assertEquals(Kind.DAMAGED, connection.translate(error, old).kind)
        assertNull(connection.queries().draftId().executeAsOneOrNull())
    }

    @Suppress("MagicNumber") // Sizes, positions and offsets that only this uses.
    @Test
    fun aSecondSetAsideDoesNotOverwriteTheFirst() {
        repeat(2) {
            file.writeBytes(ByteArray(300) { i -> (i + 7).toByte() })
            val store = store()
            assertKind(Kind.DAMAGED) { store.draft() }
            run { store.setAside() }
            run { store.draft() }
            file.delete()
        }
        assertTrue(File(dir, "thyself.db.damaged-1").exists() && File(dir, "thyself.db.damaged-2").exists())
    }
}
