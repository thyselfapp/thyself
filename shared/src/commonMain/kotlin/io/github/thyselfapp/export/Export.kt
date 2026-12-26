package io.github.thyselfapp.export

import io.github.thyselfapp.session.Answer
import io.github.thyselfapp.session.Fragment
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.QuestionNotes
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.hasWriting
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month

/** One session as Markdown, laid out as in docs/PLAN.md. */
fun renderSession(session: Session, text: ExportText): String = buildString {
    val title = fill(text.title, longDate(session.date))
    append(sessionBody(session, text, level = 1, title = title, withIntro = true))
    append(footer(text))
}

/** The finished sessions dated from `from` to `to`, both included, oldest first, as one document. */
fun renderRange(from: LocalDate, to: LocalDate, sessions: List<Session>, text: ExportText): String {
    val picked = sessions
        .filter { it.finishedAt != null && it.date in from..to }
        .sortedWith(compareBy({ it.date }, { it.startedAt }))
    val dates = if (from == to) shortDate(from) else fill(text.dateRange, shortDate(from), shortDate(to))
    val count = when (picked.size) {
        0 -> text.sessionsNone
        1 -> text.sessionsOne
        else -> fill(text.sessionsMany, picked.size)
    }
    return buildString {
        append("# ").append(fill(text.title, dates)).append("\n\n")
        append(count).append("\n\n")
        append(text.rangeIntro).append("\n\n")
        for (session in picked) {
            val title = fill(text.title, longDate(session.date))
            append(sessionBody(session, text, level = 2, title = title, withIntro = false))
        }
        append(footer(text))
    }
}

private fun footer(text: ExportText) = "---\n${text.credit}\n"

/** Everything down to, and including, the blank line before the rule. Headings start at `level`. */
private fun sessionBody(session: Session, text: ExportText, level: Int, title: String, withIntro: Boolean) =
    buildString {
        append("#".repeat(level)).append(' ').append(title).append("\n\n")
        val started = if (session.mode == Mode.FULL) text.startedFull else text.startedShort
        append(fill(started, session.time.clock()))
        if (session.finishedAt == null) append(' ').append(text.notFinished)
        append("\n\n")
        if (withIntro) append(if (session.mode == Mode.FULL) text.introFull else text.introShort).append("\n\n")
        for (notes in session.notes.sortedBy { it.question }) append(questionBody(notes, text, level + 1))
    }

private fun questionBody(notes: QuestionNotes, text: ExportText, level: Int) = buildString {
    append("#".repeat(level)).append(' ').append(notes.question.ordinal + 1).append(". ")
    append(safeLine(notes.text)).append("\n\n")
    val fragments = notes.fragments
    when {
        fragments.isEmpty() -> append(text.nothingWritten).append("\n\n")

        fragments.any { ',' in normalizeLineBreaks(it.text) } -> {
            append(text.fragments)
            for (fragment in fragments) append("\n- ").append(safeListItem(fragment.text))
            append("\n\n")
        }

        else -> append(text.fragments).append(' ').append(
            fragments.joinToString(", ") {
                safeLine(it.text)
            },
        ).append("\n\n")
    }
    for (fragment in fragments.filter { it.chosen && it.hasWriting() }) append(unpacked(fragment, text, level + 1))
}

private fun unpacked(fragment: Fragment, text: ExportText, level: Int) = buildString {
    append("#".repeat(level)).append(' ').append(fill(text.unpacked, safeLine(fragment.text))).append("\n\n")
    val answers = orderedAnswers(fragment)
    for (answer in answers) {
        // With nothing but marks or spaces inside, the bold marks would make a rule.
        if (answer.promptText.any { it.isLetterOrDigit() }) {
            append("**").append(safeLine(answer.promptText)).append("**\n")
        }
        append(safeBlock(answer.text)).append("\n\n")
    }
    if (fragment.comesTo.isNotBlank()) {
        append("**").append(text.comesTo).append("** ").append(safeBlock(fragment.comesTo)).append("\n\n")
    }
}

/**
 * The answers with writing, in the order of the prompts, so a prompt's place doesn't depend on when it was
 * answered. A prompt this version doesn't know goes last, in the order stored.
 */
fun orderedAnswers(fragment: Fragment): List<Answer> {
    val known = Prompt.entries.map { it.id }
    return fragment.answers.filter { it.text.isNotBlank() }
        .sortedBy { known.indexOf(it.promptId).let { i -> if (i < 0) known.size else i } }
}

private val months = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)
private val days = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

private fun shortDate(d: LocalDate) = "${d.day} ${months[d.month.ordinal]} ${d.year}"

internal fun longDate(d: LocalDate) = "${days[d.dayOfWeek.ordinal]} ${shortDate(d)}"

/** "December 2026". */
internal fun monthOf(year: Int, month: Month) = "${months[month.ordinal]} $year"

internal fun LocalTime.clock() = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
