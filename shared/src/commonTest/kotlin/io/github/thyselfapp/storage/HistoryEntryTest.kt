package io.github.thyselfapp.storage

import io.github.thyselfapp.export.clock
import io.github.thyselfapp.export.longDate
import io.github.thyselfapp.export.monthOf
import io.github.thyselfapp.session.Mode
import kotlinx.datetime.Month
import kotlinx.datetime.UtcOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class HistoryEntryTest {
    @Test
    fun aRowSaysTheDateAndTimeWhereItWasStarted() {
        val start = Instant.parse("2026-12-31T22:05:00Z")
        val entry = HistoryEntry.Finished("a", start, UtcOffset(hours = 3), Mode.FULL)
        assertEquals("Friday 1 January 2027", longDate(entry.date))
        assertEquals("01:05", entry.time.clock())
        assertEquals("Thursday 31 December 2026", longDate(HistoryEntry.Unreadable("b", start).date))
    }

    @Test
    fun aMonthIsNamedWithItsYear() {
        assertEquals("January 2027", monthOf(2027, Month.JANUARY))
        assertEquals("December 2026", monthOf(2026, Month.DECEMBER))
    }
}
