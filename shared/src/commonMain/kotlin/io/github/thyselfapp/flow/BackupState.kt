package io.github.thyselfapp.flow

import io.github.thyselfapp.backup.BackupFile
import io.github.thyselfapp.backup.OpenedBackup
import io.github.thyselfapp.storage.Comparison
import io.github.thyselfapp.storage.Presence
import io.github.thyselfapp.storage.StorageException.Kind

// None of these types' toString holds what the user wrote or a passphrase.

/** The pages. Closed, the start screen is showing. */
enum class BackupPage {
    /** What a backup is, and the two ways on. */
    BACKUP,

    /** The passphrase for a new backup. */
    SAVING,

    /** The passphrase of the file picked. */
    OPENING,

    /** What's in it, and adding that. */
    RESTORING,
}

/** Where a tap was drawn. [visit] is another one each time a page is gone to. */
data class BackupAt(val page: BackupPage, val visit: Int)

/** What is being waited for. While it is, only Back does anything, and nothing does while WRITING or ADDING. */
enum class BackupUnderway {
    ENCRYPTING,
    CHOOSING_NEW,
    WRITING,
    CHOOSING_EXISTING,
    READING,
    DECRYPTING,
    COMPARING,
    ADDING,
}

/** What the check says of the passphrase typed. */
enum class Strength { CHECKING, UNCHECKED, EASY, HARD }

/** What's still wrong with the passphrase typed for a new backup. */
enum class PassphraseProblem { CHECKING, UNCHECKED, EASY, DIFFERS }

/** The sessions in a backup, each of which is counted once in [fresh], [different], [bad], here, or as staying. */
data class RestoreNumbers(
    val total: Int,
    /** Those that would be added. */
    val fresh: Int,
    /** Those on the phone too, and not the same there. */
    val different: Int,
    val bad: Int,
    /** The unfinished one can't be added, because there's one here. */
    val draftStays: Boolean,
    /** The unfinished one is among those that would be added. */
    val draftFresh: Boolean,
    /** Every one is on the phone, and the same. */
    val allHere: Boolean,
)

/** What was added, and what still holds of the rest. */
data class RestoreAdded(val count: Int, val different: Int, val draftStays: Boolean)

/** The one thing to tell the user on a backup page. */
enum class BackupMessage {
    DAMAGED,
    NEWER,
    CANNOT_OPEN,
    NONE_READABLE,
    TOO_BIG,
    NOT_EMPTY,
    FAILED,
    SAVED,
    NO_PICKER,
    FILE_UNREADABLE,
    NOT_BACKUP,
    FILE_TOO_BIG,
    FILE_NEWER,
    WRONG,
    CANNOT_ADD,
    CANNOT_ADD_FULL,
    ADDED,
}

/** What's kept between two steps, and dropped when the page is left. Not data classes: what's in them isn't said. */
sealed interface Holding {
    /** A backup to be written, already encrypted. */
    class Encrypted(val bytes: ByteArray) : Holding

    class Picked(val file: BackupFile.Locked) : Holding

    class Opened(val backup: OpenedBackup) : Holding
}

