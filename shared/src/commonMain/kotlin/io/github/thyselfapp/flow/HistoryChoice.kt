package io.github.thyselfapp.flow

import io.github.thyselfapp.export.Days
import io.github.thyselfapp.export.allDays
import io.github.thyselfapp.export.daysBetween
import io.github.thyselfapp.export.lastDays
import kotlinx.datetime.LocalDate

/** The choices of days to share, in the order they're shown. */
enum class Span { LAST_7, LAST_30, ALL, BETWEEN }

enum class RangeEnd { FROM, TO }

/** The choice on the page for sharing several. [from] and [to] are for [Span.BETWEEN], and kept while it isn't on. */
data class DaysChoice(
    val span: Span,
    val from: LocalDate,
    val to: LocalDate,
    /** The end whose dates are being shown to pick from. */
    val picking: RangeEnd? = null,
) {
    /** An end put past the other moves it along. */
    fun picked(end: RangeEnd, date: LocalDate) = when (end) {
        RangeEnd.FROM -> copy(from = date, to = maxOf(to, date), picking = null)
        RangeEnd.TO -> copy(from = minOf(from, date), to = date, picking = null)
    }
}

private const val WEEK = 7
private const val MONTH = 30

/** The days the choice covers now. They stay as they were while something is under way or a question is open. */
internal fun HistoryState.redated(today: LocalDate): HistoryState {
    if (choice == null || !idle) return this
    val entries = entries
    val days: Days? = when (choice.span) {
        Span.LAST_7 -> lastDays(WEEK, today, entries)
        Span.LAST_30 -> lastDays(MONTH, today, entries)
        Span.ALL -> allDays(entries)
        Span.BETWEEN -> daysBetween(choice.from, choice.to, entries)
    }
    return copy(days = days)
}
