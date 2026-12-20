package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.t0
import io.github.thyselfapp.session.texts
import io.github.thyselfapp.storage.Draft
import io.github.thyselfapp.storage.StorageException
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.UtcOffset

val practiceTexts = PracticeTexts(texts, Prompt.entries.associateWith { "Shown ${it.id}" })

/** A store in memory that can be held in the middle of a call or made to fail, and says what it was asked. */
internal class FakeFlowStorage : FlowStorage {
    var disk: Session? = null
    var unreadable: String? = null

    /** Everything but setAside fails with DAMAGED until the file is set aside. */
    var damaged = false
    var asides = 0
    val saves = mutableListOf<Session>()
    val starts = mutableListOf<Session>()
    val calls = mutableListOf<String>()
    private val failures = mutableMapOf<String, Throwable>()
    private val gates = mutableMapOf<String, CompletableDeferred<Unit>>()

    fun fail(op: String, kind: Kind?) {
        if (kind == null) failures.remove(op) else failures[op] = StorageException(kind)
    }

    fun hold(op: String) {
        gates[op] = CompletableDeferred()
    }

    fun release(op: String) {
        gates.remove(op)?.complete(Unit)
    }

    private suspend fun <T> op(name: String, body: () -> T): T {
        calls += name
        val failing = failures[name]
        gates[name]?.await()
        failing?.let { throw it }
        if (damaged && name != "setAside") throw StorageException(Kind.DAMAGED)
        return body()
    }

    override suspend fun draft() = op("draft") {
        unreadable?.let { Draft.Unreadable(it) } ?: disk?.takeIf { it.finishedAt == null }?.let { Draft.Open(it) }
    }

    override suspend fun start(session: Session) = op("start") {
        if (disk != null && disk?.finishedAt == null) throw StorageException(Kind.DRAFT_EXISTS)
        disk = session
        starts += session
    }

    override suspend fun save(session: Session) = op("save") {
        if (disk?.id != session.id || disk?.finishedAt != null) throw StorageException(Kind.GONE)
        disk = session
        saves += session
    }

    override suspend fun setAside() = op("setAside") {
        damaged = false
        asides++
        disk = null
    }

    override suspend fun delete(id: String) = op("delete") {
        if (disk?.id == id) disk = null
        if (unreadable == id) unreadable = null
    }
}

/** A flow on a virtual clock. Nothing happens until [runCurrent], as with a real dispatcher. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class Rig(private val test: TestScope, val storage: FakeFlowStorage = FakeFlowStorage()) {
    val scope = CoroutineScope(StandardTestDispatcher(test.testScheduler) + SupervisorJob())
    var offset = UtcOffset.ZERO
    var deletions = 0
    var whenDeleted: () -> Unit = {}
    val flow = SessionFlow(storage, { t0 }, { offset }, practiceTexts, scope) {
        deletions++
        whenDeleted()
    }
    val state get() = flow.state.value
    val w get() = state.writing!!
    val session get() = w.session

    fun settle() = test.runCurrent()

    fun load() {
        flow.load()
        settle()
    }

    /** Starts a session on an empty file. */
    fun begin(mode: Mode = Mode.FULL) {
        load()
        flow.start(mode)
        settle()
    }

    fun type(text: String) = flow.listingTextChanged(w.at, text)

    fun add(text: String) {
        type(text)
        flow.addOrSave(w.at)
    }

    /** Taps Finish where it is, on the last step. */
    fun finish() {
        while (!w.isLast) flow.next(w.at)
        flow.finish(w.at)
    }

    fun ids() = session.notes.flatMap { it.fragments }.map { it.id }
}

internal fun test(body: suspend TestScope.(Rig) -> Unit) = runTest {
    val rig = Rig(this)
    body(rig)
    rig.scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
}

const val INVENTED = "invented-word-qx9"
