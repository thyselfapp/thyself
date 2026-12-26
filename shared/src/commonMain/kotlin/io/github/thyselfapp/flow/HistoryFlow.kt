package io.github.thyselfapp.flow

import io.github.thyselfapp.export.ExportOutcome
import io.github.thyselfapp.export.ExportSink
import io.github.thyselfapp.export.ExportText
import io.github.thyselfapp.export.exportFileName
import io.github.thyselfapp.export.renderRange
import io.github.thyselfapp.export.renderSession
import io.github.thyselfapp.export.withinExportLimit
import io.github.thyselfapp.flow.HistoryFailure.DELETE
import io.github.thyselfapp.flow.HistoryFailure.OPEN
import io.github.thyselfapp.flow.HistoryMessage.CANNOT_DELETE
import io.github.thyselfapp.flow.HistoryMessage.CANNOT_OPEN
import io.github.thyselfapp.flow.HistoryPage.LIST
import io.github.thyselfapp.flow.HistoryPage.READING
import io.github.thyselfapp.flow.HistoryPage.SEVERAL
import io.github.thyselfapp.flow.HistoryPage.UNFINISHED
import io.github.thyselfapp.flow.HistoryUnderway.BUILDING
import io.github.thyselfapp.flow.HistoryUnderway.DELETING
import io.github.thyselfapp.flow.HistoryUnderway.SENDING
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.isEmpty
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.concurrent.Volatile

/** Whether the list is followed, and which time it was asked for: a new round follows it again. */
private data class Follow(val on: Boolean = false, val round: Int = 0)

/** What the sessions asked for came to. None of it has a toString with the words. */
private sealed interface Built {
    class Text(val text: String, val name: String) : Built

    class SomeUnreadable(val count: Int) : Built

    data object NoneReadable : Built

    /** They've gone since. */
    data object Nothing : Built
}

/**
 * The state of the history pages, and what the user can do on them. No Compose and no Android. Make one for the
 * process, with a [scope] that outlives every screen and isn't the main thread: the months and the exports are made
 * on it. [today] is the phone's date now.
 * [onDeleted] is called once for each session deleted here, after it has been.
 *
 * Every change is a pure step from one [HistoryState] to the next, applied with compare-and-set. A tap carries the
 * [HistoryAt] it was drawn for, and does nothing if the page or session has changed, or if something is under way.
 */
