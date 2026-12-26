package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.storage.HistoryEntry
import kotlinx.datetime.Month
import kotlinx.datetime.UtcOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class HistoryMonthsTest {
    private fun at(text: String, id: String, offset: String = "Z") =
        HistoryEntry.Finished(id, Instant.parse(text), UtcOffset.parse(offset), Mode.SHORT)

    @Test
    fun monthsAndTheirRowsAreNewestFirstWhateverTheOrderGiven() {
        val entries = listOf(
            at("2025-12-30T10:00:00Z", "old"),
            at("2026-12-02T10:00:00Z", "dec2"),
            at("2026-11-15T10:00:00Z", "nov"),
            at("2026-12-20T10:00:00Z", "dec20"),
            HistoryEntry.Unreadable("broken", Instant.parse("2026-12-10T10:00:00Z")),
        )
        val months = entries.inMonths()
        assertEquals(
            listOf(2026 to Month.DECEMBER, 2026 to Month.NOVEMBER, 2025 to Month.DECEMBER),
            months.map { it.year to it.month },
        )
        assertEquals(listOf("dec20", "broken", "dec2"), months[0].rows.map { it.id })
        assertEquals(listOf("nov"), months[1].rows.map { it.id })
    }

    @Test
    fun aSessionIsInTheMonthOfItsOwnOffsetNotUtc() {
        val months = listOf(
            at("2026-11-30T23:30:00Z", "ahead", offset = "+02:00"),
            at("2026-12-01T00:30:00Z", "behind", offset = "-03:00"),
        ).inMonths()
        assertEquals(listOf(2026 to Month.DECEMBER, 2026 to Month.NOVEMBER), months.map { it.year to it.month })
        assertEquals(listOf("ahead"), months[0].rows.map { it.id })
    }

    @Test
    fun noEntriesAreNoMonths() {
        assertEquals(emptyList(), emptyList<HistoryEntry>().inMonths())
    }
}
