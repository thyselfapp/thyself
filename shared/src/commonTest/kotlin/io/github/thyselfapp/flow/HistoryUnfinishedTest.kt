package io.github.thyselfapp.flow

import io.github.thyselfapp.export.renderSession
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.withFragment
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The page for the session SessionFlow holds. */
class HistoryUnfinishedTest {
    private fun HistoryRig.unfinished() {
        rig.storage.disk = newSession().withFragment(Question.ANXIOUS, "an invented worry").first
        rig.load()
        flow.showUnfinished(rig.session.id)
        settle()
    }

    private fun HistoryRig.deleteIt() {
        rig.flow.deleteDraft(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        settle()
    }

    @Test
    fun itOpensForTheSessionHeldAndBackGoesToTheStartScreen() = historyTest { h ->
        h.unfinished()
        assertEquals(HistoryAt(HistoryPage.UNFINISHED, h.rig.session.id), h.at)
        assertNull(h.state.session)
        h.flow.back(h.at)
        assertNull(h.state.page)
        assertNull(h.state.sessionId)
    }

    @Test
    fun itDoesNotOpenForAnotherSessionOrAnEmptyOne() = historyTest { h ->
        h.rig.begin()
        h.flow.showUnfinished(h.rig.session.id)
        assertNull(h.state.page)
        h.rig.add("an invented worry")
        h.flow.showUnfinished("another")
        assertNull(h.state.page)
    }

    @Test
    fun whatIsSentIsWhatSessionFlowHoldsAndSaysItIsNotFinished() = historyTest { h ->
        h.unfinished()
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(
            listOf(renderSession(h.rig.session, sendingText) to "thyself-2026-12-08-unfinished.md"),
            h.sink.shared,
        )
    }

    @Test
    fun itCantBeDeletedHere() = historyTest { h ->
        h.unfinished()
        h.flow.delete(h.at)
        assertEquals(false, h.state.askDelete)
    }

    @Test
    fun itClosesWhenTheSessionIsGone() = historyTest { h ->
        h.unfinished()
        h.deleteIt()
        assertNull(h.state.page)
    }

    @Test
    fun itClosesWhenTheSessionIsFinished() = historyTest { h ->
        h.unfinished()
        h.rig.flow.continueDraft(h.rig.session.id)
        h.rig.finish()
        h.rig.flow.reply(h.rig.state.ask!!, yes = true)
        h.settle()
        assertNull(h.rig.state.writing)
        assertNull(h.state.page)
    }

    @Test
    fun closingItReadsAFailedListAgainAsTheStartScreenIsShown() = historyTest { h ->
        h.flow.watch(true)
        h.unfinished()
        h.storage.end(Kind.OTHER)
        h.settle()
        h.storage.show(listOf(finished("a")))
        h.deleteIt()
        assertEquals(1, h.state.months?.size)
        assertEquals(1, h.storage.following)
    }

    @Test
    fun goneWhileItsWordsAreOnTheirWayItClosesAfterwards() = historyTest { h ->
        h.unfinished()
        h.sink.gate = CompletableDeferred()
        h.flow.share(h.at, h.sink)
        h.settle()
        h.deleteIt()
        assertEquals(HistoryUnderway.SENDING, h.state.underway)
        h.sink.gate?.complete(Unit)
        h.settle()
        assertNull(h.state.page)
        assertNull(h.state.underway)
    }
}