@Suppress("TooManyFunctions") // One function for each thing a user can do, and for each thing it waits for.
class HistoryFlow internal constructor(
    private val storage: HistoryStorage,
    private val session: SessionFlow,
    private val text: ExportText,
    private val today: () -> LocalDate,
    private val onDeleted: () -> Unit,
    private val scope: CoroutineScope,
) {
    constructor(
        store: SessionStore,
        session: SessionFlow,
        text: ExportText,
        today: () -> LocalDate,
        onDeleted: () -> Unit,
        scope: CoroutineScope,
    ) : this(store.forHistory(), session, text, today, onDeleted, scope)

    private val core = MutableStateFlow(HistoryState(file = session.state.value.file))

    val state: StateFlow<HistoryState> = core

    private val follow = MutableStateFlow(Follow())

    // How many windows are showing something the list is followed for.
    private val windows = MutableStateFlow(0)

    // What Back cancels: a read, or an export being built.
    @Volatile private var working: Job? = null

    init {
        followList()
        scope.launch { followFile() }
        scope.launch { followUnfinished() }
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
        // It can be another day than when it was last drawn.
        if (shown) update { it.redated(today()) }
        if (shown) startScreenShown()
    }

    /**
     * Follows the list for as long as it's called, whenever the start screen or a history page is what's shown. Each
     * window calls it for itself, and the list is followed until the last one that shows it has ended.
     */
    suspend fun followWhileShown() {
        var shows = false
        fun shows(now: Boolean) {
            if (now == shows) return
            shows = now
            watch(windows.updateAndGet { if (now) it + 1 else it - 1 } > 0)
        }
        try {
            combine(session.state, state) { s, h -> h.page != null || s.screen == Screen.START }.collect(::shows)
        } finally {
            shows(false)
        }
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
        .onEach { months -> update { it.copy(months = months).redated(today()) } }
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

    // The start screen as it can be tapped. A late tap, once a session is starting or has started, does nothing.
    private fun startScreen() = session.state.value.takeIf { it.screen == Screen.START && it.idle }

    /** The start screen's Past sessions. */
    fun showList() {
        if (startScreen() == null) return
        update { s -> if (s.page == null) s.copy(page = LIST, notice = null) else null }
    }

    fun open(at: HistoryAt, id: String) {
        val began = tap(at) { s ->
            s.takeIf { it.page == LIST && it.idle }
                ?.copy(page = READING, sessionId = id)?.begun(HistoryUnderway.READING)
        }
        if (began != null) read(id, began.turn)
    }

    /** The start screen's way to share the unfinished session [id], as [SessionFlow] holds it. */
    fun showUnfinished(id: String) {
        val held = startScreen()?.writing?.session
        if (held?.id != id || held.isEmpty()) return
        update { s -> if (s.page == null) s.copy(page = UNFINISHED, sessionId = id, notice = null) else null }
        closeIfGone(session.state.value.writing?.session?.id)
    }

    private suspend fun followUnfinished() {
        session.state.map { it.writing?.session?.id }.distinctUntilChanged().collect(::closeIfGone)
    }

    // The page is only for the session held. Once its words are on their way, it closes when they've gone.
    private fun closeIfGone(held: String?) {
        val gone = update { s ->
            if (s.page == UNFINISHED && s.sessionId != held && s.underway != SENDING) s.closed() else null
        }
        if (gone == null) return
        working?.cancel()
        startScreenShown()
    }

    /** Closes a question or the dates to pick from, or goes back a page, which cancels a read or a build. */
    fun back(at: HistoryAt) {
        val left = tap(at) { s ->
            when {
                s.askDelete || s.leaveOut != null -> s.copy(askDelete = false, leaveOut = null).redated(today())
                s.underway == DELETING || s.underway == SENDING -> null
                s.choice?.picking != null -> s.copy(choice = s.choice.copy(picking = null))
                s.page == READING || s.page == SEVERAL -> s.onList()
                else -> s.closed()
            }
        }
        // Closing a question or the dates stays on the page, where what was begun still has to end.
        if (left != null && left.page != at.page) working?.cancel()
        if (left != null && left.page == null) startScreenShown()
    }

    // Reading

    private fun read(id: String, turn: Int) {
        working = scope.launch {
            val result = attempt { storage.session(id) }
            val kind = result.exceptionOrNull()?.kind()
            val applied = update { s ->
                // Back, or another read, has made this one late.
                if (s.underway != HistoryUnderway.READING || s.turn != turn) return@update null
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
                yes -> s.begun(DELETING)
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
                message == CANNOT_DELETE -> s.begun(DELETING)
                message != CANNOT_OPEN -> null
                s.failed == OPEN -> s.begun(HistoryUnderway.READING)
                else -> s.copy(listFailed = false)
            }
        } ?: return
        val id = began.sessionId
        when {
            began.underway == DELETING && id != null -> deleteNow(id)
            began.underway == HistoryUnderway.READING && id != null -> read(id, began.turn)
            began.underway == HistoryUnderway.READING -> readDays(began)
            else -> again()
        }
    }

    // Choosing days

    /** The list's way to share several. */
    fun showSeveral(at: HistoryAt) {
        tap(at) { s ->
            val dates = s.dates
            if (s.page != LIST || !s.idle || dates.isEmpty()) return@tap null
            s.copy(page = SEVERAL, choice = DaysChoice(Span.LAST_7, dates.min(), dates.max())).redated(today())
        }
    }

    private fun choose(at: HistoryAt, change: (DaysChoice) -> DaysChoice?) {
        tap(at) { s ->
            s.choice?.takeIf { s.idle }?.let(change)?.let { s.copy(choice = it).redated(today()) }
        }
    }

    fun choose(at: HistoryAt, span: Span) = choose(at) { it.copy(span = span) }

    /** Shows the dates to pick from. */
    fun pick(at: HistoryAt, end: RangeEnd) =
        choose(at) { c -> c.takeIf { it.span == Span.BETWEEN }?.copy(picking = end) }

    fun picked(at: HistoryAt, date: LocalDate) = choose(at) { c -> c.picking?.let { c.picked(it, date) } }

    // Try again reads the days, and sends nothing.
    private fun readDays(from: HistoryState) {
        val days = from.days
        working = scope.launch {
            val result = attempt { days?.let { storage.finishedBetween(it.from, it.to) } }
            val applied = update { s ->
                if (s.turn != from.turn || s.underway != HistoryUnderway.READING) return@update null
                s.copy(underway = null, failed = if (result.isFailure) OPEN else null).redated(today())
            }
            if (applied != null) result.exceptionOrNull()?.let { session.fileFailed(it.kind()) }
        }
    }

    // Building and sending

    /** Shares what the page is about. [sink] belongs to the activity on screen, and isn't kept once it has answered. */
    fun share(at: HistoryAt, sink: ExportSink) = send(at, Sending.SHARE, sink)

    fun copy(at: HistoryAt, sink: ExportSink) = send(at, Sending.COPY, sink)

    private fun send(at: HistoryAt, how: Sending, sink: ExportSink) {
        val began = tap(at) { s ->
            val now = s.redated(today())
            when {
                !s.idle || s.page == LIST || s.choice?.picking != null -> null

                // It's another day than when the page was drawn: the new count is drawn, and nothing is sent.
                now.days != s.days -> now

                (s.page == SEVERAL && s.days == null) || (s.page == READING && s.session == null) -> null

                else -> s.begun(BUILDING)
            }
        }
        if (began?.underway == BUILDING) build(began, how, leftOut = 0, sink)
    }

    /** The reply to [LeaveOut]. One to a question with another count is ignored. */
    fun leaveOut(at: HistoryAt, ask: LeaveOut, yes: Boolean, sink: ExportSink) {
        val began = tap(at) { s ->
            when {
                s.leaveOut != ask -> null
                yes -> s.begun(BUILDING)
                else -> s.copy(leaveOut = null).redated(today())
            }
        }
        if (began?.underway == BUILDING) build(began, ask.sending, ask.count, sink)
    }

    private fun build(from: HistoryState, how: Sending, leftOut: Int, sink: ExportSink) {
        working = scope.launch {
            val result = attempt { built(from, leftOut) }
            val built = result.getOrNull()
            val ready = update { s ->
                // Back, or another build, has made this one late.
                if (s.turn != from.turn || s.underway != BUILDING) return@update null
                val done = s.copy(underway = null)
                when (built) {
                    null -> done.notBuilt(how)

                    is Built.SomeUnreadable -> done.copy(leaveOut = LeaveOut(built.count, how))

                    Built.NoneReadable -> done.copy(notice = HistoryNotice.NONE_READABLE).redated(today())

                    Built.Nothing -> done.redated(today())

                    is Built.Text -> if (how == Sending.COPY && !withinExportLimit(built.text)) {
                        done.copy(notice = HistoryNotice.COPY_TOO_LONG).redated(today())
                    } else {
                        s.copy(underway = SENDING)
                    }
                }
            } ?: return@launch
            result.exceptionOrNull()?.let { session.fileFailed(it.kind()) }
            if (ready.underway == SENDING && built is Built.Text) handOver(built, how, sink)
        }
    }

    // Only the days are read again here. One session is already on the page.
    private fun HistoryState.notBuilt(how: Sending) =
        if (page == SEVERAL) copy(failed = OPEN) else copy(notice = how.failed)

    private val Sending.failed
        get() = if (this == Sending.SHARE) HistoryNotice.CANNOT_SHARE else HistoryNotice.CANNOT_COPY

    private suspend fun built(from: HistoryState, leftOut: Int): Built {
        val days = from.days
        if (from.page != SEVERAL || days == null) {
            val one = if (from.page == UNFINISHED) held(from.sessionId) else from.session
            return one?.let { Built.Text(renderSession(it, text), it.fileName()) } ?: Built.Nothing
        }
        val export = storage.finishedBetween(days.from, days.to)
        val unreadable = export.unreadable.size
        return when {
            export.sessions.isEmpty() && unreadable == 0 -> Built.Nothing

            export.sessions.isEmpty() -> Built.NoneReadable

            unreadable != 0 && unreadable != leftOut -> Built.SomeUnreadable(unreadable)

            else -> Built.Text(
                renderRange(days.from, days.to, export.sessions, text),
                exportFileName(days.from, days.to),
            )
        }
    }

    private fun held(id: String?) = session.state.value.writing?.session?.takeIf { it.id == id }

    private fun Session.fileName() = exportFileName(date, unfinished = finishedAt == null)

    // From here Back does nothing: the words can't be called back.
    private suspend fun handOver(built: Built.Text, how: Sending, sink: ExportSink) {
        val outcome = runCatching {
            if (how == Sending.SHARE) sink.share(built.text, built.name) else sink.copy(built.text)
        }.getOrDefault(ExportOutcome.FAILED)
        val notice = when (outcome) {
            ExportOutcome.SENT -> null
            ExportOutcome.SENT_WITHOUT_MARK -> HistoryNotice.COPIED_OLDER
            ExportOutcome.OUT_OF_SPACE -> HistoryNotice.CACHE_FULL
            ExportOutcome.FAILED -> how.failed
        }
        update { s -> s.copy(underway = null, notice = notice).redated(today()) }
        closeIfGone(session.state.value.writing?.session?.id)
    }
}
