package io.github.thyselfapp.export

import io.github.thyselfapp.session.Answer
import io.github.thyselfapp.session.Fragment
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.QuestionNotes
import io.github.thyselfapp.session.Session
import kotlinx.datetime.UtcOffset
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Instant

// Invented content, made to read as invented.

/** Copied from the spec ("The credit"). */
const val CREDIT = "Questions and prompts quoted, with small changes, from \"Philosophical Meditation\" by " +
    "The School of Life, https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/"

val questionTexts = listOf(
    "What am I presently anxious about?",
    "What am I presently upset about?",
    "What am I presently excited about?",
)

/** Reads export.xml itself, so the real wording is what's tested. Unescapes what Compose resources do. */
fun exportText(): ExportText {
    val file = File("src/commonMain/composeResources/values/export.xml")
    val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
    val values = (0 until doc.getElementsByTagName("string").length)
        .map { doc.getElementsByTagName("string").item(it) as Element }
        .associate { it.getAttribute("name") to it.textContent }
    fun v(name: String) = values.getValue("export_$name")
    return ExportText(
        title = v("title"),
        dateRange = v("date_range"),
        startedFull = v("started_full"),
        startedShort = v("started_short"),
        notFinished = v("not_finished"),
        introFull = v("intro_full"),
        introShort = v("intro_short"),
        rangeIntro = v("range_intro"),
        fragments = v("fragments"),
        nothingWritten = v("nothing_written"),
        unpacked = v("unpacked"),
        comesTo = v("comes_to"),
        sessionsMany = v("sessions_many"),
        sessionsOne = v("sessions_one"),
        sessionsNone = v("sessions_none"),
        credit = CREDIT,
    )
}

fun frag(
    id: String,
    text: String,
    chosen: Boolean = false,
    answers: List<Answer> = emptyList(),
    comesTo: String = "",
) = Fragment(id, text, chosen, answers, comesTo)

fun notes(question: Question, fragments: List<Fragment>) =
    QuestionNotes(question, questionTexts[question.ordinal], fragments)

@Suppress("LongParameterList")
fun session(
    id: String,
    startedAt: String,
    mode: Mode = Mode.FULL,
    offset: UtcOffset = UtcOffset.ZERO,
    finished: Boolean = true,
    anxious: List<Fragment> = emptyList(),
    upset: List<Fragment> = emptyList(),
    excited: List<Fragment> = emptyList(),
): Session {
    val start = Instant.parse(startedAt)
    return Session(
        id = id,
        startedAt = start,
        offset = offset,
        mode = mode,
        finishedAt = if (finished) start + kotlin.time.Duration.parse("PT20M") else null,
        notes = listOf(
            notes(Question.ANXIOUS, anxious),
            notes(Question.UPSET, upset),
            notes(Question.EXCITED, excited),
        ),
    )
}

val steps = "anxious_steps" to "What steps do you need to take?"
val dangers = "anxious_dangers" to "What are the real dangers?"
val bothers = "upset_bothers" to
    "What is it about these things that bothers you? Go into as much detail as possible."
val friend = "upset_friend" to "If this had happened to a friend, how would you advise them? What might you say?"
val missing = "excited_missing" to
    "This exciting thing holds a clue to what is missing in your life; what might be missing?"
val change = "excited_change" to "If this thing could try to change my life, what changes might it advise?"

fun answer(prompt: Pair<String, String>, text: String) = Answer(prompt.first, prompt.second, text)

val fullSession = session(
    id = "full",
    startedAt = "2026-12-08T07:12:00Z",
    anxious = listOf(
        frag(
            "a1",
            "the leaking tap",
            chosen = true,
            answers = listOf(
                answer(dangers, "The ceiling stain grows, and a plumber costs more later."),
                answer(steps, "Ring the plumber today.\nAsk for a quote before they come."),
            ),
            comesTo = "one phone call, and the fear is smaller than it felt.",
        ),
        frag("a2", "the spreadsheet", chosen = true),
        frag("a3", "the visit on Saturday", answers = listOf(answer(steps, "Buy biscuits."))),
    ),
    upset = listOf(
        frag(
            "u1",
            "a curt reply",
            chosen = true,
            answers = listOf(
                answer(bothers, "It felt like being brushed off.\n\nProbably it was just a busy morning."),
                answer(friend, "I'd tell them to ask, kindly, and not to guess."),
            ),
            comesTo = "I wanted to be answered, not agreed with.",
        ),
        frag("u2", "the noise upstairs"),
    ),
    excited = listOf(
        frag("e1", "a new bicycle"),
        frag("e2", "the lake in summer", chosen = true, comesTo = "more days outdoors."),
    ),
)

