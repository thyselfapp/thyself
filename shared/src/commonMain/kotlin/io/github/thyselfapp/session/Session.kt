package io.github.thyselfapp.session

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlin.uuid.Uuid

// None of these types' toString holds what the user wrote.

data class Session(
    val id: String,
    val startedAt: Instant,
    val offset: UtcOffset,
    val mode: Mode,
    val finishedAt: Instant?,
    val notes: List<QuestionNotes>,
) {
    // The rules rely on these. A stored session that breaks one can't be read. No user text in the messages.
    init {
        require(notes.map { it.question } == Question.entries) { "Not the three questions in order" }
        val fragments = notes.flatMap { it.fragments }
        require(fragments.distinctBy { it.id }.size == fragments.size) { "Two fragments with one ID" }
        require(fragments.none { tidy(it.text).isEmpty() }) { "A blank fragment" }
        require(fragments.all { f -> f.answers.distinctBy { it.promptId }.size == f.answers.size }) {
            "Two answers to one prompt"
        }
    }

    /** From [startedAt] and [offset], never the device's current zone. */
    val date: LocalDate get() = startedAt.toLocalDateTime(offset.asTimeZone()).date
    val time: LocalTime get() = startedAt.toLocalDateTime(offset.asTimeZone()).time

    override fun toString() = "Session(id=$id, mode=$mode, finished=${finishedAt != null})"
}

data class QuestionNotes(val question: Question, val text: String, val fragments: List<Fragment>) {
    override fun toString() = "QuestionNotes($question, fragments=${fragments.size})"
}

data class Fragment(
    val id: String,
    val text: String,
    val chosen: Boolean,
    val answers: List<Answer>,
    val comesTo: String,
) {
    override fun toString() = "Fragment(id=$id, chosen=$chosen, answers=${answers.size})"
}

/** The ID is a string: a restored answer may have one this version doesn't know. */
data class Answer(val promptId: String, val promptText: String, val text: String) {
    override fun toString() = "Answer(promptId=$promptId)"
}

/** Instants are kept to the millisecond, so a session read back equals the one saved. */
internal fun Instant.roundedDownToMillisecond(): Instant =
    Instant.fromEpochSeconds(epochSeconds, nanosecondsOfSecond / NANOS_PER_MILLI * NANOS_PER_MILLI)

private const val NANOS_PER_MILLI = 1_000_000

fun startSession(questionTexts: Map<Question, String>, mode: Mode, startedAt: Instant, offset: UtcOffset) = Session(
    id = Uuid.random().toString(),
    startedAt = startedAt.roundedDownToMillisecond(),
    offset = offset,
    mode = mode,
    finishedAt = null,
    notes = Question.entries.map { QuestionNotes(it, questionTexts.getValue(it), emptyList()) },
)
