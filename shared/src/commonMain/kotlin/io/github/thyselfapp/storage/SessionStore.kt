package io.github.thyselfapp.storage

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.db.SqlDriver
import io.github.thyselfapp.db.SessionQueries
import io.github.thyselfapp.db.ThyselfDatabase
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.concurrent.Volatile
import kotlin.time.Instant
import io.github.thyselfapp.db.Session as Row

/** A finished session as the history lists it. Nothing the user wrote. */
sealed interface HistoryEntry {
    val id: String
    val startedAt: Instant
    val date: LocalDate

    data class Finished(
        override val id: String,
        override val startedAt: Instant,
        val offset: UtcOffset,
        val mode: Mode,
    ) : HistoryEntry {
        override val date get() = startedAt.toLocalDateTime(offset.asTimeZone()).date
        val time get() = startedAt.toLocalDateTime(offset.asTimeZone()).time
    }

    /** Its offset or mode can't be read. It's dated by its start in UTC. */
    data class Unreadable(override val id: String, override val startedAt: Instant) : HistoryEntry {
        override val date get() = startedAt.toLocalDateTime(UtcOffset.ZERO.asTimeZone()).date
    }
}

sealed interface Draft {
    data class Open(val session: Session) : Draft
    data class Unreadable(val id: String) : Draft
}

/** What an export gets: the sessions read, and the IDs of those that couldn't be. */
data class Export(val sessions: List<Session>, val unreadable: List<String>)

private const val PIECE = 256 * 1024L

/** The open database and what stops it. It's only used from the store's one-at-a-time dispatcher. */
internal class Connection(private val source: DatabaseSource) {
    private var driver: SqlDriver? = null
    private var queries: SessionQueries? = null

    // Set by the first DAMAGED or NEWER, and kept until the app restarts (or a setAside, for DAMAGED).
    @Volatile
    var stuck: Kind? = null

    /** Changes when the database in use stops being it, so that whoever is following it stops too. */
    val epoch = MutableStateFlow(0)

    /** Changes when the same file is opened again. Whoever is following it carries on with the new driver. */
    val reopened = MutableStateFlow(0)

    fun queries(): SessionQueries {
        stuck?.let { throw StorageException(it) }
        queries?.let { return it }
        val opened = source.open()
        driver = opened
        return ThyselfDatabase(opened).sessionQueries.also { queries = it }
    }

    /** An error from before [since] changed is about a database no longer in use, and says nothing about this one. */
    fun translate(e: Throwable, since: Int = epoch.value): StorageException {
        if (e is CancellationException || e is Error) throw e
        if (since != epoch.value) return StorageException(Kind.DAMAGED)
        val error = e as? StorageException ?: StorageException(source.classify(e))
        if (stuck == null && (error.kind == Kind.DAMAGED || error.kind == Kind.NEWER)) {
            stuck = error.kind
            epoch.update { it + 1 }
        }
        return error
    }

    /** The next call opens the file again. */
    fun reopen() {
        if (stuck != null || driver == null) return
        close()
        reopened.update { it + 1 }
    }

    private fun close() {
        runCatching { driver?.close() }
        driver = null
        queries = null
    }

    fun setAside() {
        if (stuck != Kind.DAMAGED) throw StorageException(Kind.OTHER)
        close()
        source.setAside()
        stuck = null
        epoch.update { it + 1 }
    }
}

/** The only way in or out of the database, on [io]. Calls run one at a time, and either finish or throw. */
class SessionStore internal constructor(source: DatabaseSource, io: CoroutineDispatcher) {
    private val connection = Connection(source)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val dispatcher = io.limitedParallelism(1)

    // Everything here is in one transaction. A failed rollback can replace the error that caused it
    // (SQLite rolls back by itself when the disk is full), so the first error is the one that's kept.
    // Android's driver then still thinks it's in that transaction: from then on nothing is one, and the history
    // isn't told of changes. So a transaction that couldn't be ended means a new driver.
    @Suppress("TooGenericExceptionCaught") // Whatever it is becomes a StorageException.
    internal suspend fun <T> inTransaction(body: SessionQueries.() -> T): T = withContext(dispatcher) {
        var first: Throwable? = null
        try {
            val q = connection.queries()
            q.transactionWithResult {
                try {
                    q.body()
                } catch (e: Throwable) {
                    first = e
                    throw e
                }
            }
        } catch (e: Throwable) {
            val error = runCatching { connection.translate(first ?: e) }
            if (e !== first) connection.reopen()
            throw error.getOrThrow()
        }
    }

    suspend fun start(session: Session) = inTransaction {
        if (session.finishedAt != null || selectRow(session.id).executeAsOneOrNull() != null) {
            throw StorageException(Kind.OTHER)
        }
        if (draftId().executeAsOneOrNull() != null) throw StorageException(Kind.DRAFT_EXISTS)
        insertSession(session.toRow())
    }

