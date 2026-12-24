package io.github.thyselfapp.storage

import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.t0
import io.github.thyselfapp.session.withFragment
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A store that records what reached "disk", can be held in the middle of a write, and can be made to fail. */
internal class FakeStorage : DraftStorage {
    val writes = mutableListOf<Session>()
    var deleted = false
    var disk: Session? = null

    /** Every write or delete asked for, worked or not. */
    var calls = 0
    var inFlight = 0
    var mostInFlight = 0
    var failure: Throwable? = null
    private var gate: CompletableDeferred<Unit>? = null

    fun hold() {
        gate = CompletableDeferred()
    }

    fun release() {
        gate?.complete(Unit)
        gate = null
    }

    private suspend fun op(effect: () -> Unit) {
        calls++
        inFlight++
        mostInFlight = maxOf(mostInFlight, inFlight)
        val failing = failure // Decided when the write starts, so a held one can fail later.
        try {
            gate?.await()
            failing?.let { throw it }
            effect()
        } finally {
            inFlight--
        }
    }

    // Like the real store: a finished or deleted row takes no more writes.
    override suspend fun save(session: Session) = op {
        if (deleted || disk?.finishedAt != null) throw StorageException(Kind.GONE)
        disk = session
        writes += session
    }

    override suspend fun delete(id: String) = op {
        deleted = true
        disk = null
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DraftSaverTest {
    private val base = newSession()
    private fun v(n: Int) = base.withFragment(Question.ANXIOUS, "version $n").first
    private fun Session.text() = notes.flatMap { it.fragments }.joinToString { it.text }

    private class Rig(test: TestScope, base: Session) {
        val storage = FakeStorage()

        // A plain Job, so that anything that leaked out of the saver would cancel it.
        val scope = CoroutineScope(StandardTestDispatcher(test.testScheduler) + Job())
        val saver = DraftSaver(storage, base, scope)
    }

    private fun test(body: suspend TestScope.(Rig) -> Unit) = runTest {
        val rig = Rig(this, base)
        body(rig)
        assertTrue(rig.scope.coroutineContext[Job]!!.isActive, "the scope was killed")
        assertTrue(rig.storage.mostInFlight <= 1, "two writes at once")
        rig.scope.coroutineContext[Job]!!.cancel()
    }

    private fun TestScope.finishAsync(rig: Rig) = launch { rig.saver.finish(t0) }

    @Test
    fun startsSavedAndWritesNothingUntilChanged() = test { rig ->
        runCurrent()
        assertEquals(SaveStatus.Saved, rig.saver.status.value)
        assertTrue(rig.storage.writes.isEmpty())
    }

    @Test
    fun changeReturnsAtOnceAndIsSavedLater() = test { rig ->
        rig.saver.change(v(1))
        assertTrue(rig.storage.writes.isEmpty())
        runCurrent()
        assertEquals(listOf(v(1)), rig.storage.writes)
        assertEquals(SaveStatus.Saved, rig.saver.status.value)
    }

    @Test
    fun fastChangesEndWithTheNewestSavedAndSkipTheRest() = test { rig ->
        rig.storage.hold()
        rig.saver.change(v(1))
        runCurrent()
        assertEquals(SaveStatus.Saving, rig.saver.status.value)
        (2..50).forEach { rig.saver.change(v(it)) }
        rig.storage.release()
        runCurrent()
        assertEquals(listOf(v(1), v(50)), rig.storage.writes)
        assertEquals(v(50), rig.storage.disk)
        assertEquals(SaveStatus.Saved, rig.saver.status.value)
    }

    @Test
    fun theStatusIsSavingFromTheMomentSomethingChanges() = test { rig ->
        rig.saver.change(v(1))
        assertEquals(SaveStatus.Saving, rig.saver.status.value)
        rig.storage.failure = StorageException(Kind.FULL)
        runCurrent()
        rig.saver.change(v(2))
        assertEquals(SaveStatus.Saving, rig.saver.status.value)
        runCurrent()
        assertEquals(SaveStatus.Failed(Kind.FULL), rig.saver.status.value)
        rig.saver.retry()
        assertEquals(SaveStatus.Saving, rig.saver.status.value)
    }

    @Test
    fun theStatusNeverSaysSavedWhileANewerVersionWaits() = test { rig ->
        val seen = mutableListOf<SaveStatus>()
        // Unconfined, so that it sees every value, however short.
        val following = launch(UnconfinedTestDispatcher(testScheduler)) { rig.saver.status.collect { seen += it } }
        runCurrent()
        rig.storage.hold()
        rig.saver.change(v(1))
        runCurrent()
        rig.saver.change(v(2))
        rig.storage.release()
        runCurrent()
        rig.saver.finish(t0)
        runCurrent()
        val saved = listOf(SaveStatus.Saved, SaveStatus.Saving, SaveStatus.Saved)
        assertEquals(saved + SaveStatus.Saving + SaveStatus.Closed, seen)
        following.cancel()
    }

    @Test
    fun writesAreInOrderAndNeverTwoAtOnce() = test { rig ->
        (1..5).forEach {
            rig.storage.hold()
            rig.saver.change(v(it))
            runCurrent()
            rig.saver.change(v(it + 10))
            rig.storage.release()
            runCurrent()
        }
        assertEquals((1..5).flatMap { listOf(v(it), v(it + 10)) }, rig.storage.writes)
    }

    @Test
    fun aFailedWriteKeepsTheChangeAndRetrySavesIt() = test { rig ->
        rig.storage.failure = StorageException(Kind.FULL)
        rig.saver.change(v(1))
        runCurrent()
        assertEquals(SaveStatus.Failed(Kind.FULL), rig.saver.status.value)
        assertNull(rig.storage.disk)
        rig.storage.failure = null
        rig.saver.retry()
        runCurrent()
        assertEquals(v(1), rig.storage.disk)
        assertEquals(SaveStatus.Saved, rig.saver.status.value)
    }

    @Test
    fun theNextChangeAfterAFailureTriesAgainWithTheNewest() = test { rig ->
        rig.storage.failure = StorageException(Kind.OTHER)
        rig.saver.change(v(1))
        runCurrent()
        rig.storage.failure = null
        rig.saver.change(v(2))
        runCurrent()
        assertEquals(listOf(v(2)), rig.storage.writes)
        assertEquals(SaveStatus.Saved, rig.saver.status.value)
    }

    @Test
    fun aChangeDuringAFailingWriteIsStillSaved() = test { rig ->
        rig.storage.hold()
        rig.storage.failure = StorageException(Kind.FULL)
        rig.saver.change(v(1))
        runCurrent()
        rig.saver.change(v(2))
        rig.storage.failure = null
        rig.storage.release()
        runCurrent()
        assertEquals(v(2), rig.storage.disk)
        assertEquals(SaveStatus.Saved, rig.saver.status.value)
    }

    @Test
    fun retryWithNothingToWriteClearsAFailureLeftByAFinish() = test { rig ->
        rig.storage.failure = StorageException(Kind.FULL)
        assertFailsWith<StorageException> { rig.saver.finish(t0) }
        assertEquals(SaveStatus.Failed(Kind.FULL), rig.saver.status.value)
        rig.storage.failure = null
        rig.saver.retry()
        runCurrent()
        assertEquals(SaveStatus.Saved, rig.saver.status.value)
        assertTrue(rig.storage.writes.isEmpty())
    }

    @Test
    fun aNonStorageExceptionBecomesFailedOtherAndLeavesTheScopeAlive() = test { rig ->
        rig.storage.failure = IllegalStateException("marker-word")
        rig.saver.change(v(1))
        runCurrent()
        assertEquals(SaveStatus.Failed(Kind.OTHER), rig.saver.status.value)
        val e = assertFailsWith<StorageException> { rig.saver.finish(t0) }
        assertEquals(Kind.OTHER, e.kind)
        assertNull(e.cause)
        assertEquals(SaveStatus.Failed(Kind.OTHER), rig.saver.status.value)
        rig.storage.failure = null
        rig.saver.change(v(2))
        runCurrent()
        assertEquals(v(2), rig.storage.disk)
    }

    @Test
    fun anErrorIsAlsoFailedAndNotLeftSaving() = test { rig ->
        rig.storage.failure = OutOfMemoryError()
        rig.saver.change(v(1))
        runCurrent()
        assertEquals(SaveStatus.Failed(Kind.OTHER), rig.saver.status.value)
        assertFailsWith<StorageException> { rig.saver.discard() }
    }

    @Test
    fun finishSavesTheNewestVersionFinishedAndCloses() = test { rig ->
        rig.saver.change(v(1))
        rig.saver.finish(t0)
        assertEquals(v(1).copy(finishedAt = t0), rig.storage.disk)
        assertEquals(SaveStatus.Closed, rig.saver.status.value)
    }

    @Test
    fun aChangeWaitingWhenFinishIsCalledIsInTheFinishedSession() = test { rig ->
        rig.storage.hold()
        rig.saver.change(v(1))
        runCurrent()
        rig.saver.change(v(2))
        val job = finishAsync(rig)
        runCurrent()
        rig.storage.release()
        job.join()
        assertEquals(v(2).copy(finishedAt = t0), rig.storage.disk)
    }

    @Test
    fun afterClosedChangesAreIgnoredAndCallsDoNothing() = test { rig ->
        rig.saver.finish(t0)
        val writes = rig.storage.writes.toList()
        rig.saver.change(v(9))
        rig.saver.retry()
        rig.saver.finish(t0)
        rig.saver.discard()
        runCurrent()
        assertEquals(writes, rig.storage.writes)
        assertTrue(!rig.storage.deleted)
        assertEquals(SaveStatus.Closed, rig.saver.status.value)
    }

    @Test
    fun finishTwiceIsFineAndWritesOnce() = test { rig ->
        val a = finishAsync(rig)
        val b = finishAsync(rig)
        a.join()
        b.join()
        assertEquals(1, rig.storage.writes.size)
        assertEquals(SaveStatus.Closed, rig.saver.status.value)
    }

    @Test
    fun aFailedFinishKeepsTheNewestAndTheSessionUsable() = test { rig ->
        rig.saver.change(v(1))
        runCurrent()
        rig.storage.failure = StorageException(Kind.FULL)
        rig.saver.change(v(2))
        assertEquals(Kind.FULL, assertFailsWith<StorageException> { rig.saver.finish(t0) }.kind)
        assertEquals(SaveStatus.Failed(Kind.FULL), rig.saver.status.value)
        assertEquals(v(1), rig.storage.disk)
        rig.storage.failure = null
        rig.saver.change(v(3))
        rig.saver.finish(t0)
        assertEquals(v(3).copy(finishedAt = t0), rig.storage.disk)
    }

    @Test
    fun aChangeDuringAFailingFinishIsNotLost() = test { rig ->
        rig.storage.hold()
        rig.storage.failure = StorageException(Kind.FULL)
        val job = launch { assertFailsWith<StorageException> { rig.saver.finish(t0) } }
        runCurrent()
        rig.saver.change(v(2))
        rig.storage.failure = null
        rig.storage.release()
        job.join()
        runCurrent()
        assertEquals(v(2), rig.storage.disk)
        assertEquals(SaveStatus.Saved, rig.saver.status.value)
    }

    @Test
    fun aChangeDuringASuccessfulFinishIsDroppedAndNothingIsWrittenAfter() = test { rig ->
        rig.saver.change(v(1))
        runCurrent()
        rig.storage.hold()
        val job = finishAsync(rig)
        runCurrent()
        assertEquals(1, rig.storage.inFlight)
        rig.saver.change(v(2))
        rig.storage.release()
        job.join()
        runCurrent()
        assertEquals(v(1).copy(finishedAt = t0), rig.storage.disk)
        assertEquals(2, rig.storage.calls)
        assertEquals(SaveStatus.Closed, rig.saver.status.value)
    }

    @Test
    fun discardDeletesAndCloses() = test { rig ->
        rig.saver.change(v(1))
        rig.saver.discard()
        assertTrue(rig.storage.deleted)
        assertNull(rig.storage.disk)
        assertEquals(SaveStatus.Closed, rig.saver.status.value)
        rig.saver.change(v(2))
        runCurrent()
        assertNull(rig.storage.disk)
    }

    @Test
    fun aFailedDiscardKeepsEverythingThenWorks() = test { rig ->
        rig.saver.change(v(1))
        runCurrent()
        rig.storage.failure = StorageException(Kind.OTHER)
        assertFailsWith<StorageException> { rig.saver.discard() }
        assertEquals(SaveStatus.Failed(Kind.OTHER), rig.saver.status.value)
        assertEquals(v(1), rig.storage.disk)
        rig.storage.failure = null
        rig.saver.discard()
        assertTrue(rig.storage.deleted)
    }

    @Test
    fun finishWhileDiscardRunsDoesNothingAndNothingIsResurrected() = test { rig ->
        rig.storage.hold()
        val discard = launch { rig.saver.discard() }
        runCurrent()
        val finish = finishAsync(rig)
        runCurrent()
        rig.storage.release()
        discard.join()
        finish.join()
        assertTrue(rig.storage.deleted)
        assertNull(rig.storage.disk)
        assertTrue(rig.storage.writes.isEmpty())
    }

    @Test
    fun discardWhileFinishRunsDoesNothing() = test { rig ->
        rig.storage.hold()
        val finish = finishAsync(rig)
        runCurrent()
        val discard = launch { rig.saver.discard() }
        runCurrent()
        rig.storage.release()
        finish.join()
        discard.join()
        assertTrue(!rig.storage.deleted)
        assertEquals(base.copy(finishedAt = t0), rig.storage.disk)
    }

    @Test
    fun aFailedFinishLetsAWaitingDiscardRunItself() = test { rig ->
        rig.storage.hold()
        rig.storage.failure = StorageException(Kind.FULL)
        val finish = launch { assertFailsWith<StorageException> { rig.saver.finish(t0) } }
        runCurrent()
        val discard = launch { rig.saver.discard() }
        runCurrent()
        rig.storage.failure = null
        rig.storage.release()
        finish.join()
        discard.join()
        assertTrue(rig.storage.deleted)
        assertEquals(SaveStatus.Closed, rig.saver.status.value)
    }

    @Test
    fun aCancelledCallerStillSeesFinishRunToTheEnd() = test { rig ->
        rig.storage.hold()
        val job = finishAsync(rig)
        runCurrent()
        job.cancel()
        runCurrent()
        assertEquals(1, rig.storage.inFlight)
        rig.storage.release()
        runCurrent()
        assertEquals(base.copy(finishedAt = t0), rig.storage.disk)
        assertEquals(SaveStatus.Closed, rig.saver.status.value)
    }

    @Test
    fun aCancelledCallerStillSeesDiscardRunToTheEnd() = test { rig ->
        rig.storage.hold()
        val job = launch { rig.saver.discard() }
        runCurrent()
        job.cancel()
        rig.storage.release()
        runCurrent()
        assertTrue(rig.storage.deleted)
        assertEquals(SaveStatus.Closed, rig.saver.status.value)
    }

    @Test
    fun aCancelledCallerOfAFailingFinishLeavesAMatchingState() = test { rig ->
        rig.saver.change(v(1))
        runCurrent()
        rig.storage.hold()
        rig.storage.failure = StorageException(Kind.FULL)
        val job = finishAsync(rig)
        runCurrent()
        job.cancel()
        rig.storage.release()
        runCurrent()
        assertEquals(SaveStatus.Failed(Kind.FULL), rig.saver.status.value)
        assertEquals(v(1), rig.storage.disk)
        rig.storage.failure = null
        rig.saver.finish(t0)
        assertEquals(v(1).copy(finishedAt = t0), rig.storage.disk)
    }

    @Test
    fun aChangeForAnotherSessionOrAFinishedOneIsRejected() = test { rig ->
        assertFailsWith<IllegalArgumentException> { rig.saver.change(newSession()) }
        assertFailsWith<IllegalArgumentException> { rig.saver.change(v(1).copy(finishedAt = t0)) }
        runCurrent()
        assertTrue(rig.storage.writes.isEmpty())
        rig.saver.change(v(2))
        runCurrent()
        assertEquals(v(2), rig.storage.disk)
    }

    @Test
    fun aFinishedSessionCantBeOpened() = runTest {
        assertFailsWith<IllegalArgumentException> { DraftSaver(FakeStorage(), base.copy(finishedAt = t0), this) }
    }

    @Test
    fun nothingTheUserWroteIsInATextOrAnException() = test { rig ->
        val s = base.withFragment(Question.ANXIOUS, "marker-word-zq7").first
        rig.storage.failure = IllegalStateException(s.notes.first().fragments.first().text)
        rig.saver.change(s)
        runCurrent()
        val e = assertFailsWith<StorageException> { rig.saver.finish(t0) }
        val shown = listOf(rig.saver.toString(), rig.saver.status.value.toString(), e.toString(), e.cause.toString())
        assertTrue(shown.none { "marker" in it })
    }
}
