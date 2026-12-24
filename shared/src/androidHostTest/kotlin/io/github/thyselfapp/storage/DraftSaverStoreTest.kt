package io.github.thyselfapp.storage

import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.t0
import io.github.thyselfapp.session.withFragment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val CHANGES = 20

/** The saver on a real file, with the real store. */
class DraftSaverStoreTest : StoreTest() {
    @Test
    fun changesFinishAndDiscardReachTheFile() = runBlocking {
        val store = store()
        val scope = CoroutineScope(Job())
        val first = newSession()
        store.start(first)
        val saver = DraftSaver(store, first, scope)
        var last = first
        repeat(CHANGES) { last = first.withFragment(Question.UPSET, "invented $it").first.also(saver::change) }
        saver.status.first { it == SaveStatus.Saved }
        assertEquals(last, store().session(first.id))

        saver.finish(t0)
        assertEquals(last.copy(finishedAt = t0), store().session(first.id))
        assertEquals(SaveStatus.Closed, saver.status.value)
        saver.change(first)
        saver.discard()
        assertEquals(last.copy(finishedAt = t0), store().session(first.id))

        val second = newSession()
        store.start(second)
        DraftSaver(store, second, scope).discard()
        assertNull(store().session(second.id))
        scope.cancel()
    }
}
