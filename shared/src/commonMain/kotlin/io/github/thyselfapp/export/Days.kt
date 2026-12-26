package io.github.thyselfapp.export

import io.github.thyselfapp.storage.HistoryEntry
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** A choice of days to export, as the first and last date it reaches, and how many listed sessions are in it. */
data class Days(val from: LocalDate, val to: LocalDate, val readable: Int, val unreadable: Int)

// A session started in a zone further east can be dated after today. A later one is a wrong clock.
private const val DAYS_AHEAD = 2

/** The last [count] days, today included, and on to the newest session dated at most two days after today. */
fun lastDays(count: Int, today: LocalDate, entries: List<HistoryEntry>): Days? {
    val limit = today.plus(DatePeriod(days = DAYS_AHEAD))
    val newest = entries.map { it.date }.filter { it > today && it <= limit }.maxOrNull()
    return daysBetween(today.plus(DatePeriod(days = 1 - count)), newest ?: today, entries)
}

/** Every session listed, whatever its date. */
fun allDays(entries: List<HistoryEntry>): Days? {
    val dates = entries.map { it.date }
    return daysBetween(dates.minOrNull() ?: return null, dates.max(), entries)
}

/** The days from `from` to `to`, both included. Null if no listed session is in them. */
fun daysBetween(from: LocalDate, to: LocalDate, entries: List<HistoryEntry>): Days? {
    val inside = entries.filter { it.date in from..to }
    if (inside.isEmpty()) return null
    val unreadable = inside.count { it is HistoryEntry.Unreadable }
    return Days(from, to, inside.size - unreadable, unreadable)
}
