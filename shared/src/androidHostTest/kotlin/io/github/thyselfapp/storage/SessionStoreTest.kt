package io.github.thyselfapp.storage

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.addFragment
import io.github.thyselfapp.session.answer
import io.github.thyselfapp.session.choose
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.setComesTo
import io.github.thyselfapp.session.shown
import io.github.thyselfapp.session.startSession
import io.github.thyselfapp.session.texts
import kotlinx.datetime.UtcOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class SessionStoreTest : StoreTest() {
    @Test
    fun everyFieldRoundTripsThroughAFile() {
        for (mode in Mode.entries) {
            for (finished in listOf(false, true)) {
                file.delete()
                val original = rich(mode).let { if (finished) it.finished() else it }
                val draft = original.copy(finishedAt = null)
                run {
                    store().start(draft)
                    if (finished) store().save(original)
                }
                assertEquals(original, run { store().session(original.id) })
            }
        }
    }

    @Test
    fun theNotesDocumentKeepsItsShape() {
        val s = newSession().withId("s1")
        val id = s.addFragment(Question.ANXIOUS, "the boiler", "f0")
        val written = id.choose("f0")
            .answer("f0", shown(Prompt.ANXIOUS_STEPS), "Ring the plumber.")
            .setComesTo("f0", "One phone call.")
        assertEquals(
            """[{"question":"anxious","text":"Anxious question","fragments":""" +
                """[{"id":"f0","text":"the boiler","chosen":true,""" +
                """"answers":[{"prompt":"anxious_steps","promptText":"Shown anxious_steps",""" +
                """"text":"Ring the plumber."}],""" +
                """"comesTo":"One phone call."}]},{"question":"upset","text":"Upset question","fragments":[]},""" +
                """{"question":"excited","text":"Excited question","fragments":[]}]""",
            encodeNotes(written.notes),
        )
    }

    @Test
    fun aHalfEmojiIsWrittenAsAnEscape() {
        val text = encodeNotes(rich().notes)
        assertTrue("\\ud83d" in text && "\uD83D\uDE00" in text)
        val lone = text.indices.filter { i ->
            text[i].isSurrogate() && !(text[i].isHighSurrogate() && text.getOrNull(i + 1)?.isLowSurrogate() == true) &&
                !(text[i].isLowSurrogate() && text.getOrNull(i - 1)?.isHighSurrogate() == true)
        }
        assertEquals(emptyList(), lone)
    }

    @Suppress("MagicNumber") // Sizes, positions and offsets that only this uses.
    @Test
    fun theTimesAreStoredToTheMillisecondAndTheOffsetAsSeconds() {
        val at = Instant.parse("2026-12-08T07:12:00.123456789Z")
        val s = startSession(texts, Mode.FULL, at, UtcOffset(hours = -3, minutes = -30))
        run { store().start(s) }
        val stored = rows("SELECT startedAtMillis, offsetSeconds FROM session") { listOf(it.getLong(1), it.getLong(2)) }
        assertEquals(listOf(s.startedAt.toEpochMilliseconds(), -12600L), stored.single())
        assertEquals(s, run { store().session(s.id) })
    }

    @Test
    fun draftIsTheUnfinishedSessionOrNull() {
        assertNull(run { store().draft() })
        val s = rich()
        run { store().start(s) }
        assertEquals(Draft.Open(s), run { store().draft() })
        run { store().save(s.finished()) }
        assertNull(run { store().draft() })
        assertNull(run { store().session("nope") })
    }

    @Test
    fun deleteOfNothingSucceeds() {
        run { store().delete("nope") }
    }
}