val shortSession = session(
    id = "short",
    startedAt = "2026-12-09T18:40:00Z",
    mode = Mode.SHORT,
    anxious = listOf(frag("a1", "the tax form", chosen = true, answers = listOf(answer(steps, "Find the receipts.")))),
    upset = listOf(frag("u1", "a cancelled plan")),
    excited = listOf(frag("e1", "the new bicycle")),
)

val draftSession = session(
    id = "draft",
    startedAt = "2026-12-10T21:05:00Z",
    finished = false,
    anxious = listOf(
        frag("a1", "the leaking tap", chosen = true, answers = listOf(answer(steps, "Ring the plumber."))),
    ),
)

val emptySession = session(id = "empty", startedAt = "2026-12-11T06:00:00Z")

val commaSession = session(
    id = "commas",
    startedAt = "2026-12-12T08:30:00Z",
    anxious = listOf(
        frag("a1", "the boiler, again", chosen = true, comesTo = "a call to the engineer."),
        frag("a2", "the report"),
        frag("a3", "money, mostly"),
    ),
    upset = listOf(frag("u1", "a curt reply"), frag("u2", "the noise upstairs")),
)

val unknownPromptSession = session(
    id = "unknown",
    startedAt = "2026-12-13T09:15:00Z",
    anxious = listOf(
        frag(
            "a1",
            "the leaking tap",
            chosen = true,
            answers = listOf(
                Answer("future_prompt_b", "A prompt from a later version?", "Second unknown."),
                answer(steps, "Ring the plumber."),
                Answer("future_prompt_a", "Another prompt from a later version?", "First unknown."),
            ),
        ),
    ),
)

val changedPromptSession = session(
    id = "changed",
    startedAt = "2026-12-14T07:45:00Z",
    anxious = listOf(
        frag(
            "a1",
            "the leaking tap",
            chosen = true,
            answers = listOf(Answer("anxious_steps", "What should you do first?", "Ring the plumber.")),
        ),
    ),
)

val rangeSessions = listOf(
    session(
        "r1",
        "2026-12-01T07:00:00Z",
        anxious = listOf(
            frag("a1", "the tax form", chosen = true, answers = listOf(answer(steps, "Find the receipts."))),
        ),
    ),
    session(
        "r2",
        "2026-12-05T19:30:00Z",
        mode = Mode.SHORT,
        upset = listOf(
            frag("u1", "a curt reply", chosen = true, answers = listOf(answer(bothers, "Being brushed off."))),
        ),
    ),
    session("r3", "2026-12-06T10:00:00Z", finished = false, anxious = listOf(frag("a1", "an unfinished worry"))),
    session(
        "r4",
        "2026-12-08T23:10:00Z",
        excited = listOf(frag("e1", "the lake in summer", chosen = true, comesTo = "more days outdoors.")),
    ),
    session("r5", "2026-12-09T08:00:00Z", anxious = listOf(frag("a1", "after the range"))),
    session("r0", "2026-11-30T08:00:00Z", anxious = listOf(frag("a1", "before the range"))),
)

/** By instant, x comes first; by date, y does. */
val offsetSessions = listOf(
    session(
        "x",
        "2026-12-07T23:30:00Z",
        offset = UtcOffset(hours = 2),
        anxious = listOf(frag("a1", "the early riser")),
    ),
    session(
        "y",
        "2026-12-08T01:00:00Z",
        offset = UtcOffset(hours = -5),
        anxious = listOf(frag("a1", "the evening one")),
    ),
)

/** The actual output goes to build/golden-actual, to look at when a golden file is missing or differs. */
fun checkGolden(name: String, actual: String) {
    File("build/golden-actual").apply { mkdirs() }.resolve("$name.md").writeText(actual)
    val stream = ExportText::class.java.getResourceAsStream("/testdata/export/$name.md")
    assertNotNull(stream, "No golden file $name.md. The actual output is in build/golden-actual.")
    assertEquals(stream.readBytes().toString(Charsets.UTF_8), actual, "Golden file $name.md")
}
