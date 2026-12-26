package io.github.thyselfapp.flow

import io.github.thyselfapp.export.ExportOutcome
import io.github.thyselfapp.export.ExportSink
import io.github.thyselfapp.export.ExportText
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.t0
import io.github.thyselfapp.session.withFragment
import io.github.thyselfapp.storage.Export
import io.github.thyselfapp.storage.HistoryEntry
import io.github.thyselfapp.storage.StorageException
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.UtcOffset
import kotlin.time.Duration.Companion.days

private class Feed(val entries: List<HistoryEntry>, val error: Kind?)

/** A history in memory whose list can be changed or ended with an error, and whose calls can be held or fail. */
internal class FakeHistoryStorage : HistoryStorage {
    private val feed = MutableStateFlow(Feed(emptyList(), null))
    val sessions = mutableMapOf<String, Session>()
    val unreadable = mutableSetOf<String>()
    val deletes = mutableListOf<String>()

    /** How many times the list was started, and how many follow it now. */
    var follows = 0
    var following = 0

    /** Calls that were cancelled while held. */
    var cancelled = 0
    private val failures = mutableMapOf<String, Throwable>()
    private val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
    private val deaf = mutableSetOf<String>()

    fun show(entries: List<HistoryEntry>) {
        feed.value = Feed(entries, null)
    }

    /** The list ends with an error, and starts with it again until [show]. */
    fun end(kind: Kind) {
        feed.value = Feed(feed.value.entries, kind)
    }

    fun failWith(op: String, failure: Throwable) {
        failures[op] = failure
    }

    fun fail(op: String, kind: Kind?) {
        if (kind == null) failures.remove(op) else failures[op] = StorageException(kind)
    }

    /** Holds a call. A [deaf] one goes on to the end when cancelled, as a query already running would. */
    fun hold(op: String, deaf: Boolean = false) {
        gates[op] = CompletableDeferred()
        if (deaf) this.deaf += op
    }

    fun release(op: String) {
        gates.remove(op)?.complete(Unit)
    }

    private suspend fun <T> op(name: String, body: () -> T): T {
        val failing = failures[name]
        try {
            gates[name]?.let { if (name in deaf) withContext(NonCancellable) { it.await() } else it.await() }
        } catch (e: CancellationException) {
            cancelled++
            throw e
        }
        failing?.let { throw it }
        return body()
    }

    override fun history(): Flow<List<HistoryEntry>> = feed
        .map { f -> f.error?.let { throw StorageException(it) } ?: f.entries }
        .onStart {
            follows++
            following++
        }
        .onCompletion { following-- }

    override suspend fun session(id: String) = op("session") {
        if (id in unreadable) throw StorageException(Kind.UNREADABLE)
        sessions[id]
    }

    /** Every call's dates. */
    val ranges = mutableListOf<Pair<LocalDate, LocalDate>>()

    override suspend fun finishedBetween(from: LocalDate, to: LocalDate): Export {
        ranges += from to to
        return op("finishedBetween") {
            val inside = feed.value.entries.filter { it.date in from..to }.map { it.id }
            Export(inside.filter { it !in unreadable }.mapNotNull { sessions[it] }, inside.filter { it in unreadable })
        }
    }

    override suspend fun delete(id: String) = op("delete") {
        deletes += id
        sessions.remove(id)
        unreadable.remove(id)
        feed.value = Feed(feed.value.entries.filter { it.id != id }, feed.value.error)
    }
}

/** Not the app's words, but as many places to fill. */
internal val sendingText = ExportText(
    title = "Title %1\$s",
    dateRange = "%1\$s to %2\$s",
    startedFull = "Full at %1\$s",
    startedShort = "Short at %1\$s",
    notFinished = "Not finished",
    introFull = "Intro full",
    introShort = "Intro short",
    rangeIntro = "Range",
    fragments = "Fragments:",
    nothingWritten = "Nothing",
    unpacked = "Unpacked %1\$s",
    comesTo = "Comes to",
    sessionsMany = "%1\$s sessions",
    sessionsOne = "One session",
    sessionsNone = "No sessions",
    credit = "Credit",
)

/** Keeps what it's given, and can be held or fail. */
internal class FakeSink : ExportSink {
    val copied = mutableListOf<String>()
    val shared = mutableListOf<Pair<String, String>>()
    var outcome = ExportOutcome.SENT
    var error: Throwable? = null
    var gate: CompletableDeferred<Unit>? = null
    val sent get() = copied.size + shared.size

    override fun copy(text: String): ExportOutcome {
        copied += text
        return answer()
    }

    override suspend fun share(text: String, name: String): ExportOutcome {
        shared += text to name
        gate?.await()
        return answer()
    }

    private fun answer() = error?.let { throw it } ?: outcome
}

internal fun finished(id: String, daysAgo: Int = 0, mode: Mode = Mode.FULL) =
    HistoryEntry.Finished(id, t0 - daysAgo.days, UtcOffset.ZERO, mode)

/** A finished session with one fragment, as the store would give it. */
internal fun stored(id: String, text: String = "an invented worry"): Session =
    newSession().copy(id = id).withFragment(Question.ANXIOUS, text).first.copy(finishedAt = t0)

/** [SessionFlow] on its fake storage, [HistoryFlow] on [storage], and one scope for both. */
internal class HistoryRig(test: TestScope) {
    val rig = Rig(test)
    val storage = FakeHistoryStorage()
    var deleted = 0
    var whenDeleted: () -> Unit = {}
    var today = LocalDate(2026, 12, 8)
    val sink = FakeSink()
    val flow = HistoryFlow(storage, rig.flow, sendingText, { today }, {
        deleted++
        whenDeleted()
    }, rig.scope)
    val state get() = flow.state.value
    val at get() = checkNotNull(state.at)

    fun settle() = rig.settle()

    /** The start screen, the list followed, and the list open with these sessions in it. */
    fun showList(vararg entries: HistoryEntry) {
        rig.load()
        storage.show(entries.toList())
        flow.watch(true)
        flow.showList()
        settle()
    }

    /** Taps a row, and lets the read finish. */
    fun open(id: String) {
        flow.open(at, id)
        settle()
    }

    fun stop() = rig.scope.coroutineContext[Job]!!.cancel()
}

internal fun historyTest(body: suspend TestScope.(HistoryRig) -> Unit) = runTest {
    val h = HistoryRig(this)
    body(h)
    h.stop()
}
