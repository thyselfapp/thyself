package io.github.thyselfapp.flow

import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/** Each page, Back, and taps that come late. */
class BackupPagesTest {
    @Test
    fun itOpensOnlyFromAStartScreenThatKnowsWhatItHas() = backupTest { b ->
        b.flow.show()
        assertNull(b.state.page)
        b.rig.storage.fail("draft", Kind.OTHER)
        b.showBackup()
        assertNull(b.state.page)
        b.rig.storage.fail("draft", null)
        b.showBackup()
        assertEquals(BackupPage.BACKUP, b.state.page)
    }

    @Test
    fun itDoesntOpenOverASessionOrADamagedDatabase() = backupTest { b ->
        b.rig.begin()
        b.flow.show()
        assertNull(b.state.page)
        b.rig.flow.back(b.rig.w.at)
        b.rig.settle()
        b.rig.flow.fileFailed(Kind.DAMAGED)
        b.flow.show()
        assertNull(b.state.page)
    }

    @Test
    fun backGoesAPageAtATime() = backupTest { b ->
        b.showSaving()
        b.flow.back(b.at)
        assertEquals(BackupPage.BACKUP, b.state.page)
        b.pick(backupOf(stored("a")))
        assertEquals(BackupPage.OPENING, b.state.page)
        b.flow.back(b.at)
        assertEquals(BackupPage.BACKUP, b.state.page)
        assertNull(b.state.holding)
        b.pick(backupOf(stored("a")))
        b.open()
        assertEquals(BackupPage.RESTORING, b.state.page)
        b.flow.back(b.at)
        assertEquals(BackupPage.BACKUP, b.state.page)
        assertNull(b.state.holding)
        b.flow.back(b.at)
        assertNull(b.state.page)
    }

    @Test
    fun aTapDrawnForAnEarlierVisitDoesNothing() = backupTest { b ->
        b.showSaving()
        val late = b.at
        b.flow.back(late)
        b.flow.back(late)
        assertEquals(BackupPage.BACKUP, b.state.page)
        b.flow.showSaving(b.at)
        val now = b.state
        assertNotEquals(late, b.at)
        b.flow.passphraseTyped(late, HARD, HARD)
        b.flow.save(late, HARD, HARD, b.files)
        b.flow.back(late)
        b.settle()
        assertEquals(now, b.state)
    }

    @Test
    fun aDamagedDatabaseIsToldAndLeavesOnlyBack() = backupTest { b ->
        b.showSaving(stored("a"))
        b.type()
        b.rig.flow.fileFailed(Kind.DAMAGED)
        b.settle()
        assertEquals(BackupMessage.DAMAGED, b.state.message)
        assertEquals(false, b.state.canSave)
        b.save()
        assertEquals(emptyList(), b.storage.calls)
        b.flow.back(b.at)
        b.flow.showSaving(b.at)
        b.flow.restore(b.at, b.files)
        b.settle()
        assertEquals(emptyList(), b.files.calls)
        b.flow.back(b.at)
        assertNull(b.state.page)
    }

    @Test
    fun aNewerDatabaseIsToldToo() = backupTest { b ->
        b.showBackup()
        b.rig.flow.fileFailed(Kind.NEWER)
        b.settle()
        assertEquals(BackupMessage.NEWER, b.state.message)
        assertEquals(false, b.state.usable)
    }

    @Test
    fun backStopsTheWorkItselfAndNotOnlyItsAnswer() = backupTest { b ->
        b.showSaving(stored("a"))
        b.type()
        b.storage.hold("allFinished")
        b.save()
        b.flow.back(b.at)
        b.storage.release("allFinished")
        b.settle()
        assertEquals(0, b.cipher.keys)
    }

    @Test
    fun backCancelsReadingAFileAndComparing() = backupTest { b ->
        b.showBackup()
        b.pick(backupOf(stored("a")).apply { hold("read") })
        assertEquals(BackupUnderway.READING, b.state.underway)
        b.flow.back(b.at)
        assertNull(b.state.page)
        b.flow.show()
        b.pick(backupOf(stored("a")))
        b.storage.hold("compare")
        b.open()
        assertEquals(BackupUnderway.COMPARING, b.state.underway)
        b.flow.back(b.at)
        b.storage.release("compare")
        b.settle()
        assertEquals(BackupPage.BACKUP, b.state.page)
        assertNull(b.state.numbers)
        assertNull(b.state.holding)
    }

    @Test
    fun theLayoutChangesWithThePageTheQuestionAndTheMessage() = backupTest { b ->
        b.showSaving(stored("a"))
        val typing = b.state.layout
        b.type()
        assertEquals(typing, b.state.layout)
        b.storage.unreadable += "x"
        b.save()
        val asked = b.state.layout
        assertNotEquals(typing, asked)
        b.flow.back(b.at)
        assertEquals(typing, b.state.layout)
        b.storage.fail("allFinished", Kind.OTHER)
        b.save()
        assertNotEquals(typing, b.state.layout)
    }
}
