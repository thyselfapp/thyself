package io.github.thyselfapp.flow

import io.github.thyselfapp.export.ExportOutcome
import io.github.thyselfapp.export.renderRange
import io.github.thyselfapp.export.renderSession
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** What's sent, and when. Nothing reaches the sink but after Share, Copy, or a yes. */
class HistorySendingTest {
    private fun HistoryRig.reading(text: String = "an invented worry") {
        storage.sessions["a"] = stored("a", text)
        showList(finished("a"))
        open("a")
    }

    /** Sharing several: "a" and "b", and as many more that can't be read. */
    private fun HistoryRig.several(unreadable: Int = 0) {
        val bad = List(unreadable) { "bad$it" }
        storage.sessions["a"] = stored("a")
        storage.sessions["b"] = stored("b", "another invented worry")
        storage.unreadable += bad
        showList(finished("a"), finished("b"), *bad.map { finished(it) }.toTypedArray())
        flow.showSeveral(at)
    }

    private fun HistoryRig.rendered(vararg ids: String) =
        state.days!!.let { d -> renderRange(d.from, d.to, ids.map { storage.sessions.getValue(it) }, sendingText) }

    @Test
    fun oneSessionIsExactlyWhatTheRendererMakes() = historyTest { h ->
        h.reading()
        val text = renderSession(h.storage.sessions.getValue("a"), sendingText)
        h.flow.share(h.at, h.sink)
        h.settle()
        h.flow.copy(h.at, h.sink)
        h.settle()
        assertEquals(listOf(text to "thyself-2026-12-08.md"), h.sink.shared)
        assertEquals(listOf(text), h.sink.copied)
        assertNull(h.state.underway)
        assertNull(h.state.message)
    }

    @Test
    fun severalAreExactlyWhatTheRendererMakes() = historyTest { h ->
        h.several()
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(listOf(h.rendered("a", "b") to "thyself-2026-12-02-to-2026-12-08.md"), h.sink.shared)
        h.flow.copy(h.at, h.sink)
        h.settle()
        assertEquals(listOf(h.rendered("a", "b")), h.sink.copied)
    }

    @Test
    fun nothingIsSentByLookingOrChoosing() = historyTest { h ->
        h.several()
        for (span in Span.entries) h.flow.choose(h.at, span)
        h.flow.back(h.at)
        h.flow.share(h.at, h.sink)
        h.flow.copy(h.at, h.sink)
        h.settle()
        assertEquals(0, h.sink.sent)
        assertEquals(0, h.storage.ranges.size)
    }

    @Test
    fun twoTapsSendOnceAndTapsWhileSendingDoNothing() = historyTest { h ->
        h.reading()
        h.sink.gate = CompletableDeferred()
        h.flow.share(h.at, h.sink)
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(HistoryUnderway.SENDING, h.state.underway)
        val during = h.state
        h.flow.copy(h.at, h.sink)
        h.flow.delete(h.at)
        h.flow.back(h.at)
        h.settle()
        assertEquals(during, h.state)
        h.sink.gate?.complete(Unit)
        h.settle()
        assertEquals(1, h.sink.sent)
        assertNull(h.state.underway)
    }

    @Test
    fun backWhileTheSessionsAreReadSendsNothing() = historyTest { h ->
        h.several()
        h.storage.hold("finishedBetween", deaf = true)
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(HistoryUnderway.BUILDING, h.state.underway)
        h.flow.back(h.at)
        assertEquals(HistoryPage.LIST, h.state.page)
        h.flow.showSeveral(h.at)
        h.storage.release("finishedBetween")
        h.settle()
        assertEquals(0, h.sink.sent)
        assertNull(h.state.underway)
    }

    @Test
    fun aShareGivenUpCantBeSentInPlaceOfANewCopy() = historyTest { h ->
        h.several()
        h.storage.hold("finishedBetween", deaf = true)
        h.flow.share(h.at, h.sink)
        h.settle()
        h.flow.back(h.at)
        h.flow.showSeveral(h.at)
        h.flow.copy(h.at, h.sink)
        h.settle()
        h.storage.release("finishedBetween")
        h.settle()
        assertEquals(0, h.sink.shared.size)
        assertEquals(1, h.sink.copied.size)
    }

    @Test
    fun midnightBetweenDrawingAndTappingSendsNothing() = historyTest { h ->
        h.several()
        h.today = LocalDate(2026, 12, 9)
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(0, h.sink.sent)
        assertEquals(LocalDate(2026, 12, 3), h.state.days?.from)
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals("thyself-2026-12-03-to-2026-12-09.md", h.sink.shared.single().second)
    }

    @Test
    fun aChoiceWithNoSessionsSendsNothing() = historyTest { h ->
        h.showList(finished("a", daysAgo = 60))
        h.flow.showSeveral(h.at)
        assertNull(h.state.days)
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(0, h.sink.sent)
        assertNull(h.state.underway)
    }

    @Test
    fun someThatCantBeReadAreAskedAboutFirst() = historyTest { h ->
        h.several(unreadable = 2)
        h.flow.copy(h.at, h.sink)
        h.settle()
        assertEquals(LeaveOut(2, Sending.COPY), h.state.leaveOut)
        assertEquals(0, h.sink.sent)
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(0, h.sink.sent)
        h.flow.leaveOut(h.at, h.state.leaveOut!!, yes = true, h.sink)
        h.settle()
        assertEquals(listOf(h.rendered("a", "b")), h.sink.copied)
        assertEquals(0, h.sink.shared.size)
        assertNull(h.state.leaveOut)
    }

