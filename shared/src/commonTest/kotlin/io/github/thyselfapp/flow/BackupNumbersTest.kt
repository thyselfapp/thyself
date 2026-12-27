package io.github.thyselfapp.flow

import io.github.thyselfapp.backup.OpenedBackup
import io.github.thyselfapp.storage.Comparison
import io.github.thyselfapp.storage.Presence
import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Which group each session of a backup is in, and what becomes of the unfinished one. */
class BackupNumbersTest {
    private fun BackupRig.restoring(file: FakeFile): RestoreNumbers {
        showBackup()
        pick(file)
        open()
        return checkNotNull(state.numbers)
    }

    @Test
    fun allTheGroupsTogether() {
        val sessions = listOf(stored("new"), stored("same"), stored("other"), unfinished("open"))
        val presence = mapOf(
            "new" to Presence.ABSENT,
            "same" to Presence.SAME,
            "other" to Presence.DIFFERENT,
            "open" to Presence.ABSENT,
        )
        val backup = OpenedBackup(sessions, bad = 2)
        val stays = RestoreNumbers(6, 1, 1, 2, draftStays = true, draftFresh = false, allHere = false)
        assertEquals(stays, backup.numbers(Comparison(presence, hasUnfinished = true), holds = false))
        assertEquals(stays, backup.numbers(Comparison(presence, hasUnfinished = false), holds = true))
        assertEquals(
            stays.copy(fresh = 2, draftStays = false, draftFresh = true),
            backup.numbers(Comparison(presence, hasUnfinished = false), holds = false),
        )
    }

    @Test
    fun theyreAllHereOnlyIfEveryOneIs() {
        val same = Comparison(mapOf("a" to Presence.SAME), hasUnfinished = false)
        assertEquals(true, OpenedBackup(listOf(stored("a")), 0).numbers(same, false).allHere)
        assertEquals(false, OpenedBackup(listOf(stored("a")), 1).numbers(same, false).allHere)
        assertEquals(false, OpenedBackup(emptyList(), 0).numbers(same, false).allHere)
    }

    @Test
    fun oneUnfinishedHereAndFinishedInTheBackupIsDifferentAndTheOtherWayRound() = backupTest { b ->
        b.rig.storage.disk = unfinished("a")
        b.storage.sessions["b"] = stored("b")
        val numbers = b.restoring(backupOf(stored("a"), unfinished("b")))
        assertEquals(2, numbers.different)
        assertEquals(0, numbers.fresh)
        assertEquals(false, numbers.draftStays)
    }

    @Test
    fun oneHeldAndNotSavedKeepsTheBackupsOut() = backupTest { b ->
        b.rig.begin()
        b.rig.add("an invented worry")
        b.rig.flow.back(b.rig.w.at)
        while (b.rig.state.screen != Screen.START) b.rig.flow.back(b.rig.w.at)
        b.settle()
        // Gone from the database, but not from the screen.
        b.rig.storage.disk = null
        val numbers = b.restoring(backupOf(stored("a"), unfinished("open")))
        assertEquals(true, numbers.draftStays)
        assertEquals(1, numbers.fresh)
        b.add()
        assertEquals(RestoreAdded(1, 0, draftStays = true), b.state.added)
        assertNull(b.rig.storage.disk)
    }

    @Test
    fun oneStartedSinceTheNumbersKeepsItOutAndIsTold() = backupTest { b ->
        b.restoring(backupOf(stored("a"), unfinished("open")))
        assertEquals(2, b.state.numbers?.fresh)
        b.rig.storage.disk = unfinished("mine")
        b.add()
        assertEquals(RestoreAdded(1, 0, draftStays = true), b.state.added)
        assertEquals("mine", b.rig.storage.disk?.id)
    }

    @Test
    fun anUnfinishedOneAddedCanBeContinuedAndNothingStartsBeforeItsRead() = backupTest { b ->
        b.restoring(backupOf(unfinished("open")))
        b.rig.storage.hold("draft")
        b.add()
        assertEquals(BackupMessage.ADDED, b.state.message)
        assertEquals(Underway.OPENING, b.rig.state.underway)
        assertEquals(false, b.rig.state.canStart)
        b.rig.storage.release("draft")
        b.settle()
        b.rig.flow.continueDraft("open")
        assertEquals(unfinished("open"), b.rig.session)
        assertEquals(Screen.WRITING, b.rig.state.screen)
    }

    @Test
    fun anAddedOneThatCantBeReadIsAsAtTheStart() = backupTest { b ->
        b.restoring(backupOf(unfinished("open")))
        b.rig.storage.fail("draft", Kind.OTHER)
        b.add()
        assertEquals(true, b.rig.state.readFailed)
        assertEquals(false, b.rig.state.canStart)
        b.rig.storage.fail("draft", null)
        b.rig.load()
        assertEquals("open", b.rig.session.id)
    }

    @Test
    fun withOneHeldNothingIsReadAgain() = backupTest { b ->
        b.rig.storage.disk = unfinished("mine")
        b.rig.load()
        val before = b.rig.state
        b.rig.flow.draftAdded()
        b.settle()
        assertEquals(before, b.rig.state)
        assertEquals(1, b.rig.storage.calls.count { it == "draft" })
    }
}
