package io.github.thyselfapp.storage

import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.finish
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Instant

sealed interface SaveStatus {
    data object Saved : SaveStatus
    data object Saving : SaveStatus
    data class Failed(val kind: Kind) : SaveStatus

    /** The session was finished or discarded. Nothing more is written. */
    data object Closed : SaveStatus
}

/** The two things a [DraftSaver] needs of the store, so that tests can make them fail. */
internal interface DraftStorage {
    suspend fun save(session: Session)

    suspend fun delete(id: String)
}

private data class Pending(val session: Session, val rev: Long, val queued: Boolean, val closed: Boolean)

/**
 * Saves one open session, so that a screen needn't wait for each keystroke. Make a new one for each session started or
 * picked up again. Everything runs in [scope], which must outlive the screens: leaving one never cancels a write, a
 * finish or a discard, only the waiting for it. Writes are one at a time, in order, under one [Mutex]. [status] only
 * changes inside it, so it can't be overtaken.
 */
class DraftSaver internal constructor(
    private val storage: DraftStorage,
    session: Session,
    private val scope: CoroutineScope,
) {
    constructor(store: SessionStore, session: Session, scope: CoroutineScope) : this(
        object : DraftStorage {
            override suspend fun save(session: Session) {
                store.save(session)
            }

            override suspend fun delete(id: String) {
                store.delete(id)
            }
        },
        session,
        scope,
    )

    init {
        require(session.finishedAt == null) { "A finished session can't be open" }
    }

    private val id = session.id
    private val io = Mutex()

    // The newest version, which any thread may replace. rev counts them. saved (only in io) is the last on disk.
    private val pending = MutableStateFlow(Pending(session, rev = 0, queued = false, closed = false))
    private var saved = 0L
    private val mutableStatus = MutableStateFlow<SaveStatus>(SaveStatus.Saved)
    val status: StateFlow<SaveStatus> = mutableStatus.asStateFlow()

    /**
     * Returns at once. The newest version is written when the last write is done; changes in between are skipped.
     * Ignored once [SaveStatus.Closed]. A session with another ID, or a finished one, is a programming error and is
     * rejected with [IllegalArgumentException] rather than saved over this one or dropped silently.
     */
    fun change(session: Session) {
        if (pending.value.closed) return
        require(session.id == id && session.finishedAt == null) { "Not this saver's unfinished session" }
        schedule { Pending(session, it.rev + 1, queued = true, closed = false) }
    }

    /** Tries again to write the newest version, after [SaveStatus.Failed]. */
    fun retry() = schedule { it.copy(queued = true) }

    private fun schedule(next: (Pending) -> Pending) {
        val before = pending.getAndUpdate { if (it.closed) it else next(it) }
        if (!before.closed && !before.queued) scope.launch { flush() }
    }

    private suspend fun flush() = io.withLock { writeNewest() }

    // Only inside io.
    private suspend fun writeNewest() {
        val p = pending.updateAndGet { it.copy(queued = false) }
        if (p.closed) return
        if (p.rev != saved) {
            mutableStatus.value = SaveStatus.Saving
            try {
                attempt { storage.save(p.session) }
                saved = p.rev
            } catch (_: StorageException) {
                return // Failed(kind) is set, and the version stays in memory.
            }
        }
        // A newer version has a write queued already, so the status stays Saving for it.
        if (pending.value.rev == saved) mutableStatus.value = SaveStatus.Saved
    }

    /**
     * Saves the newest version as finished and returns once it's on disk, then closes. It runs to the end in the scope
     * even if the caller is cancelled. If it fails it throws, and the session stays open with the newest version
     * in memory. A change that arrives while it's writing isn't in the finished session, and is dropped if it works.
     */
    suspend fun finish(at: Instant) = close { storage.save(it.session.finish(at)) }

    /** Deletes the session, with the same guarantees as [finish]. */
    suspend fun discard() = close { storage.delete(id) }

    // The first of finish and discard to work closes it. The others find it closed and do nothing.
    private suspend fun close(work: suspend (Pending) -> Unit) {
        // The failure is a value: an exception out of async would cancel a scope with no supervisor.
        val failure = scope.async {
            try {
                io.withLock {
                    val p = pending.value
                    if (!p.closed) {
                        attempt { work(p) }
                        pending.update { it.copy(closed = true) }
                        mutableStatus.value = SaveStatus.Closed
                    }
                }
                null
            } catch (e: StorageException) {
                e
            }
        }.await()
        if (failure != null) throw failure
    }

    // Whatever goes wrong becomes Failed and a StorageException, so the status is never left at Saving.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun attempt(work: suspend () -> Unit) {
        try {
            work()
        } catch (e: Throwable) {
            val error = e as? StorageException ?: StorageException(Kind.OTHER)
            mutableStatus.value = SaveStatus.Failed(error.kind)
            if (e is CancellationException) throw e
            throw error
        }
    }
}
