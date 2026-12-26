package io.github.thyselfapp.export

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExportSendingTest {
    @Test
    fun theLimitIs40000UnitsAndAnEmojiIsTwo() {
        assertTrue(withinExportLimit("a".repeat(40_000)))
        assertFalse(withinExportLimit("a".repeat(40_001)))
        assertTrue(withinExportLimit("\uD83D\uDE00".repeat(20_000)))
        assertFalse(withinExportLimit("\uD83D\uDE00".repeat(20_000) + "a"))
        assertTrue(withinExportLimit(""))
    }

    @Test
    fun fileNamesAreDatesInIsoFormat() {
        val day = LocalDate(2026, 12, 8)
        assertEquals("thyself-2026-12-08.md", exportFileName(day))
        assertEquals("thyself-2026-12-08-unfinished.md", exportFileName(day, unfinished = true))
        assertEquals("thyself-2026-12-01-to-2026-12-08.md", exportFileName(LocalDate(2026, 12, 1), day))
    }

    @Test
    fun aRangeOfOneDayHasTheSingleName() {
        val day = LocalDate(2026, 1, 2)
        assertEquals("thyself-2026-01-02.md", exportFileName(from = day, to = day))
    }

    @Test
    fun anUnfinishedRangeIsRefused() {
        assertFailsWith<IllegalArgumentException> {
            exportFileName(LocalDate(2026, 12, 1), LocalDate(2026, 12, 8), unfinished = true)
        }
    }
}
