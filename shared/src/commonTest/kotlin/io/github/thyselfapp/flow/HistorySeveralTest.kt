package io.github.thyselfapp.flow

import io.github.thyselfapp.export.Days
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun december(day: Int) = LocalDate(2026, 12, day)

/** Choosing days. Today is 8 December 2026, and the sessions are invented. */
class HistorySeveralTest {
    private fun HistoryRig.several() {
        showList(finished("a"), finished("b", daysAgo = 3), finished("c", daysAgo = 20), finished("d", daysAgo = 100))
        flow.showSeveral(at)
    }

    @Test
    fun itOpensOnTheLastSevenDaysAndBackGoesToTheList() = historyTest { h ->
        h.several()
        assertEquals(HistoryPage.SEVERAL, h.state.page)
        assertEquals(Span.LAST_7, h.state.choice?.span)
        assertEquals(Days(december(2), december(8), 2, 0), h.state.days)
        h.flow.back(h.at)
        assertEquals(HistoryAt(HistoryPage.LIST, null), h.at)
    }

    @Test
    fun withNoSessionsThereIsNothingToOpen() = historyTest { h ->
        h.showList()
        h.flow.showSeveral(h.at)
        assertEquals(HistoryPage.LIST, h.state.page)
    }

    @Test
    fun eachChoiceCountsItsOwnDays() = historyTest { h ->
        h.several()
        val oldest = LocalDate(2026, 8, 30)
        h.flow.choose(h.at, Span.LAST_30)
        assertEquals(Days(LocalDate(2026, 11, 9), december(8), 3, 0), h.state.days)
        h.flow.choose(h.at, Span.ALL)
        assertEquals(Days(oldest, december(8), 4, 0), h.state.days)
        h.flow.choose(h.at, Span.BETWEEN)
        assertEquals(Days(oldest, december(8), 4, 0), h.state.days)
    }

    @Test
    fun anEndPutPastTheOtherMovesItAlong() = historyTest { h ->
        h.several()
        h.flow.choose(h.at, Span.BETWEEN)
        h.flow.pick(h.at, RangeEnd.TO)
        assertEquals(RangeEnd.TO, h.state.choice?.picking)
        h.flow.picked(h.at, LocalDate(2026, 11, 18))
        assertEquals(LocalDate(2026, 11, 18), h.state.choice?.to)
        h.flow.pick(h.at, RangeEnd.FROM)
        h.flow.picked(h.at, december(5))
        assertEquals(Days(december(5), december(5), 1, 0), h.state.days)
        h.flow.pick(h.at, RangeEnd.TO)
        h.flow.picked(h.at, LocalDate(2026, 8, 30))
        assertEquals(Days(LocalDate(2026, 8, 30), LocalDate(2026, 8, 30), 1, 0), h.state.days)
        assertNull(h.state.choice?.picking)
    }

    @Test
    fun theDatesToPickAreTheListsNewestFirstEachOnce() = historyTest { h ->
        h.showList(finished("a"), finished("a2"), finished("b", daysAgo = 3))
        assertEquals(listOf(december(8), december(5)), h.state.dates)
    }

    @Test
    fun backFromPickingADateKeepsTheChoice() = historyTest { h ->
        h.several()
        h.flow.choose(h.at, Span.BETWEEN)
        val before = h.state
        h.flow.pick(h.at, RangeEnd.FROM)
        h.flow.back(h.at)
        assertEquals(before, h.state)
    }

    @Test
    fun datesAreOnlyPickedBetweenTwoDates() = historyTest { h ->
        h.several()
        val before = h.state
        h.flow.pick(h.at, RangeEnd.FROM)
        h.flow.picked(h.at, december(5))
        assertEquals(before, h.state)
    }

    @Test
    fun aTapDrawnForAnotherChoiceDoesNothing() = historyTest { h ->
        h.several()
        val old = h.at
        h.flow.choose(h.at, Span.ALL)
        val before = h.state
        h.flow.choose(old, Span.LAST_30)
        h.flow.share(old, h.sink)
        h.settle()
        assertEquals(before, h.state)
        assertEquals(0, h.sink.sent)
    }

    @Test
    fun theCountFollowsTheListAndTheDay() = historyTest { h ->
        h.several()
        h.storage.show(listOf(finished("a")))
        h.settle()
        assertEquals(1, h.state.days?.readable)
        h.today = december(9)
        h.flow.watch(false)
        h.flow.watch(true)
        assertEquals(december(3), h.state.days?.from)
    }

    @Test
    fun aListThatFailedIsSaidHereToo() = historyTest { h ->
        h.several()
        h.storage.end(Kind.OTHER)
        h.settle()
        assertEquals(HistoryMessage.CANNOT_OPEN, h.state.message)
        h.storage.show(listOf(finished("a")))
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_OPEN)
        h.settle()
        assertNull(h.state.message)
        assertEquals(1, h.state.days?.readable)
    }
}
