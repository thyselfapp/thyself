package io.github.thyselfapp.screens

import androidx.compose.runtime.Composable
import io.github.thyselfapp.flow.BackupMessage
import io.github.thyselfapp.flow.BackupPage
import io.github.thyselfapp.flow.BackupState
import io.github.thyselfapp.flow.PassphraseProblem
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
import io.github.thyselfapp.shared.resources.passphrase_checking
import io.github.thyselfapp.shared.resources.passphrase_differs
import io.github.thyselfapp.shared.resources.passphrase_easy
import io.github.thyselfapp.shared.resources.passphrase_unchecked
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
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Null for the one that's made of several: what was added. */
private val BackupMessage.words: StringResource?
    get() = when (this) {
        BackupMessage.DAMAGED -> Res.string.damaged
        BackupMessage.NEWER -> Res.string.newer
        BackupMessage.CANNOT_OPEN -> Res.string.cannot_open
        BackupMessage.NONE_READABLE -> Res.string.none_readable
        BackupMessage.TOO_BIG -> Res.string.backup_too_big
        BackupMessage.NOT_EMPTY -> Res.string.backup_not_empty
        BackupMessage.FAILED -> Res.string.backup_failed
        BackupMessage.SAVED -> Res.string.backup_saved
        BackupMessage.NO_PICKER -> Res.string.restore_no_picker
        BackupMessage.FILE_UNREADABLE -> Res.string.restore_unreadable
        BackupMessage.NOT_BACKUP -> Res.string.restore_not_backup
        BackupMessage.FILE_TOO_BIG -> Res.string.restore_too_big
        BackupMessage.FILE_NEWER -> Res.string.backup_newer
        BackupMessage.WRONG -> Res.string.restore_wrong
        BackupMessage.CANNOT_ADD -> Res.string.restore_failed
        BackupMessage.CANNOT_ADD_FULL -> Res.string.restore_full
        BackupMessage.ADDED -> null
    }

/** As the table in the spec has it. While saving it takes the passphrase from the fields, so not with nothing there. */
internal val BackupState.canTryAgain
    get() = when (message) {
        BackupMessage.CANNOT_OPEN -> page != BackupPage.SAVING || strength != null
        BackupMessage.CANNOT_ADD, BackupMessage.CANNOT_ADD_FULL -> true
        else -> false
    }

/** One of the app's texts, with the number in it if it has one. */
internal data class Line(val words: StringResource, val count: Int? = null)

@Composable
internal fun Line.text() = if (count == null) stringResource(words) else stringResource(words, count)

private fun counted(count: Int, one: StringResource, many: StringResource) =
    if (count == 1) Line(one) else Line(many, count)

private fun different(count: Int) =
    if (count == 0) null else counted(count, Res.string.restore_different_one, Res.string.restore_different_many)

private fun draftStays(stays: Boolean) = if (stays) Line(Res.string.restore_draft_stays) else null

/** What the page's message is made of. */
internal val BackupState.messageLines: List<Line>
    get() {
        message?.words?.let { return listOf(Line(it)) }
        val added = added ?: return emptyList()
        return listOfNotNull(
            counted(added.count, Res.string.restore_added_one, Res.string.restore_added_many),
            different(added.different),
            draftStays(added.draftStays),
        )
    }

/** What's in the backup, a line for each thing that holds. */
internal val RestoreNumbers.lines: List<Line>
    get() = listOfNotNull(
        counted(total, Res.string.restore_has_one, Res.string.restore_has_many),
        when {
            allHere -> Line(Res.string.restore_new_none)
            fresh == 0 -> null
            else -> counted(fresh, Res.string.restore_new_one, Res.string.restore_new_many)
        },
        different(different),
        if (bad == 0) null else counted(bad, Res.string.restore_bad_one, Res.string.restore_bad_many),
        draftStays(draftStays),
    )

internal val PassphraseProblem.words
    get() = when (this) {
        PassphraseProblem.CHECKING -> Res.string.passphrase_checking
        PassphraseProblem.UNCHECKED -> Res.string.passphrase_unchecked
        PassphraseProblem.EASY -> Res.string.passphrase_easy
        PassphraseProblem.DIFFERS -> Res.string.passphrase_differs
    }