    /** Only rewrites a row that's there and unfinished. Finishing is a save of the finished session. */
    suspend fun save(session: Session) = inTransaction {
        val changed = updateDraft(session.finishedAt?.toEpochMilliseconds(), encodeNotes(session.notes), session.id)
        if (changed.value == 0L) throw StorageException(Kind.GONE)
    }

    suspend fun delete(id: String) = inTransaction { deleteSession(id) }

    suspend fun draft(): Draft? = inTransaction {
        val id = draftId().executeAsOneOrNull() ?: return@inTransaction null
        try {
            Draft.Open(read(id) ?: throw StorageException(Kind.OTHER))
        } catch (e: StorageException) {
            if (e.kind != Kind.UNREADABLE) throw e
            Draft.Unreadable(id)
        }
    }

    /** Null if there's none. */
    suspend fun session(id: String): Session? = inTransaction { read(id) }

    /** Newest first. Ends with an error if any call finds the file damaged; collecting it again starts it over. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun history(): Flow<List<HistoryEntry>> = flow {
        // Read together on the dispatcher, so that the epoch is this database's and not the one before.
        val epoch = inStore {
            connection.queries()
            connection.epoch.value
        }
        val entries = connection.reopened.flatMapLatest { entries(epoch, it) }
        val stopped = connection.epoch.filter { it != epoch }
            .map<Int, List<HistoryEntry>> { throw StorageException(Kind.DAMAGED) }
        emitAll(merge(entries, stopped).catch { e -> throw withContext(dispatcher) { connection.translate(e, epoch) } })
    }

    // Until the file is opened again. An error from the closed driver says nothing about the new one.
    private fun entries(epoch: Int, reopened: Int) = flow {
        // In another epoch it's another file, and history() is about to end.
        val q = inStore { if (connection.epoch.value == epoch) connection.queries() else null } ?: return@flow
        emitAll(q.finishedHeaders(::entry).asFlow().mapToList(dispatcher).map { it.sortedForHistory() })
    }.catch { e -> if (connection.reopened.value == reopened) throw e }

    /**
     * Sessions that started on those dates, by their own offsets. One that can't be read is reported only if the
     * history lists it on those dates (by its start in UTC), so that a count from the list matches.
     */
    suspend fun finishedBetween(from: LocalDate, to: LocalDate): Export =
        inTransaction { finished { it.date in from..to } }

    /** After DAMAGED only, and only the user may choose it. Renames the file and starts a new database. */
    suspend fun setAside() = inStore { connection.setAside() }

    @Suppress("TooGenericExceptionCaught") // Whatever it is becomes a StorageException.
    private suspend fun <T> inStore(body: () -> T): T = withContext(dispatcher) {
        try {
            body()
        } catch (e: Throwable) {
            throw connection.translate(e)
        }
    }
}

internal fun Session.toRow() = Row(
    id,
    startedAt.toEpochMilliseconds(),
    offset.totalSeconds.toLong(),
    mode.word(),
    finishedAt?.toEpochMilliseconds(),
    encodeNotes(notes),
)

/** The finished sessions whose entry in the history is [wanted], newest first. */
internal fun SessionQueries.finished(wanted: (HistoryEntry) -> Boolean): Export {
    val sessions = mutableListOf<Session>()
    val unreadable = mutableListOf<String>()
    for (entry in finishedHeaders(::entry).executeAsList().sortedForHistory().filter(wanted)) {
        if (entry is HistoryEntry.Unreadable) {
            unreadable += entry.id
        } else {
            try {
                sessions += read(entry.id) ?: throw StorageException(Kind.OTHER)
            } catch (e: StorageException) {
                if (e.kind != Kind.UNREADABLE) throw e
                unreadable += entry.id
            }
        }
    }
    return Export(sessions, unreadable)
}

// In pieces, in the caller's transaction, because Android refuses a row over about 2 MB.
internal fun SessionQueries.read(id: String): Session? {
    val row = selectRow(id).executeAsOneOrNull() ?: return null
    val text = StringBuilder()
    var from = 0L
    while (from < row.notesLength) {
        text.append(notesPiece(from.toString(), PIECE.toString(), id).executeAsOne())
        from += PIECE
    }
    return toSession(row, text.toString())
}

@Suppress("TooGenericExceptionCaught") // An impossible offset or mode is any of several exceptions.
private fun entry(id: String, startedAtMillis: Long, offsetSeconds: Long, mode: String): HistoryEntry = try {
    val (start, offset) = decodeStart(startedAtMillis, offsetSeconds)
    HistoryEntry.Finished(id, start, offset, decodeMode(mode) ?: error("Unknown mode"))
} catch (_: Exception) {
    HistoryEntry.Unreadable(id, Instant.fromEpochMilliseconds(startedAtMillis))
}

internal fun List<HistoryEntry>.sortedForHistory() =
    sortedWith(compareByDescending<HistoryEntry> { it.date }.thenByDescending { it.startedAt })
