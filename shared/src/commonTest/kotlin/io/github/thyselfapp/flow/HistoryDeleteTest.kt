package io.github.thyselfapp.flow

import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Deleting a session on its page: after a question, once, and with its failures. */
class HistoryDeleteTest {
    private fun HistoryRig.reading(id: String = "a") {
        storage.sessions["a"] = stored("a")
        storage.sessions["b"] = stored("b")
        showList(finished("a"), finished("b", daysAgo = 1))
        open(id)
    }

    private fun HistoryRig.confirm() {
        flow.delete(at)
        flow.reply(at, yes = true)
        settle()
    }

    @Test
    fun deletingAsksFirstAndNoChangesNothing() = historyTest { h ->
        h.reading()
        h.flow.delete(h.at)
        assertTrue(h.state.askDelete)
        h.flow.reply(h.at, yes = false)
        h.settle()
        assertEquals(false, h.state.askDelete)
        assertEquals(h.storage.sessions["a"], h.state.session)
        assertEquals(emptyList(), h.storage.deletes)
        assertEquals(0, h.deleted)
    }

    @Test
    fun yesDeletesOnceThenTellsThenShowsTheListWithTheMessage() = historyTest { h ->
        h.reading()
        val seen = mutableListOf<String>()
        h.whenDeleted = { seen += "told while ${h.state.underway} after ${h.storage.deletes}" }
        h.confirm()
        assertEquals(listOf("told while DELETING after [a]"), seen)
        assertEquals(1, h.deleted)
        assertEquals(HistoryAt(HistoryPage.LIST, null), h.at)
        assertEquals(HistoryMessage.SESSION_DELETED, h.state.message)
        assertNull(h.state.session)
        assertEquals(listOf("b"), h.state.months!!.flatMap { it.rows }.map { it.id })
    }

    @Test
    fun theMessageGoesWithTheNextTap() = historyTest { h ->
        h.reading()
        h.confirm()
        h.open("b")
        assertNull(h.state.message)
        h.flow.back(h.at)
        assertNull(h.state.message)
    }

    @Test
    fun tapsAndBackDoNothingWhileDeleting() = historyTest { h ->
        h.reading()
        h.storage.hold("delete")
        h.confirm()
        assertEquals(HistoryUnderway.DELETING, h.state.underway)
        val before = h.state
        h.flow.back(h.at)
        h.flow.delete(h.at)
        h.flow.reply(h.at, yes = true)
        h.flow.reply(h.at, yes = true)
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_DELETE)
        h.settle()
        assertEquals(before, h.state)
        h.storage.release("delete")
        h.settle()
        assertEquals(listOf("a"), h.storage.deletes)
        assertEquals(1, h.deleted)
    }

    @Test
    fun twoYesesDeleteOnce() = historyTest { h ->
        h.reading()
        h.flow.delete(h.at)
        h.flow.reply(h.at, yes = true)
        h.flow.reply(h.at, yes = true)
        h.settle()
        assertEquals(listOf("a"), h.storage.deletes)
        assertEquals(1, h.deleted)
    }

    @Test
    fun backWhileAskingClosesTheQuestionOnly() = historyTest { h ->
        h.reading()
        h.flow.delete(h.at)
        h.flow.back(h.at)
        assertEquals(false, h.state.askDelete)
        assertEquals(HistoryAt(HistoryPage.READING, "a"), h.at)
        assertEquals(h.storage.sessions["a"], h.state.session)
    }

    @Test
    fun aFailedDeleteKeepsThePageAndTryAgainDeletesWithoutAsking() = historyTest { h ->
        h.reading()
        h.storage.fail("delete", Kind.OTHER)
        h.confirm()
        assertEquals(HistoryMessage.CANNOT_DELETE, h.state.message)
        assertEquals(h.storage.sessions["a"], h.state.session)
        assertEquals(0, h.deleted)
        h.storage.fail("delete", null)
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_DELETE)
        h.settle()
        assertEquals(1, h.deleted)
        assertEquals(HistoryMessage.SESSION_DELETED, h.state.message)
    }

    @Test
    fun aSessionThatCantBeReadCanBeDeletedAndAFailureStillOffersTryAgain() = historyTest { h ->
        h.storage.unreadable += "a"
        h.reading()
        h.storage.fail("delete", Kind.OTHER)
        h.confirm()
        assertEquals(HistoryMessage.CANNOT_DELETE, h.state.message)
        h.storage.fail("delete", null)
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_DELETE)
        h.settle()
        assertEquals(1, h.deleted)
        assertEquals(HistoryAt(HistoryPage.LIST, null), h.at)
    }

    @Test
    fun aSessionAlreadyGoneIsDeletedAllTheSame() = historyTest { h ->
        h.reading()
        h.storage.sessions.remove("a")
        h.confirm()
        assertEquals(HistoryMessage.SESSION_DELETED, h.state.message)
    }

    @Test
    fun aCallbackThatThrowsDoesNotBreakIt() = historyTest { h ->
        h.reading()
        h.whenDeleted = { error("invented failure") }
        h.confirm()
        assertNull(h.state.underway)
        assertEquals(HistoryAt(HistoryPage.LIST, null), h.at)
    }

    @Test
    fun aBadFileFoundByTheDeleteIsToldToSessionFlow() = historyTest { h ->
        h.reading()
        h.storage.fail("delete", Kind.NEWER)
        h.confirm()
        assertEquals(HistoryMessage.NEWER, h.state.message)
        assertEquals(Message.NEWER, h.rig.state.message)
        assertNull(h.state.underway)
    }

    @Test
    fun nothingCanBeDeletedFromTheListOrBeforeTheReadIsDone() = historyTest { h ->
        h.reading()
        h.flow.back(h.at)
        h.flow.delete(h.at)
        assertEquals(false, h.state.askDelete)
        h.storage.hold("session")
        h.flow.open(h.at, "a")
        h.settle()
        h.flow.delete(h.at)
        assertEquals(false, h.state.askDelete)
    }
}