/** Everything a backup page draws, but for what's typed, which only its fields have. */
data class BackupState(
    val page: BackupPage? = null,
    val underway: BackupUnderway? = null,
    /** The question before a backup without this many sessions, which can't be read. */
    val leaveOut: Int? = null,
    /** Null while nothing is typed. */
    val strength: Strength? = null,
    /** The two passphrases aren't the same. */
    val differs: Boolean = false,
    /** Each time this changes, the fields for the passphrase are to be emptied. */
    val emptied: Int = 0,
    /** On the page for restoring, once they've been worked out. */
    val numbers: RestoreNumbers? = null,
    /** With [BackupMessage.ADDED]. */
    val added: RestoreAdded? = null,
    /** SessionFlow's: DAMAGED or NEWER, whoever found it. */
    val file: Kind? = null,
    internal val notice: BackupMessage? = null,
    internal val holding: Holding? = null,
    internal val visit: Int = 0,
    /** Counts what was begun, so that something cancelled and finished late isn't taken for a newer one. */
    internal val turn: Int = 0,
    /** Counts what was typed, so that an answer about an older text is dropped. */
    internal val typed: Int = 0,
) {
    val at get() = page?.let { BackupAt(it, visit) }

    /** Nothing is being waited for and no question is open. */
    val idle get() = underway == null && leaveOut == null

    /** Something can be begun: a damaged or newer database can't be used. */
    val usable get() = idle && file == null

    val problem: PassphraseProblem?
        get() = when (strength) {
            null -> null
            Strength.CHECKING -> PassphraseProblem.CHECKING
            Strength.UNCHECKED -> PassphraseProblem.UNCHECKED
            Strength.EASY -> PassphraseProblem.EASY
            Strength.HARD -> PassphraseProblem.DIFFERS.takeIf { differs }
        }

    /** The passphrase will do, and nothing is in the way. */
    val canSave get() = page == BackupPage.SAVING && usable && strength == Strength.HARD && !differs

    val canAdd get() = page == BackupPage.RESTORING && usable && (numbers?.fresh ?: 0) > 0

    val message: BackupMessage?
        get() = when {
            page == null -> null
            file == Kind.DAMAGED -> BackupMessage.DAMAGED
            file == Kind.NEWER -> BackupMessage.NEWER
            else -> notice
        }
}

/** What there is to tap on a backup page, as far as a tap can change it. */
data class BackupLayout(
    val at: BackupAt?,
    val leaveOut: Int?,
    val message: BackupMessage?,
    val numbers: RestoreNumbers?,
)

/** When this changes, something else can be under the finger, as with [FlowState.layout]. */
val BackupState.layout get() = BackupLayout(at, leaveOut, message, numbers)

/** Goes to [page], or closes them. What was held, typed and asked on the last one is gone. */
internal fun BackupState.on(page: BackupPage?, notice: BackupMessage? = null) = withoutTyped().copy(
    page = page,
    visit = visit + 1,
    underway = null,
    leaveOut = null,
    numbers = null,
    added = null,
    notice = notice,
    holding = null,
)

internal fun BackupState.withoutTyped() =
    copy(strength = null, differs = false, emptied = emptied + 1, typed = typed + 1)

internal fun BackupState.begun(what: BackupUnderway) =
    copy(underway = what, turn = turn + 1, leaveOut = null, added = null, notice = null)

/** While saving, Try again takes the passphrase from the fields, so with nothing in them it goes. */
internal fun BackupState.withoutTryAgain() = if (notice == BackupMessage.CANNOT_OPEN) copy(notice = null) else this

/** Ends what was under way, on the same page. */
internal fun BackupState.ended(notice: BackupMessage? = null) = copy(underway = null, notice = notice)

/** [holds] is whether SessionFlow has an unfinished session, which may not be in the database yet. */
internal fun OpenedBackup.numbers(comparison: Comparison, holds: Boolean): RestoreNumbers {
    val by = sessions.groupBy { comparison.presence.getValue(it.id) }
    val absent = by[Presence.ABSENT].orEmpty()
    val draft = absent.any { it.finishedAt == null }
    val stays = draft && (holds || comparison.hasUnfinished)
    val total = sessions.size + bad
    return RestoreNumbers(
        total = total,
        fresh = absent.size - if (stays) 1 else 0,
        different = by[Presence.DIFFERENT].orEmpty().size,
        bad = bad,
        draftStays = stays,
        draftFresh = draft && !stays,
        allHere = total > 0 && by[Presence.SAME].orEmpty().size == total,
    )
}

/** What to say once [ids] were added. The unfinished one also stays if one was begun here since the numbers. */
internal fun RestoreNumbers.added(from: OpenedBackup, ids: Set<String>): RestoreAdded {
    val draft = from.sessions.firstOrNull { it.finishedAt == null }?.id
    return RestoreAdded(ids.size, different, draftStays || (draftFresh && draft !in ids))
}
