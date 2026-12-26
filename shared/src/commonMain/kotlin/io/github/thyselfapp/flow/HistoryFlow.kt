package io.github.thyselfapp.flow

import io.github.thyselfapp.flow.HistoryFailure.DELETE
import io.github.thyselfapp.flow.HistoryFailure.OPEN
import io.github.thyselfapp.flow.HistoryMessage.CANNOT_DELETE
import io.github.thyselfapp.flow.HistoryMessage.CANNOT_OPEN
import io.github.thyselfapp.flow.HistoryPage.LIST
import io.github.thyselfapp.flow.HistoryPage.READING
import io.github.thyselfapp.flow.HistoryUnderway.DELETING
import io.github.thyselfapp.storage.SessionStore
import io.github.thyselfapp.storage.StorageException
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile

/** Whether the list is followed, and which time it was asked for: a new round follows it again. */
private data class Follow(val on: Boolean = false, val round: Int = 0)

/**
 * The state of the history pages, and what the user can do on them. No Compose and no Android. Make one for the
 * process, with a [scope] that outlives every screen and isn't the main thread, which the months are made on.
 * [onDeleted] is called once for each session deleted here, after it has been.
 *
 * Every change is a pure step from one [HistoryState] to the next, applied with compare-and-set. A tap carries the
 * [HistoryAt] it was drawn for, and does nothing if the page or session has changed, or if something is under way.
 */
