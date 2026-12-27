package io.github.thyselfapp.screens

import io.github.thyselfapp.flow.BackupMessage
import io.github.thyselfapp.flow.BackupPage
import io.github.thyselfapp.flow.BackupState
import io.github.thyselfapp.flow.RestoreAdded
import io.github.thyselfapp.flow.RestoreNumbers
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.backup_failed
import io.github.thyselfapp.shared.resources.backup_newer
import io.github.thyselfapp.shared.resources.backup_not_empty
import io.github.thyselfapp.shared.resources.backup_saved
import io.github.thyselfapp.shared.resources.backup_too_big
import io.github.thyselfapp.shared.resources.cannot_open
import io.github.thyselfapp.shared.resources.damaged
import io.github.thyselfapp.shared.resources.newer
import io.github.thyselfapp.shared.resources.none_readable
import io.github.thyselfapp.shared.resources.restore_added_many
import io.github.thyselfapp.shared.resources.restore_added_one
import io.github.thyselfapp.shared.resources.restore_bad_many
import io.github.thyselfapp.shared.resources.restore_bad_one
import io.github.thyselfapp.shared.resources.restore_different_many
import io.github.thyselfapp.shared.resources.restore_different_one
import io.github.thyselfapp.shared.resources.restore_draft_stays
import io.github.thyselfapp.shared.resources.restore_failed
import io.github.thyselfapp.shared.resources.restore_full
import io.github.thyselfapp.shared.resources.restore_has_many
import io.github.thyselfapp.shared.resources.restore_has_one
import io.github.thyselfapp.shared.resources.restore_new_many
import io.github.thyselfapp.shared.resources.restore_new_none
import io.github.thyselfapp.shared.resources.restore_new_one
import io.github.thyselfapp.shared.resources.restore_no_picker
import io.github.thyselfapp.shared.resources.restore_not_backup
import io.github.thyselfapp.shared.resources.restore_too_big
import io.github.thyselfapp.shared.resources.restore_unreadable
import io.github.thyselfapp.shared.resources.restore_wrong
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which of the app's texts a backup page shows, by the tables in the spec. */
class BackupTextsTest {
    private val none = RestoreNumbers(0, 0, 0, 0, draftStays = false, draftFresh = false, allHere = false)

    private fun shown(message: BackupMessage) = BackupState(page = BackupPage.BACKUP, notice = message)

    @Test
    fun eachMessageHasItsOwnText() {
        val texts = mapOf(
            BackupMessage.DAMAGED to Res.string.damaged,
            BackupMessage.NEWER to Res.string.newer,
            BackupMessage.CANNOT_OPEN to Res.string.cannot_open,
            BackupMessage.NONE_READABLE to Res.string.none_readable,
            BackupMessage.TOO_BIG to Res.string.backup_too_big,
            BackupMessage.NOT_EMPTY to Res.string.backup_not_empty,
            BackupMessage.FAILED to Res.string.backup_failed,
            BackupMessage.SAVED to Res.string.backup_saved,
            BackupMessage.NO_PICKER to Res.string.restore_no_picker,
            BackupMessage.FILE_UNREADABLE to Res.string.restore_unreadable,
            BackupMessage.NOT_BACKUP to Res.string.restore_not_backup,
            BackupMessage.FILE_TOO_BIG to Res.string.restore_too_big,
            BackupMessage.FILE_NEWER to Res.string.backup_newer,
            BackupMessage.WRONG to Res.string.restore_wrong,
            BackupMessage.CANNOT_ADD to Res.string.restore_failed,
            BackupMessage.CANNOT_ADD_FULL to Res.string.restore_full,
        )
        assertEquals(BackupMessage.entries.toSet() - BackupMessage.ADDED, texts.keys)
        for ((message, text) in texts) assertEquals(listOf(Line(text)), shown(message).messageLines, message.name)
        assertEquals(emptyList(), BackupState(page = BackupPage.BACKUP).messageLines)
    }

    @Test
    fun onlyWhatCanWorkTheSecondTimeHasTryAgain() {
        val again = setOf(BackupMessage.CANNOT_OPEN, BackupMessage.CANNOT_ADD, BackupMessage.CANNOT_ADD_FULL)
        assertEquals(again, BackupMessage.entries.filter { shown(it).canTryAgain }.toSet())
    }

    @Test
    fun whatWasAddedIsToldWithWhatStillHolds() {
        fun lines(count: Int, different: Int, stays: Boolean) =
            BackupState(page = BackupPage.BACKUP, added = RestoreAdded(count, different, stays)).messageLines
        assertEquals(listOf(Line(Res.string.restore_added_one)), lines(1, 0, false))
        assertEquals(
            listOf(
                Line(Res.string.restore_added_many, 3),
                Line(Res.string.restore_different_one),
                Line(Res.string.restore_draft_stays),
            ),
            lines(3, 1, true),
        )
    }

    @Test
    fun eachGroupHasItsLineAlone() {
        val two = Line(Res.string.restore_has_many, 2)
        assertEquals(listOf(two), none.copy(total = 2).lines)
        assertEquals(listOf(two, Line(Res.string.restore_new_none)), none.copy(total = 2, allHere = true).lines)
        assertEquals(listOf(two, Line(Res.string.restore_new_one)), none.copy(total = 2, fresh = 1).lines)
        assertEquals(listOf(two, Line(Res.string.restore_new_many, 2)), none.copy(total = 2, fresh = 2).lines)
        assertEquals(
            listOf(two, Line(Res.string.restore_different_many, 2)),
            none.copy(total = 2, different = 2).lines,
        )
        assertEquals(listOf(two, Line(Res.string.restore_bad_one)), none.copy(total = 2, bad = 1).lines)
        assertEquals(listOf(two, Line(Res.string.restore_draft_stays)), none.copy(total = 2, draftStays = true).lines)
        assertEquals(listOf(Line(Res.string.restore_has_one)), none.copy(total = 1).lines)
    }

    @Test
    fun allTheGroupsTogetherAreInOneOrder() {
        assertEquals(
            listOf(
                Line(Res.string.restore_has_many, 9),
                Line(Res.string.restore_new_many, 3),
                Line(Res.string.restore_different_one),
                Line(Res.string.restore_bad_many, 2),
                Line(Res.string.restore_draft_stays),
            ),
            none.copy(total = 9, fresh = 3, different = 1, bad = 2, draftStays = true).lines,
        )
    }
}
