package io.github.thyselfapp.session

import kotlinx.datetime.UtcOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class RoundingTest {
    private fun startedAt(at: Instant) = startSession(texts, Mode.FULL, at, UtcOffset.ZERO).startedAt

    @Test
    fun startRoundsDownToTheMillisecond() {
        assertEquals(
            Instant.parse("2026-12-08T07:12:00.123Z"),
            startedAt(Instant.parse("2026-12-08T07:12:00.123999999Z")),
        )
        assertEquals(t0, startedAt(t0))
    }

    @Test
    fun finishRoundsDownToTheMillisecond() {
        val finished = newSession().finish(Instant.parse("2026-12-08T07:30:00.999999999Z"))
        assertEquals(Instant.parse("2026-12-08T07:30:00.999Z"), finished.finishedAt)
    }

    @Test
    fun beforeTheEpochItStillRoundsDown() {
        // 1.5 ms before the epoch is in the millisecond that starts 2 ms before it.
        assertEquals(Instant.fromEpochSeconds(-1, 998_000_000), startedAt(Instant.fromEpochSeconds(-1, 998_500_000)))
    }
}