@Suppress("TooManyFunctions") // One function for each thing a user can do, and for each thing it waits for.
class HistoryFlow internal constructor(
    private val storage: HistoryStorage,
    private val session: SessionFlow,
    private val onDeleted: () -> Unit,
    private val scope: CoroutineScope,
) {
    constructor(
        store: SessionStore,
        session: SessionFlow,
        onDeleted: () -> Unit,
        scope: CoroutineScope,
    ) : this(store.forHistory(), session, onDeleted, scope)

    private val core = MutableStateFlow(HistoryState(file = session.state.value.file))

    val state: StateFlow<HistoryState> = core

    private val follow = MutableStateFlow(Follow())

    @Volatile private var reading: Job? = null

    init {
        followList()
        scope.launch { followFile() }
    }

    private fun update(change: (HistoryState) -> HistoryState?): HistoryState? {
        while (true) {
            val old = core.value
            val new = change(old)
            if (new == null || new == old || core.compareAndSet(old, new)) return new
        }
    }

    // A tap for another page does nothing. One that does something ends the passing messages.
    private fun tap(at: HistoryAt, change: (HistoryState) -> HistoryState?) =
        update { s -> if (s.at == at) change(s)?.copy(notice = null) else null }

    private fun Throwable.kind() = (this as? StorageException)?.kind ?: Kind.OTHER

    private suspend fun <T> attempt(work: suspend () -> T) =
        runCatching { work() }.onFailure { if (it is CancellationException) throw it }

    // The list

    /** Follows the list only while the start screen or a history page is showing: each write rereads every header. */
    fun watch(on: Boolean) {
        val shown = on && !follow.value.on
        follow.update { it.copy(on = on) }
        if (shown) startScreenShown()
    }

    // It has no message for a list that failed, so it reads it again.
    private fun startScreenShown() {
        val again = update { s -> s.takeIf { it.page == null && it.listFailed }?.copy(listFailed = false) }
        if (again != null) again()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun followList() {
        follow.flatMapLatest { if (it.on && !core.value.listFailed) list() else emptyFlow() }.launchIn(scope)
    }

    private fun again() = follow.update { it.copy(round = it.round + 1) }

    private fun list(): Flow<List<HistoryMonth>> = storage.history()
        .map { it.inMonths() }
        .onEach { months -> update { it.copy(months = months) } }
        .catch { e ->
            update { it.copy(listFailed = true) }
            session.fileFailed(e.kind())
        }

    // A file that stops being damaged is a new one, and the list is read again. SessionFlow's file is the one told.
    private suspend fun followFile() {
        var before = core.value.file
        session.state.map { it.file }.distinctUntilChanged().collect { file ->
            val fresh = before != null && file == null
            before = file
            update { it.copy(file = file, listFailed = it.listFailed && !fresh) }
            if (fresh) again()
        }
    }

    // Pages

    /** The start screen's Past sessions. */
    fun showList() {
        update { s -> if (s.page == null) s.copy(page = LIST, notice = null) else null }
    }

    fun open(at: HistoryAt, id: String) {
        val began = tap(at) { s ->
            s.takeIf { it.page == LIST && it.idle }
                ?.copy(page = READING, sessionId = id, underway = HistoryUnderway.READING)
        }
        if (began != null) read(id)
    }

    /** Closes a question; cancels reading; goes from reading to the list, and from the list to the start screen. */
    fun back(at: HistoryAt) {
        val left = tap(at) { s ->
            when {
                s.askDelete -> s.copy(askDelete = false)
                s.underway == DELETING -> null
                s.page == READING -> s.onList()
                else -> s.copy(page = null)
            }
        }
        if (left != null && left.page != READING) reading?.cancel()
        if (left != null && left.page == null) startScreenShown()
    }

    // Reading

    private fun read(id: String) {
        reading = scope.launch {
            val result = attempt { storage.session(id) }
            val kind = result.exceptionOrNull()?.kind()
            val applied = update { s ->
                // Back, or another session, has made this one late.
                if (s.underway != HistoryUnderway.READING || s.sessionId != id) return@update null
                val read = result.getOrNull()
                when {
                    result.isSuccess && read == null -> s.onList().copy(notice = HistoryNotice.GONE)
                    read != null -> s.copy(underway = null, session = read)
                    kind == Kind.UNREADABLE -> s.copy(underway = null, unreadable = true)
                    else -> s.copy(underway = null, failed = OPEN)
                }
            }
            if (applied != null && kind != null) session.fileFailed(kind)
        }
    }

    // Deleting

    /** Asks before deleting the session on the page, readable or not. */
    fun delete(at: HistoryAt) {
        tap(at) { s -> s.takeIf { it.page == READING && it.idle && it.loaded }?.copy(askDelete = true) }
    }

    fun reply(at: HistoryAt, yes: Boolean) {
        val answered = tap(at) { s ->
            when {
                !s.askDelete -> null
                yes -> s.copy(askDelete = false, underway = DELETING, failed = null)
                else -> s.copy(askDelete = false)
            }
        }
        answered?.takeIf { it.underway == DELETING }?.sessionId?.let(::deleteNow)
    }

    private fun deleteNow(id: String) {
        scope.launch {
            val result = attempt { storage.delete(id) }
            val kind = result.exceptionOrNull()?.kind()
            // A callback that throws mustn't leave the page stuck on "deleting".
            if (result.isSuccess) runCatching(onDeleted)
            val applied = update { s ->
                when {
                    s.underway != DELETING || s.sessionId != id -> null
                    result.isSuccess -> s.onList().copy(notice = HistoryNotice.DELETED)
                    else -> s.copy(underway = null, failed = DELETE)
                }
            }
            if (applied != null && kind != null) session.fileFailed(kind)
        }
    }

    /** What Try again does for each message that has it. */
    fun tryAgain(at: HistoryAt, message: HistoryMessage) {
        val began = tap(at) { s ->
            when {
                !s.idle || s.message != message -> null
                message == CANNOT_DELETE -> s.copy(underway = DELETING, failed = null)
                message != CANNOT_OPEN -> null
                s.page == READING -> s.copy(underway = HistoryUnderway.READING, failed = null)
                else -> s.copy(listFailed = false)
            }
        } ?: return
        val id = began.sessionId
        when {
            began.underway == DELETING && id != null -> deleteNow(id)
            began.underway == HistoryUnderway.READING && id != null -> read(id)
            else -> again()
        }
    }
}
