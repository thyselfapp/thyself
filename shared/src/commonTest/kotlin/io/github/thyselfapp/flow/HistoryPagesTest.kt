package io.github.thyselfapp.flow

import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The list and reading one: each page, its Back, and a tap drawn for a page that's gone. */
class HistoryPagesTest {
    private fun HistoryRig.twoSessions() {
        storage.sessions["a"] = stored("a")
        storage.sessions["b"] = stored("b", "another invented worry")
        showList(finished("a"), finished("b", daysAgo = 1))
    }

    @Test
    fun theListOpensFromTheStartScreenAndBackClosesIt() = historyTest { h ->
        assertNull(h.state.page)
        h.twoSessions()
        assertEquals(HistoryAt(HistoryPage.LIST, null), h.at)
        assertEquals(listOf("a", "b"), h.state.months!!.flatMap { it.rows }.map { it.id })
        h.flow.back(h.at)
        assertNull(h.state.page)
        assertNull(h.state.at)
    }

    @Test
    fun openingASessionReadsItAndBackDropsItsWords() = historyTest { h ->
        h.twoSessions()
        h.open("b")
        assertEquals(HistoryAt(HistoryPage.READING, "b"), h.at)
        assertEquals(h.storage.sessions["b"], h.state.session)
        assertNull(h.state.underway)
        h.flow.back(h.at)
        assertEquals(HistoryAt(HistoryPage.LIST, null), h.at)
        assertNull(h.state.session)
        assertNull(h.state.sessionId)
    }

    @Test
    fun theWordsAreHeldOnlyWhileTheyAreOnThePage() = historyTest { h ->
        h.twoSessions()
        h.open("a")
        h.flow.delete(h.at)
        h.flow.reply(h.at, yes = true)
        h.settle()
        assertNull(h.state.session)
        h.open("b")
        h.flow.back(h.at)
        h.flow.back(h.at)
        assertNull(h.state.session)
        assertNull(h.state.page)
    }

    @Test
    fun backWhileReadingCancelsIt() = historyTest { h ->
        h.twoSessions()
        h.storage.hold("session")
        h.flow.open(h.at, "a")
        h.settle()
        assertEquals(HistoryUnderway.READING, h.state.underway)
        h.flow.back(h.at)
        h.settle()
        assertEquals(1, h.storage.cancelled)
        h.storage.release("session")
        h.settle()
        assertEquals(HistoryAt(HistoryPage.LIST, null), h.at)
        assertNull(h.state.session)
        assertNull(h.state.underway)
    }

    @Test
    fun aLateResultIsDroppedEvenFromAReadThatCouldNotBeCancelled() = historyTest { h ->
        h.twoSessions()
        h.storage.hold("session", deaf = true)
        h.flow.open(h.at, "a")
        h.settle()
        h.flow.back(h.at)
        h.settle()
        h.storage.release("session")
        h.settle()
        assertEquals(HistoryAt(HistoryPage.LIST, null), h.at)
        assertNull(h.state.session)
        assertNull(h.state.underway)
    }

    @Test
    fun aLateErrorCantFillANewReadOfTheSameSession() = historyTest { h ->
        h.twoSessions()
        h.storage.hold("session", deaf = true)
        h.storage.fail("session", Kind.OTHER)
        h.flow.open(h.at, "a")
        h.settle()
        h.flow.back(h.at)
        h.storage.release("session")
        h.storage.fail("session", null)
        h.storage.hold("session")
        h.flow.open(h.at, "a")
        h.settle()
        assertEquals(HistoryUnderway.READING, h.state.underway)
        h.storage.release("session")
        h.settle()
        assertNull(h.state.message)
        assertEquals(h.storage.sessions["a"], h.state.session)
    }

    @Test
    fun aLateResultCantFillAnotherSession() = historyTest { h ->
        h.twoSessions()
        h.storage.hold("session", deaf = true)
        h.flow.open(h.at, "a")
        h.settle()
        h.flow.back(h.at)
        h.flow.open(h.at, "b")
        h.storage.release("session")
        h.settle()
        assertEquals(h.storage.sessions["b"], h.state.session)
    }

    @Test
    fun aTapDrawnForAnotherPageDoesNothing() = historyTest { h ->
        h.twoSessions()
        val list = h.at
        h.open("a")
        val before = h.state
        h.flow.open(list, "b")
        h.flow.back(list)
        h.flow.back(HistoryAt(HistoryPage.READING, "b"))
        h.flow.delete(HistoryAt(HistoryPage.READING, "b"))
        h.flow.reply(h.at, yes = true) // Never asked.
        h.settle()
        assertEquals(before, h.state)
    }

    @Test
    fun everyTapButBackDoesNothingWhileReading() = historyTest { h ->
        h.twoSessions()
        h.storage.hold("session")
        h.flow.open(h.at, "a")
        h.settle()
        val before = h.state
        h.flow.open(HistoryAt(HistoryPage.LIST, null), "b")
        h.flow.delete(h.at)
        h.flow.reply(h.at, yes = true)
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_OPEN)
        h.flow.showList()
        assertEquals(before, h.state)
        h.storage.release("session")
        h.settle()
        assertEquals(h.storage.sessions["a"], h.state.session)
    }

    @Test
    fun aSessionThatCantBeReadCanBeDeleted() = historyTest { h ->
        h.twoSessions()
        h.storage.unreadable += "a"
        h.open("a")
        assertTrue(h.state.unreadable)
        assertEquals(HistoryMessage.READING_UNREADABLE, h.state.message)
        h.flow.delete(h.at)
        assertTrue(h.state.askDelete)
    }

    @Test
    fun aReadThatFailedOffersTryAgainWhichReadsAgain() = historyTest { h ->
        h.twoSessions()
        h.storage.fail("session", Kind.OTHER)
        h.open("a")
        assertEquals(HistoryMessage.CANNOT_OPEN, h.state.message)
        assertEquals(false, h.state.unreadable)
        assertEquals(false, h.state.loaded)
        h.storage.fail("session", null)
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_OPEN)
        h.settle()
        assertNull(h.state.message)
        assertEquals(h.storage.sessions["a"], h.state.session)
    }

    @Test
    fun aBadFileFoundByAReadIsToldToSessionFlow() = historyTest { h ->
        h.twoSessions()
        h.storage.fail("session", Kind.DAMAGED)
        h.open("a")
        h.flow.back(h.at)
        h.flow.back(h.at)
        assertEquals(Message.DAMAGED, h.rig.state.message)
    }

    @Test
    fun aSessionNoLongerThereSendsYouToTheListWithTheMessageUntilTheNextTap() = historyTest { h ->
        h.twoSessions()
        h.storage.sessions.remove("a")
        h.open("a")
        assertEquals(HistoryAt(HistoryPage.LIST, null), h.at)
        assertEquals(HistoryMessage.SESSION_GONE, h.state.message)
        h.open("b")
        assertNull(h.state.message)
    }

    @Test
    fun aTapThatDoesNothingLeavesThePassingMessage() = historyTest { h ->
        h.twoSessions()
        h.storage.sessions.remove("a")
        h.open("a")
        h.flow.back(HistoryAt(HistoryPage.READING, "a"))
        assertEquals(HistoryMessage.SESSION_GONE, h.state.message)
    }
}
