package io.github.thyselfapp.export

import io.github.thyselfapp.session.Session
import kotlinx.datetime.LocalDate
import kotlin.test.Test

class ExportRangeGoldenTest {
    private val text = exportText()

    private fun range(from: String, to: String, sessions: List<Session>) =
        renderRange(LocalDate.parse(from), LocalDate.parse(to), sessions, text)

    @Test
    fun bothModesAndADraftLeftOut() = checkGolden("range_both_modes", range("2026-12-01", "2026-12-08", rangeSessions))

    @Test
    fun oneDay() = checkGolden("range_one_day", range("2026-12-05", "2026-12-05", rangeSessions))

    @Test
    fun noSessions() = checkGolden("range_empty", range("2026-12-20", "2026-12-25", rangeSessions))

    @Test
    fun sessionsAtDifferentOffsetsAreOrderedByDate() =
        checkGolden("range_offsets", range("2026-12-07", "2026-12-08", offsetSessions))
}
