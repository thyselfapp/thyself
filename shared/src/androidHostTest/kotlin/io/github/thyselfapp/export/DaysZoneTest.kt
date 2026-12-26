package io.github.thyselfapp.export

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.storage.HistoryEntry
import kotlinx.datetime.LocalDate
import kotlinx.datetime.UtcOffset
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

// Invented dates.
class DaysZoneTest {
    @Test
    fun theDevicesZoneDoesNotMatter() {
        val today = LocalDate(2026, 12, 20)
        val week = LocalDate(2026, 12, 14)
        // Both are on another date in some of the zones below than by their own offset.
        val entries = listOf(
            HistoryEntry.Finished("east", Instant.parse("2026-12-19T11:30:00Z"), UtcOffset.parse("+13:00"), Mode.FULL),
            HistoryEntry.Unreadable("utc", Instant.parse("2026-12-14T00:30:00Z")),
        )
        val saved = TimeZone.getDefault()
        try {
            for (zone in listOf("UTC", "Pacific/Honolulu", "Pacific/Auckland")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                assertEquals(Days(week, today, readable = 1, unreadable = 1), lastDays(count = 7, today, entries), zone)
                assertEquals(Days(week, today, readable = 1, unreadable = 1), allDays(entries), zone)
                assertEquals(Days(today, today, readable = 1, unreadable = 0), daysBetween(today, today, entries), zone)
            }
        } finally {
            TimeZone.setDefault(saved)
        }
    }
}
