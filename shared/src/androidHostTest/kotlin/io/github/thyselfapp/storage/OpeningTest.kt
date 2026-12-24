package io.github.thyselfapp.storage

import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.addFragment
import io.github.thyselfapp.session.choose
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.setComesTo
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.flow.first
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class OpeningTest : StoreTest() {
    private fun writeSomething() = newSession().also { run { store().start(it) } }

    private fun allFail(kind: Kind) {
        val store = store()
        assertKind(kind) { store.draft() }
        assertKind(kind) { store.start(newSession()) }
        assertKind(kind) { store.save(newSession()) }
        assertKind(kind) { store.session("x") }
        assertKind(kind) { store.delete("x") }
        assertKind(kind) { store.history().first() }
        assertKind(kind) { store.history().first() }
    }

    @Test
    fun anEmptyFileIsNew() {
        file.createNewFile()
        assertNull(run { store().draft() })
        val s = newSession()
        run { store().start(s) }
        assertEquals(s, run { store().session(s.id) })
    }

    @Suppress("MagicNumber") // Sizes, positions and offsets that only this uses.
    @Test
    fun aFileThatIsNotADatabaseIsDamagedAndKept() {
        for (bytes in listOf("hello, this is not a database".toByteArray(), ByteArray(4096) { (it % 251).toByte() })) {
            file.writeBytes(bytes)
            allFail(Kind.DAMAGED)
            assertContentEquals(bytes, file.readBytes())
        }
    }

    @Suppress("MagicNumber") // Sizes, positions and offsets that only this uses.
    @Test
    fun withAJournalBesideItSqliteDecidesIfTheFileIsDamaged() {
        checkHeader(ByteArray(HEADER_SIZE), 4096, hasJournal = true, appVersion = 1)
        assertFailsWith<StorageException> {
            checkHeader(ByteArray(HEADER_SIZE), 4096, hasJournal = false, appVersion = 1)
        }
        file.writeBytes(ByteArray(4096) { 1 })
        File(dir, "thyself.db-journal").writeBytes(ByteArray(10) { 1 })
        allFail(Kind.DAMAGED)
    }

    @Test
    fun aDatabaseWithADamagedPageIsDamagedAndKept() {
        writeSomething()
        val bytes = file.readBytes()
        val broken = bytes.copyOf().also { for (i in 4096 until it.size) it[i] = 0x7f }
        file.writeBytes(broken)
        allFail(Kind.DAMAGED)
        assertContentEquals(broken, file.readBytes())
    }

    @Test
    fun aFileFromANewerVersionIsKeptAndEveryCallFailsTheSameWay() {
        writeSomething()
        sql("PRAGMA user_version = 2")
        val bytes = file.readBytes()
        allFail(Kind.NEWER)
        assertContentEquals(bytes, file.readBytes())
        val store = store()
        assertKind(Kind.NEWER) { store.draft() }
        assertKind(Kind.OTHER) { store.setAside() }
        assertContentEquals(bytes, file.readBytes())
    }

    @Test
    fun runningOutOfMemoryIsNotAStorageError() {
        assertFailsWith<OutOfMemoryError> { run { storeWithoutMemory().draft() } }
    }

    @Test
    fun openingFailsIfSecureDeleteIsNotOn() {
        assertKind(Kind.OTHER) { store(secureDelete = false).draft() }
    }

    @Test
    fun openingFailsIfTheJournalIsNotTheDeletingKind() {
        writeSomething()
        sql("PRAGMA journal_mode = WAL")
        assertKind(Kind.OTHER) { store().draft() }
    }

    @Test
    fun aFullDiskIsFullAndTheOldVersionStays() {
        val s = writeSomething()
        val pages = (file.length() / 4096).toInt()
        val big = s.addFragment(Question.ANXIOUS, "x", "f0").choose("f0").setComesTo("f0", "é".repeat(200_000))
        assertKind(Kind.FULL) { store(maxPages = pages).save(big) }
        assertEquals(s, run { store().session(s.id) })
    }
}
