package io.github.thyselfapp.storage

import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.finish
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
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

/** Everything a saver knows, changed in one step, so that the status can't lag behind a change. */
private data class State(
    /** The newest version, and how many there have been. */
    val session: Session,
    val rev: Long = 0,
    /** Which of them is on disk. */
    val saved: Long = 0,
    /** A write is waiting to start, or running. */
    val queued: Boolean = false,
    val writing: Boolean = false,
    /** Why the last write, finish or discard failed. */
    val failed: Kind? = null,
    val closed: Boolean = false,
) {
    val status
        get() = when {
            closed -> SaveStatus.Closed
            queued || writing -> SaveStatus.Saving
            failed != null -> SaveStatus.Failed(failed)
            else -> SaveStatus.Saved
        }
}

/** [State.status] as a flow with no copy of its own that could be out of date. */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class StatusFlow(private val state: StateFlow<State>) : StateFlow<SaveStatus> {
    override val value get() = state.value.status
    override val replayCache get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<SaveStatus>): Nothing {
        state.map { it.status }.distinctUntilChanged().collect(collector)
        awaitCancellation()
    }
}

/**
 * Saves one open session, so that a screen needn't wait for each keystroke. Make a new one for each session started or
 * picked up again. Everything runs in [scope], which must outlive the screens: leaving one never cancels a write, a
 * finish or a discard, only the waiting for it. Writes are one at a time, in order, under one [Mutex].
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

    private val state = MutableStateFlow(State(session))

    /** [SaveStatus.Saving] from the moment something changes until it's on disk or has failed. */
    val status: StateFlow<SaveStatus> = StatusFlow(state)

    /**
     * Returns at once. The newest version is written when the last write is done; changes in between are skipped.
     * Ignored once [SaveStatus.Closed]. A session with another ID, or a finished one, is a programming error and is
     * rejected with [IllegalArgumentException] rather than saved over this one or dropped silently.
     */
    fun change(session: Session) {
        if (state.value.closed) return
        require(session.id == id && session.finishedAt == null) { "Not this saver's unfinished session" }
        schedule { it.copy(session = session, rev = it.rev + 1, queued = true) }
    }

    /** Tries again to write the newest version, after [SaveStatus.Failed]. */
    fun retry() = schedule { it.copy(queued = true) }

    private fun schedule(next: (State) -> State) {
        val before = state.getAndUpdate { if (it.closed) it else next(it) }
        if (!before.closed && !before.queued) scope.launch { flush() }
    }

    private suspend fun flush() = io.withLock {
        val s = state.updateAndGet { it.copy(queued = false, writing = !it.closed) }
        if (s.closed) return@withLock
        try {
            if (s.rev != s.saved) attempt { storage.save(s.session) }
            state.update { it.copy(saved = s.rev, writing = false, failed = null) }
        } catch (_: StorageException) {
            // The status says so, and the version stays in memory.
        }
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
    private suspend fun close(work: suspend (State) -> Unit) {
        // The failure is a value: an exception out of async would cancel a scope with no supervisor.
        val failure = scope.async {
            try {
                io.withLock {
                    val s = state.updateAndGet { it.copy(writing = !it.closed) }
                    if (!s.closed) {
                        attempt { work(s) }
                        state.update { it.copy(writing = false, closed = true) }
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
            state.update { it.copy(writing = false, failed = error.kind) }
            if (e is CancellationException) throw e
            throw error
        }
    }
}
