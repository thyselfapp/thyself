package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.ShownPrompt
import io.github.thyselfapp.session.answer
import io.github.thyselfapp.session.choose
import io.github.thyselfapp.session.setComesTo
import io.github.thyselfapp.session.startSession
import io.github.thyselfapp.session.t0
import io.github.thyselfapp.session.withFragment
import io.github.thyselfapp.storage.HistoryEntry
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.datetime.UtcOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** The message is worked out from the state, in the table's order. Nothing the user wrote is in its text. */
class HistoryMessagesTest {
    private val list = HistoryState(page = HistoryPage.LIST)
    private val reading = HistoryState(page = HistoryPage.READING, sessionId = "a")

    @Test
    fun theFirstThatHoldsIsShown() {
        val everything = reading.copy(
            file = Kind.DAMAGED,
            failed = HistoryFailure.DELETE,
            listFailed = true,
            unreadable = true,
            notice = HistoryNotice.DELETED,
        )
        assertEquals(HistoryMessage.DAMAGED, everything.message)
        assertEquals(HistoryMessage.NEWER, everything.copy(file = Kind.NEWER).message)
        assertEquals(HistoryMessage.CANNOT_DELETE, everything.copy(file = null).message)
        val cannotOpen = everything.copy(file = null, failed = HistoryFailure.OPEN)
        assertEquals(HistoryMessage.CANNOT_OPEN, cannotOpen.message)
        assertEquals(HistoryMessage.READING_UNREADABLE, cannotOpen.copy(failed = null).message)
        val passing = cannotOpen.copy(failed = null, unreadable = false)
        assertEquals(HistoryMessage.SESSION_GONE, passing.copy(notice = HistoryNotice.GONE).message)
    }

    @Test
    fun theListsFailureIsOnlyOnTheList() {
        assertEquals(HistoryMessage.CANNOT_OPEN, list.copy(listFailed = true).message)
        assertNull(reading.copy(listFailed = true).message)
    }

    @Test
    fun nothingIsShownWhenClosed() {
        assertNull(HistoryState(file = Kind.DAMAGED, failed = HistoryFailure.OPEN, listFailed = true).message)
    }

    @Test
    fun theMessagesThatPassHaveTheirOwnNotice() {
        assertEquals(HistoryMessage.SESSION_GONE, list.copy(notice = HistoryNotice.GONE).message)
        assertEquals(HistoryMessage.SESSION_DELETED, list.copy(notice = HistoryNotice.DELETED).message)
        assertEquals(HistoryMessage.CACHE_FULL, reading.copy(notice = HistoryNotice.CACHE_FULL).message)
        assertEquals(HistoryMessage.CANNOT_SHARE, reading.copy(notice = HistoryNotice.CANNOT_SHARE).message)
        assertEquals(HistoryMessage.CANNOT_COPY, reading.copy(notice = HistoryNotice.CANNOT_COPY).message)
        assertEquals(HistoryMessage.COPY_TOO_LONG, reading.copy(notice = HistoryNotice.COPY_TOO_LONG).message)
        assertEquals(HistoryMessage.NONE_READABLE, reading.copy(notice = HistoryNotice.NONE_READABLE).message)
        assertEquals(HistoryMessage.COPIED_OLDER, reading.copy(notice = HistoryNotice.COPIED_OLDER).message)
    }

    private fun marked(word: String): Session {
        val questions = Question.entries.associateWith { "question $word" }
        val empty = startSession(questions, Mode.FULL, t0, UtcOffset.ZERO).copy(id = "a", finishedAt = t0)
        val (withFragment, id) = empty.withFragment(Question.ANXIOUS, "worry $word")
        return withFragment.chooseAndAnswer(id, word)
    }

    private fun Session.chooseAndAnswer(id: String, word: String) = choose(id)
        .answer(id, ShownPrompt(Prompt.entries.first(), "prompt $word"), "answer $word")
        .setComesTo(id, "comes to $word")

    @Test
    fun aMarkerWordInEveryFieldIsInNoText() = historyTest { h ->
        val word = "marker-word-zq7"
        h.storage.sessions["a"] = marked(word)
        h.showList(HistoryEntry.Finished("a", t0, UtcOffset.ZERO, Mode.FULL))
        h.open("a")
        h.storage.failWith("delete", IllegalStateException("failed on $word"))
        h.flow.delete(h.at)
        h.flow.reply(h.at, yes = true)
        h.settle()
        val texts = listOf(
            h.state.toString(),
            h.state.at.toString(),
            h.state.layout.toString(),
            h.state.message.toString(),
            h.state.months.toString(),
            h.state.session.toString(),
            h.rig.state.toString(),
        )
        for (text in texts) assertFalse(word in text, text)
        assertEquals(HistoryMessage.CANNOT_DELETE, h.state.message)
    }

    @Test
    fun anErrorThatQuotesTheWordsIsNotKept() = historyTest { h ->
        val word = "marker-word-zq7"
        h.storage.sessions["a"] = stored("a")
        h.showList(finished("a"))
        h.storage.failWith("session", IllegalStateException("failed on $word"))
        h.open("a")
        assertEquals(HistoryMessage.CANNOT_OPEN, h.state.message)
        assertFalse(word in h.state.toString())
    }
}
