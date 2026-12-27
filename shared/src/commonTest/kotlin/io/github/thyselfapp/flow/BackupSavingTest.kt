package io.github.thyselfapp.flow

import io.github.thyselfapp.backup.BACKUP_LIMIT_BYTES
import io.github.thyselfapp.backup.BackupFile
import io.github.thyselfapp.backup.readBackup
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** From the button to the file. */
class BackupSavingTest {
    private fun FakeFile.sessions(): List<Session> =
        checkNotNull(assertIs<BackupFile.Locked>(readBackup(bytes)).open(HARD, FakeCipher)).sessions

    @Test
    fun everythingIsInTheFileAndThePageSaysSaved() = backupTest { b ->
        b.rig.storage.disk = unfinished("open")
        b.showSaving(stored("a"), stored("b"))
        val file = FakeFile()
        val before = b.state.emptied
        b.type()
        b.save()
        assertEquals(BackupUnderway.CHOOSING_NEW, b.state.underway)
        assertEquals(listOf("thyself-backup-2026-12-08.json"), b.files.names)
        assertEquals(before + 1, b.state.emptied)
        b.flow.newPicked(file)
        b.settle()
        assertEquals(setOf("a", "b", "open"), file.sessions().map { it.id }.toSet())
        assertEquals(BackupPage.BACKUP, b.state.page)
        assertEquals(BackupMessage.SAVED, b.state.message)
        assertNull(b.state.holding)
        b.flow.showSaving(b.at)
        assertNull(b.state.message)
    }

    @Test
    fun anEmptyUnfinishedSessionIsLeftOutWithoutAWord() = backupTest { b ->
        b.rig.begin()
        val empty = b.rig.session.id
        b.rig.storage.fail("delete", Kind.OTHER)
        b.rig.flow.back(b.rig.w.at)
        b.settle()
        assertEquals(empty, b.rig.state.writing?.session?.id)
        val file = FakeFile()
        b.showSaving(stored("a"))
        b.saveTo(file)
        assertEquals(listOf("a"), file.sessions().map { it.id })
    }

    @Test
    fun aQuestionComesFirstIfSomeCantBeRead() = backupTest { b ->
        b.rig.storage.unreadable = "draft"
        b.storage.unreadable += "x"
        b.showSaving(stored("a"))
        b.type()
        b.save()
        assertEquals(2, b.state.leaveOut)
        assertEquals(emptyList(), b.files.calls)
        b.flow.leaveOut(b.at, 1, HARD, HARD, b.files)
        assertEquals(2, b.state.leaveOut)
        b.flow.back(b.at)
        assertNull(b.state.leaveOut)
        b.save()
        b.flow.leaveOut(b.at, 2, HARD, HARD, b.files)
        b.settle()
        assertEquals(BackupUnderway.CHOOSING_NEW, b.state.underway)
    }

    @Test
    fun noneReadableIsToldAndNothingIsAsked() = backupTest { b ->
        b.storage.unreadable += "x"
        b.showSaving()
        b.type()
        b.save()
        assertEquals(BackupMessage.NONE_READABLE, b.state.message)
        assertEquals(emptyList(), b.files.calls)
    }

    @Test
    fun aFileWithSomethingInItIsLeftAsItIs() = backupTest { b ->
        b.showSaving(stored("a"))
        val file = FakeFile(byteArrayOf(1))
        b.saveTo(file)
        assertContentEquals(byteArrayOf(1), file.bytes)
        assertEquals(BackupMessage.NOT_EMPTY, b.state.message)
        assertEquals(BackupPage.SAVING, b.state.page)
        assertEquals(false, b.state.canSave)
        assertNull(b.state.holding)
    }

    @Test
    fun everyWayItCanFailIsToldAndHoldsNothing() = backupTest { b ->
        b.showSaving(stored("a"))
        b.saveTo(FakeFile().apply { fail("save", IllegalStateException(INVENTED)) })
        assertEquals(BackupMessage.FAILED, b.state.message)
        assertNull(b.state.holding)
        b.files.opens = false
        b.type()
        b.save()
        assertEquals(BackupMessage.FAILED, b.state.message)
        assertNull(b.state.holding)
        b.files.fail("chooseNew", IllegalStateException())
        b.type()
        b.save()
        assertEquals(BackupMessage.FAILED, b.state.message)
        assertEquals(true, b.state.idle)
    }

    @Test
    fun sessionsThatCantBeReadCanBeTriedAgain() = backupTest { b ->
        b.showSaving(stored("a"))
        b.type()
        b.storage.fail("allFinished", Kind.OTHER)
        b.save()
        assertEquals(BackupMessage.CANNOT_OPEN, b.state.message)
        assertEquals(true, b.state.canSave)
        b.storage.fail("allFinished", null)
        b.save()
        assertEquals(BackupUnderway.CHOOSING_NEW, b.state.underway)
    }

    @Test
    fun moreThanTheLimitIsToldBeforeThePicker() = backupTest { b ->
        b.showSaving(stored("a", "x".repeat(BACKUP_LIMIT_BYTES)))
        b.type()
        b.save()
        assertEquals(BackupMessage.TOO_BIG, b.state.message)
        assertEquals(emptyList(), b.files.calls)
    }

    @Test
    fun leavingThePickerOrBackBehindItDropsWhatWasEncrypted() = backupTest { b ->
        b.showSaving(stored("a"))
        b.type()
        b.save()
        b.flow.newPicked(null)
        assertEquals(BackupPage.SAVING, b.state.page)
        assertNull(b.state.message)
        assertNull(b.state.holding)
        b.type()
        b.save()
        b.flow.back(b.at)
        assertNull(b.state.holding)
        val late = FakeFile()
        b.flow.newPicked(late)
        b.settle()
        assertEquals(emptyList(), late.calls)
        assertEquals(BackupMessage.FAILED, b.state.message)
    }

    @Test
    fun anAppClosedBehindThePickerSaysItWasntSaved() = backupTest { b ->
        val file = FakeFile()
        b.flow.newPicked(null)
        assertEquals(BackupMessage.FAILED, b.state.message)
        b.flow.back(b.at)
        b.flow.newPicked(file)
        b.settle()
        assertEquals(BackupPage.BACKUP, b.state.page)
        assertEquals(BackupMessage.FAILED, b.state.message)
        assertEquals(emptyList(), file.calls)
    }

    @Test
    fun backCancelsReadingButNotWriting() = backupTest { b ->
        b.showSaving(stored("a"))
        b.type()
        b.storage.hold("allFinished")
        b.save()
        assertEquals(BackupUnderway.ENCRYPTING, b.state.underway)
        b.flow.back(b.at)
        b.storage.release("allFinished")
        b.settle()
        assertEquals(emptyList(), b.files.calls)
        b.flow.showSaving(b.at)
        b.type()
        b.save()
        val file = FakeFile().apply { hold("save") }
        b.flow.newPicked(file)
        b.flow.newPicked(file)
        b.settle()
        b.flow.back(b.at)
        assertEquals(BackupUnderway.WRITING, b.state.underway)
        file.release("save")
        b.settle()
        assertEquals(BackupMessage.SAVED, b.state.message)
        assertEquals(listOf("save"), file.calls)
    }
}
