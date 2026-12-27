package io.github.thyselfapp.flow

import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** From the picker to the sessions added. */
class BackupRestoringTest {
    @Test
    fun nothingIsAddedBeforeTheTapAndThenAllOfItIs() = backupTest { b ->
        b.showBackup()
        b.pick(backupOf(stored("a"), stored("b")))
        assertEquals(BackupPage.OPENING, b.state.page)
        b.open()
        assertEquals(2, b.state.numbers?.fresh)
        assertEquals(true, b.state.canAdd)
        assertEquals(emptyMap(), b.storage.sessions)
        b.add()
        assertEquals(mapOf("a" to stored("a"), "b" to stored("b")), b.storage.sessions.toMap())
        assertEquals(BackupPage.BACKUP, b.state.page)
        assertEquals(BackupMessage.ADDED, b.state.message)
        assertEquals(RestoreAdded(2, 0, draftStays = false), b.state.added)
        assertNull(b.state.holding)
    }

    @Test
    fun whatTheFileIsIsToldBeforeAnyPassphrase() = backupTest { b ->
        b.showBackup()
        val good = backupOf(stored("a")).bytes.decodeToString()
        val cases = mapOf(
            FakeFile() to BackupMessage.NOT_BACKUP,
            FakeFile("{}".encodeToByteArray()) to BackupMessage.NOT_BACKUP,
            FakeFile(good.replace("\"version\":1", "\"version\":2").encodeToByteArray()) to BackupMessage.FILE_NEWER,
            FakeFile().apply { tooBig = true } to BackupMessage.FILE_TOO_BIG,
            FakeFile().apply { fail("read", NotImplementedError(INVENTED)) } to BackupMessage.FILE_UNREADABLE,
        )
        for ((file, message) in cases) {
            b.pick(file)
            assertEquals(BackupPage.BACKUP, b.state.page)
            assertEquals(message, b.state.message)
            assertEquals(true, b.state.idle)
        }
        b.files.opens = false
        b.flow.restore(b.at, b.files)
        b.settle()
        assertEquals(BackupMessage.NO_PICKER, b.state.message)
    }

    @Test
    fun aWrongPassphraseKeepsTheFileAndTheFieldToTryAgain() = backupTest { b ->
        b.showBackup()
        b.pick(backupOf(stored("a")))
        val before = b.state.emptied
        b.open("another")
        assertEquals(BackupMessage.WRONG, b.state.message)
        assertEquals(before, b.state.emptied)
        b.open("")
        assertEquals(BackupMessage.WRONG, b.state.message)
        b.open()
        assertNull(b.state.message)
        assertEquals(BackupPage.RESTORING, b.state.page)
        assertEquals(before + 1, b.state.emptied)
        assertEquals(emptyList(), b.checked)
    }

    @Test
    fun leavingThePickerChangesNothing() = backupTest { b ->
        b.showBackup()
        b.flow.restore(b.at, b.files)
        b.settle()
        assertEquals(BackupUnderway.CHOOSING_EXISTING, b.state.underway)
        b.flow.existingPicked(null)
        assertEquals(true, b.state.idle)
        assertNull(b.state.message)
    }

    @Test
    fun anAppClosedBehindThePickerReadsTheFileAllTheSame() = backupTest { b ->
        b.flow.existingPicked(backupOf(stored("a")))
        b.settle()
        assertEquals(BackupPage.OPENING, b.state.page)
    }

    @Test
    fun aLateFileDoesntComeOverASession() = backupTest { b ->
        b.rig.begin()
        b.flow.existingPicked(backupOf(stored("a")))
        b.flow.newPicked(FakeFile())
        b.settle()
        assertNull(b.state.page)
    }

    @Test
    fun comparingThatFailsCanBeTriedAgain() = backupTest { b ->
        b.showBackup()
        b.pick(backupOf(stored("a")))
        b.storage.fail("compare", Kind.OTHER)
        b.open()
        assertEquals(BackupMessage.CANNOT_OPEN, b.state.message)
        assertEquals(false, b.state.canAdd)
        b.storage.fail("compare", null)
        b.flow.tryAgain(b.at, BackupMessage.CANNOT_OPEN)
        b.settle()
        assertEquals(1, b.state.numbers?.fresh)
    }

    @Test
    fun addingThatFailsSaysWhyAndCanBeTriedAgain() = backupTest { b ->
        b.showBackup()
        b.pick(backupOf(stored("a")))
        b.open()
        for ((kind, message) in mapOf(
            Kind.FULL to BackupMessage.CANNOT_ADD_FULL,
            Kind.OTHER to BackupMessage.CANNOT_ADD,
        )) {
            b.storage.fail("add", kind)
            b.add()
            assertEquals(message, b.state.message)
        }
        b.storage.fail("add", null)
        b.flow.tryAgain(b.at, BackupMessage.CANNOT_ADD)
        b.settle()
        assertEquals(BackupMessage.ADDED, b.state.message)
    }

    @Test
    fun addedMeanwhileTheNumbersAreWorkedOutAgain() = backupTest { b ->
        b.showBackup()
        b.pick(backupOf(stored("a")))
        b.open()
        b.storage.sessions["a"] = stored("a")
        b.add()
        assertEquals(BackupPage.RESTORING, b.state.page)
        assertNull(b.state.message)
        assertEquals(true, b.state.numbers?.allHere)
        assertEquals(false, b.state.canAdd)
    }

    @Test
    fun twoTapsAddOnceAndBackWaits() = backupTest { b ->
        b.showBackup()
        b.pick(backupOf(stored("a")))
        b.open()
        b.storage.hold("add")
        b.flow.add(b.at)
        b.flow.add(b.at)
        b.settle()
        b.flow.back(b.at)
        assertEquals(BackupUnderway.ADDING, b.state.underway)
        b.storage.release("add")
        b.settle()
        assertEquals(1, b.storage.calls.count { it == "add" })
        assertEquals(1, b.state.added?.count)
    }
}