    @Test
    fun noAndBackLeaveTheQuestionAndSendNothing() = historyTest { h ->
        h.several(unreadable = 1)
        for (leave in listOf<() -> Unit>(
            { h.flow.leaveOut(h.at, h.state.leaveOut!!, yes = false, h.sink) },
            { h.flow.back(h.at) },
        )) {
            h.flow.share(h.at, h.sink)
            h.settle()
            leave()
            h.settle()
            assertNull(h.state.leaveOut)
            assertEquals(HistoryPage.SEVERAL, h.state.page)
        }
        assertEquals(0, h.sink.sent)
    }

    @Test
    fun aYesThatComesAfterNoOrBackSendsNothing() = historyTest { h ->
        h.several(unreadable = 1)
        h.flow.share(h.at, h.sink)
        h.settle()
        val ask = h.state.leaveOut!!
        h.flow.leaveOut(h.at, ask, yes = false, h.sink)
        h.flow.leaveOut(h.at, ask, yes = true, h.sink)
        h.settle()
        assertEquals(0, h.sink.sent)
        assertNull(h.state.underway)
    }

    @Test
    fun backThatOnlyClosesTheDatesLetsTryAgainEnd() = historyTest { h ->
        h.several()
        h.flow.choose(h.at, Span.BETWEEN)
        h.storage.fail("finishedBetween", Kind.OTHER)
        h.flow.share(h.at, h.sink)
        h.settle()
        h.storage.fail("finishedBetween", null)
        h.flow.pick(h.at, RangeEnd.FROM)
        h.storage.hold("finishedBetween")
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_OPEN)
        h.settle()
        h.flow.back(h.at)
        assertEquals(HistoryPage.SEVERAL, h.state.page)
        assertNull(h.state.choice?.picking)
        h.storage.release("finishedBetween")
        h.settle()
        assertNull(h.state.underway)
        assertNull(h.state.message)
        assertEquals(0, h.sink.sent)
    }

    @Test
    fun anotherNumberLeftOutAsksAgain() = historyTest { h ->
        h.several(unreadable = 1)
        h.flow.share(h.at, h.sink)
        h.settle()
        val first = h.state.leaveOut!!
        h.storage.unreadable += "b"
        h.flow.leaveOut(h.at, first, yes = true, h.sink)
        h.settle()
        assertEquals(LeaveOut(2, Sending.SHARE), h.state.leaveOut)
        h.flow.leaveOut(h.at, first, yes = true, h.sink)
        h.settle()
        assertEquals(0, h.sink.sent)
        h.flow.leaveOut(h.at, h.state.leaveOut!!, yes = true, h.sink)
        h.settle()
        assertEquals(h.rendered("a"), h.sink.shared.single().first)
    }

    @Test
    fun whenNoneCanBeReadThatIsSaidAndNothingIsAsked() = historyTest { h ->
        h.storage.unreadable += "a"
        h.showList(finished("a"))
        h.flow.showSeveral(h.at)
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(HistoryMessage.NONE_READABLE, h.state.message)
        assertNull(h.state.leaveOut)
        assertEquals(0, h.sink.sent)
    }

    @Test
    fun aFailedReadOffersTryAgainWhichReadsAndSendsNothing() = historyTest { h ->
        h.several()
        h.storage.fail("finishedBetween", Kind.OTHER)
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(HistoryMessage.CANNOT_OPEN, h.state.message)
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_OPEN)
        h.settle()
        assertEquals(HistoryMessage.CANNOT_OPEN, h.state.message)
        h.storage.fail("finishedBetween", null)
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_OPEN)
        h.settle()
        assertNull(h.state.message)
        assertEquals(3, h.storage.ranges.size)
        assertEquals(0, h.sink.sent)
    }

    @Test
    fun aBadFileFoundWhileSendingIsToldToSessionFlow() = historyTest { h ->
        h.several()
        h.storage.fail("finishedBetween", Kind.DAMAGED)
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(HistoryMessage.DAMAGED, h.state.message)
        assertEquals(Message.DAMAGED, h.rig.state.message)
    }

    @Test
    fun tooLongToCopyIsSaidAndCanBeShared() = historyTest { h ->
        h.reading("x".repeat(40_000))
        h.flow.copy(h.at, h.sink)
        h.settle()
        assertEquals(HistoryMessage.COPY_TOO_LONG, h.state.message)
        assertEquals(0, h.sink.sent)
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(1, h.sink.shared.size)
        assertNull(h.state.message)
    }

    @Test
    fun eachOutcomeHasItsMessageWhichGoesWithTheNextTap() = historyTest { h ->
        h.reading()
        fun after(outcome: ExportOutcome, tap: () -> Unit): HistoryMessage? {
            h.sink.outcome = outcome
            tap()
            h.settle()
            return h.state.message
        }
        val share = { h.flow.share(h.at, h.sink) }
        val copy = { h.flow.copy(h.at, h.sink) }
        assertEquals(HistoryMessage.CANNOT_SHARE, after(ExportOutcome.FAILED, share))
        assertEquals(HistoryMessage.CACHE_FULL, after(ExportOutcome.OUT_OF_SPACE, share))
        assertEquals(HistoryMessage.CANNOT_COPY, after(ExportOutcome.FAILED, copy))
        assertEquals(HistoryMessage.COPIED_OLDER, after(ExportOutcome.SENT_WITHOUT_MARK, copy))
        assertNull(after(ExportOutcome.SENT, copy))
    }

    @Test
    fun aSinkThatThrowsHasFailedAndItsErrorIsNotKept() = historyTest { h ->
        h.reading()
        h.sink.error = IllegalStateException("failed on marker-word-zq7")
        h.flow.share(h.at, h.sink)
        h.settle()
        assertEquals(HistoryMessage.CANNOT_SHARE, h.state.message)
        assertNull(h.state.underway)
        assertFalse("marker" in h.state.toString())
    }
}
