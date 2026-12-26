package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.HistoryEntry
import io.github.thyselfapp.storage.StorageException.Kind
import io.github.thyselfapp.storage.sortedForHistory
import kotlinx.datetime.Month

// None of these types' toString holds what the user wrote: the entries are IDs, dates and modes, and Session's
// toString is safe.

/** The pages. Closed, the start screen is showing. */
enum class HistoryPage { LIST, READING }

/** Where a tap was drawn: the page, and the session being read on it. Any other page and the tap does nothing. */
data class HistoryAt(val page: HistoryPage, val sessionId: String?)

/** The sessions of one month, newest first, as a heading and its rows. */
data class HistoryMonth(val year: Int, val month: Month, val rows: List<HistoryEntry>)

/** What is being waited for. While it is, only Back (from reading) does anything. */
enum class HistoryUnderway { READING, DELETING }

/** What went wrong on the page, until it's tried again or the page is left. */
enum class HistoryFailure { OPEN, DELETE }

/** What happened on the last tap's way, and goes with the next one. */
enum class HistoryNotice { GONE, DELETED }

/** The one thing to tell the user on a history page. It's worked out from the state, in this order. */
enum class HistoryMessage {
    DAMAGED,
    NEWER,
    CANNOT_DELETE,
    CANNOT_OPEN,
    READING_UNREADABLE,
    SESSION_GONE,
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
    val failed: HistoryFailure? = null,
    val notice: HistoryNotice? = null,
    /** SessionFlow's: DAMAGED or NEWER, whoever found it. */
    val file: Kind? = null,
) {
    val at get() = page?.let { HistoryAt(it, sessionId) }

    val idle get() = underway == null && !askDelete

    /** Something to read on the page, or to delete. */
    internal val loaded get() = session != null || unreadable

    val message: HistoryMessage?
        get() = when {
            page == null -> null
            file == Kind.DAMAGED -> HistoryMessage.DAMAGED
            file == Kind.NEWER -> HistoryMessage.NEWER
            failed == HistoryFailure.DELETE -> HistoryMessage.CANNOT_DELETE
            failed == HistoryFailure.OPEN || (page == HistoryPage.LIST && listFailed) -> HistoryMessage.CANNOT_OPEN
            unreadable -> HistoryMessage.READING_UNREADABLE
            notice == HistoryNotice.GONE -> HistoryMessage.SESSION_GONE
            notice == HistoryNotice.DELETED -> HistoryMessage.SESSION_DELETED
            else -> null
        }
}

/** What there is to tap on a history page, as far as a tap can change it. It has no words in it. See [layout]. */
data class HistoryLayout(val at: HistoryAt?, val loaded: Boolean, val asking: Boolean, val message: HistoryMessage?)

/** When this changes, something else can be under the finger, as with [FlowState.layout]. */
val HistoryState.layout get() = HistoryLayout(at, loaded, askDelete, message)

internal fun HistoryState.onList() = copy(
    page = HistoryPage.LIST,
    sessionId = null,
    session = null,
    unreadable = false,
    underway = null,
    askDelete = false,
    failed = null,
)

internal fun List<HistoryEntry>.inMonths() = sortedForHistory()
    .groupBy { it.date.year to it.date.month }
    .map { (key, rows) -> HistoryMonth(key.first, key.second, rows) }
