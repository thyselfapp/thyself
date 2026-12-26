package io.github.thyselfapp.export

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.storage.HistoryEntry
import kotlinx.datetime.LocalDate
import kotlinx.datetime.UtcOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

// Invented dates.
class DaysTest {
    private val today = LocalDate(2026, 12, 20)

    private fun finished(date: LocalDate, id: String = "f$date") =
        HistoryEntry.Finished(id, Instant.parse("${date}T12:00:00Z"), UtcOffset.ZERO, Mode.FULL)

    private fun unreadable(date: LocalDate) = HistoryEntry.Unreadable("u$date", Instant.parse("${date}T12:00:00Z"))

    private fun ahead(days: Int) = LocalDate.fromEpochDays(today.toEpochDays() + days)

    @Test
    fun theLastSevenDaysAreTodayAndTheSixBefore() {
        val entries = listOf(finished(ahead(-7)), finished(ahead(-6)), unreadable(ahead(-6)), finished(today))
        assertEquals(Days(ahead(-6), today, readable = 2, unreadable = 1), lastDays(7, today, entries))
    }

    @Test
    fun theLastThirtyDaysAreTodayAndTheTwentyNineBefore() {
        val entries = listOf(finished(ahead(-30)), finished(ahead(-29)), unreadable(ahead(-29)), finished(today))
        assertEquals(Days(ahead(-29), today, readable = 2, unreadable = 1), lastDays(30, today, entries))
    }

    @Test
    fun theLastDaysGoOnToTheNewestSessionAtMostTwoDaysAhead() {
        val entries = listOf(finished(today), finished(ahead(1)), finished(ahead(2)), finished(ahead(3)))
        assertEquals(Days(ahead(-6), ahead(2), readable = 3, unreadable = 0), lastDays(7, today, entries))
        assertEquals(Days(ahead(-6), ahead(1), 2, 0), lastDays(7, today, entries.take(2) + entries.last()))
    }

    @Test
    fun aSessionThreeDaysAheadIsOnlyInEverythingAndBetween() {
        val entries = listOf(finished(ahead(-1)), unreadable(ahead(3)))
        assertEquals(Days(ahead(-6), today, 1, 0), lastDays(7, today, entries))
        assertEquals(Days(ahead(-1), ahead(3), 1, 1), allDays(entries))
        assertEquals(Days(ahead(3), ahead(3), 0, 1), daysBetween(ahead(3), ahead(3), entries))
        assertNull(lastDays(30, today, listOf(finished(ahead(3)))))
    }

    @Test
    fun nothingInTheDaysIsNone() {
        assertNull(lastDays(7, today, emptyList()))
        assertNull(lastDays(7, today, listOf(finished(ahead(-7)))))
        assertNull(allDays(emptyList()))
        assertNull(daysBetween(ahead(-5), ahead(-3), listOf(finished(ahead(-6)), finished(ahead(-2)))))
    }

    @Test
    fun everythingIsFromTheOldestToTheNewest() {
        val entries = listOf(finished(ahead(-400)), unreadable(ahead(-3)), finished(ahead(-1)))
        assertEquals(Days(ahead(-400), ahead(-1), readable = 2, unreadable = 1), allDays(entries))
    }

    @Test
    fun betweenIncludesBothEnds() {
        val entries = listOf(finished(ahead(-6)), finished(ahead(-5)), unreadable(ahead(-4)), finished(ahead(-3)))
        assertEquals(Days(ahead(-5), ahead(-4), 1, 1), daysBetween(ahead(-5), ahead(-4), entries))
    }

    @Test
    fun aSessionIsOnItsOwnDateByItsOwnOffset() {
        val start = Instant.parse("2026-12-19T23:30:00Z")
        val east = HistoryEntry.Finished("east", start, UtcOffset(hours = 13), Mode.SHORT)
        val west = HistoryEntry.Finished("west", start, UtcOffset(hours = -11), Mode.SHORT)
        assertEquals(Days(today, today, 1, 0), daysBetween(today, today, listOf(east, west)))
        assertEquals(Days(ahead(-1), ahead(-1), 1, 0), daysBetween(ahead(-1), ahead(-1), listOf(east, west)))
    }
}
