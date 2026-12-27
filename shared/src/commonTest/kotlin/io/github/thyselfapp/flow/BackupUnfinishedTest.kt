package io.github.thyselfapp.flow

import io.github.thyselfapp.backup.BackupFile
import io.github.thyselfapp.backup.readBackup
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** A backup never leaves the unfinished session out without saying so. */
class BackupUnfinishedTest {
    private fun FakeFile.ids() =
        checkNotNull(assertIs<BackupFile.Locked>(readBackup(bytes)).open(HARD, FakeCipher)).sessions.map { it.id }

    @Test
    fun oneThatCouldntBeReadAfterItWasAddedStopsSavingUntilItIs() = backupTest { b ->
        b.showBackup()
        b.pick(backupOf(stored("a"), unfinished("open")))
        b.open()
        b.rig.storage.fail("draft", Kind.OTHER)
        b.add()
        assertEquals(true, b.rig.state.readFailed)
        b.flow.showSaving(b.at)
        b.type()
        b.save()
        assertEquals(BackupMessage.CANNOT_OPEN, b.state.message)
        assertEquals(emptyList(), b.files.names)
        b.rig.storage.fail("draft", null)
        b.save()
        val file = FakeFile()
        b.flow.newPicked(file)
        b.settle()
        assertEquals(setOf("a", "open"), file.ids().toSet())
    }

    @Test
    fun afterTheAppWasClosedItsReadFirst() = backupTest { b ->
        b.rig.storage.disk = unfinished("open")
        b.flow.newPicked(null)
        assertEquals(Screen.LOADING, b.rig.state.screen)
        b.flow.showSaving(b.at)
        val file = FakeFile()
        b.saveTo(file)
        assertEquals(listOf("open"), file.ids())
    }

    /** Begins to save, and finishes the session before or after the finished ones are read. */
    private fun BackupRig.finishedWhileSaving(before: Boolean): List<String> {
        rig.storage.disk = unfinished("open")
        showSaving()
        type()
        storage.hold("allFinished")
        if (before) storage.sessions["open"] = stored("open")
        save()
        rig.flow.continueDraft("open")
        rig.finish()
        rig.flow.reply(checkNotNull(rig.state.ask), yes = true)
        settle()
        assertNull(rig.state.writing)
        storage.release("allFinished")
        settle()
        val file = FakeFile()
        flow.newPicked(file)
        settle()
        return file.ids()
    }

    @Test
    fun oneFinishedAfterTheFinishedOnesWereReadIsInIt() = backupTest { b ->
        assertEquals(listOf("open"), b.finishedWhileSaving(before = false))
    }

    @Test
    fun oneFinishedBeforeThatIsInItOnce() = backupTest { b ->
        assertEquals(listOf("open"), b.finishedWhileSaving(before = true))
    }

    @Test
    fun turningThePhoneWhileEncryptingAsksNothingOverEmptyFields() = backupTest { b ->
        b.storage.unreadable += "x"
        b.showSaving(stored("a"))
        b.type()
        b.storage.hold("allFinished")
        b.save()
        b.flow.fieldsGone(b.at)
        b.storage.release("allFinished")
        b.settle()
        assertNull(b.state.leaveOut)
        assertNull(b.state.problem)
        assertEquals(true, b.state.idle)
    }

    @Test
    fun oneAddedWhileAStartIsUnderWayIsReadAfterIt() = backupTest { b ->
        b.rig.load()
        b.rig.storage.hold("start")
        b.rig.flow.start(Mode.FULL)
        b.settle()
        b.rig.storage.disk = unfinished("open")
        b.rig.flow.draftAdded()
        b.rig.storage.release("start")
        b.settle()
        assertEquals("open", b.rig.session.id)
        assertEquals(Screen.START, b.rig.state.screen)
    }
}
