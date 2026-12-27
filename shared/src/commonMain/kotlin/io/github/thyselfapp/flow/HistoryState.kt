package io.github.thyselfapp.flow

import io.github.thyselfapp.export.Days
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.HistoryEntry
import io.github.thyselfapp.storage.StorageException.Kind
import io.github.thyselfapp.storage.sortedForHistory
import kotlinx.datetime.Month

// None of these types' toString holds what the user wrote: the entries are IDs, dates and modes, and Session's
// toString is safe.

/** The pages. Closed, the start screen is showing. */
enum class HistoryPage { LIST, READING, SEVERAL, UNFINISHED }

/** Where a tap was drawn: the page, its session, and the choice of days. If any has changed the tap does nothing. */
data class HistoryAt(
    val page: HistoryPage,
    val sessionId: String?,
    val choice: DaysChoice? = null,
    val days: Days? = null,
)

/** The sessions of one month, newest first, as a heading and its rows. */
data class HistoryMonth(val year: Int, val month: Month, val rows: List<HistoryEntry>)

/** What is being waited for. While it is, only Back does anything, and not once words or a delete are on their way. */
enum class HistoryUnderway { READING, DELETING, BUILDING, SENDING }

enum class Sending { SHARE, COPY }

/** The question before sending without the [count] sessions that can't be read. */
data class LeaveOut(val count: Int, val sending: Sending)

/** What went wrong on the page, until it's tried again or the page is left. */
enum class HistoryFailure { OPEN, DELETE }

/** What happened on the last tap's way, and goes with the next one. */
enum class HistoryNotice {
    GONE,
    DELETED,
    CACHE_FULL,
    CANNOT_SHARE,
    CANNOT_COPY,
    COPY_TOO_LONG,
    NONE_READABLE,
    COPIED_OLDER,
}

/** The one thing to tell the user on a history page. It's worked out from the state, in this order. */
enum class HistoryMessage {
    DAMAGED,
    NEWER,
    CANNOT_DELETE,
    CANNOT_OPEN,
    READING_UNREADABLE,
    SESSION_GONE,
    CACHE_FULL,
    CANNOT_SHARE,
    CANNOT_COPY,
    COPY_TOO_LONG,
    NONE_READABLE,
    COPIED_OLDER,
    SESSION_DELETED,
}

/** Everything a history screen draws. [session] is the only writing held: it's dropped when the page is left. */
data class HistoryState(
    val page: HistoryPage? = null,
    /** Null until the list has been read. */
    val months: List<HistoryMonth>? = null,
    /** The list ended with an error, and isn't followed until tried again, a new file or the start screen. */
    val listFailed: Boolean = false,
    val sessionId: String? = null,
    val session: Session? = null,
    /** The session being read can't be read, but can be deleted. */
    val unreadable: Boolean = false,
    val underway: HistoryUnderway? = null,
    /** The question before a delete is open. */
    val askDelete: Boolean = false,
    val leaveOut: LeaveOut? = null,
    /** On the page for sharing several. */
    val choice: DaysChoice? = null,
    /** What the choice covers, or null if no session is in it. */
    val days: Days? = null,
    val failed: HistoryFailure? = null,
    val notice: HistoryNotice? = null,
    /** SessionFlow's: DAMAGED or NEWER, whoever found it. */
    val file: Kind? = null,
    /** Counts what was begun, so that something cancelled and finished late isn't taken for a newer one. */
    internal val turn: Int = 0,
) {
    val at get() = page?.let { HistoryAt(it, sessionId, choice, days) }

    val idle get() = underway == null && !askDelete && leaveOut == null

    /** There's a finished session, readable or not. */
    val hasSessions get() = !months.isNullOrEmpty()

    /** It's known that there's none. Not so while the list hasn't been read, or couldn't be. */
    val hasNone get() = !listFailed && months?.isEmpty() == true

    internal val entries get() = months.orEmpty().flatMap { it.rows }

    /** The dates to pick From and To from, newest first. */
    val dates get() = entries.map { it.date }.distinct()

    /** Something to read on the page, or to delete. */
    internal val loaded get() = session != null || unreadable

    val message: HistoryMessage?
        get() = when {
            page == null -> null
            file == Kind.DAMAGED -> HistoryMessage.DAMAGED
            file == Kind.NEWER -> HistoryMessage.NEWER
            failed == HistoryFailure.DELETE -> HistoryMessage.CANNOT_DELETE
            failed == HistoryFailure.OPEN || (listFailed && page in listPages) -> HistoryMessage.CANNOT_OPEN
            unreadable -> HistoryMessage.READING_UNREADABLE
            else -> notice?.message
        }
}

// The pages that show the list, or count from it.
private val listPages = setOf(HistoryPage.LIST, HistoryPage.SEVERAL)

private val HistoryNotice.message
    get() = when (this) {
        HistoryNotice.GONE -> HistoryMessage.SESSION_GONE
        HistoryNotice.DELETED -> HistoryMessage.SESSION_DELETED
        HistoryNotice.CACHE_FULL -> HistoryMessage.CACHE_FULL
        HistoryNotice.CANNOT_SHARE -> HistoryMessage.CANNOT_SHARE
        HistoryNotice.CANNOT_COPY -> HistoryMessage.CANNOT_COPY
        HistoryNotice.COPY_TOO_LONG -> HistoryMessage.COPY_TOO_LONG
        HistoryNotice.NONE_READABLE -> HistoryMessage.NONE_READABLE
        HistoryNotice.COPIED_OLDER -> HistoryMessage.COPIED_OLDER
    }

/** What there is to tap on a history page, as far as a tap can change it. It has no words in it. See [layout]. */
data class HistoryLayout(
    val at: HistoryAt?,
    val loaded: Boolean,
    val askDelete: Boolean,
    val leaveOut: LeaveOut?,
    val message: HistoryMessage?,
)

/** When this changes, something else can be under the finger, as with [FlowState.layout]. */
val HistoryState.layout get() = HistoryLayout(at, loaded, askDelete, leaveOut, message)

internal fun HistoryState.onList() = copy(
    page = HistoryPage.LIST,
    sessionId = null,
    session = null,
    unreadable = false,
    underway = null,
    askDelete = false,
    leaveOut = null,
    choice = null,
    days = null,
    failed = null,
)

internal fun HistoryState.closed() = onList().copy(page = null)

internal fun HistoryState.begun(what: HistoryUnderway) =
    copy(underway = what, askDelete = false, leaveOut = null, failed = null, turn = turn + 1)

internal fun List<HistoryEntry>.inMonths() = sortedForHistory()
    .groupBy { it.date.year to it.date.month }
    .map { (key, rows) -> HistoryMonth(key.first, key.second, rows) }
