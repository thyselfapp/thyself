package io.github.thyselfapp.session

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.UtcOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class SessionTest {
    @Test
    fun startsEmptyWithThreeQuestionsInOrder() {
        val s = newSession()
        assertEquals(Question.entries, s.notes.map { it.question })
        assertEquals(texts.values.toList(), s.notes.map { it.text })
        assertTrue(s.isEmpty())
        assertNull(s.finishedAt)
        assertNotEquals(s.id, newSession().id)
    }

    @Test
    fun dateAndTimeComeFromTheOffset() {
        val at = Instant.parse("2026-12-07T11:30:00Z")
        val s = startSession(texts, Mode.FULL, at, UtcOffset(hours = 13))
        assertEquals(LocalDate(2026, 12, 8), s.date)
        assertEquals(LocalTime(0, 30), s.time)
        assertEquals(LocalDate(2026, 12, 7), s.copy(offset = UtcOffset.ZERO).date)
    }

    @Test
    fun promptsKeepTheSpecOrderAndIds() {
        assertEquals(14, Prompt.entries.size)
        assertEquals(7, Prompt.entries.count { it.question == Question.ANXIOUS })
        assertEquals(6, Prompt.entries.count { it.inShortMode })
        assertEquals(Prompt.UPSET_FRIEND, Prompt.fromId("upset_friend"))
        assertNull(Prompt.fromId("unknown"))
    }

    @Test
    fun aSessionThatBreaksTheRulesCannotBeMadeAndTheErrorHoldsNoText() {
        val marker = "MARKERWORD"
        val answer = Answer("p", marker, marker)
        val f = Fragment("a", marker, chosen = true, answers = listOf(answer), comesTo = marker)
        val good = newSession().notes
        val bad = listOf(
            good.drop(1),
            good.reversed(),
            good + QuestionNotes(Question.UPSET, marker, emptyList()),
            good.map { it.copy(fragments = listOf(f)) },
            listOf(good[0].copy(fragments = listOf(f.copy(text = " ")))) + good.drop(1),
            listOf(good[0].copy(fragments = listOf(f.copy(text = "\u0085")))) + good.drop(1),
            listOf(good[0].copy(fragments = listOf(f.copy(answers = listOf(answer, answer))))) + good.drop(1),
        )
        for (notes in bad) {
            val e = assertFailsWith<IllegalArgumentException> { newSession().copy(notes = notes) }
            assertFalse(e.toString().contains(marker))
        }
    }

    @Test
    fun noToStringHoldsText() {
        val marker = "MARKERWORD"
        val (s0, id) = startSession(texts.mapValues { marker }, Mode.FULL, t0, UtcOffset.ZERO)
            .withFragment(Question.UPSET, marker)
        val s = s0.choose(id).answer(id, ShownPrompt(Prompt.UPSET_BOTHERS, marker), marker).setComesTo(id, marker)
        val fragment = s.fragments(Question.UPSET).single()
        assertEquals(marker, fragment.answers.single().text)
        listOf(s, s.notes[1], fragment, fragment.answers.single()).forEach {
            assertFalse(it.toString().contains(marker), it.toString())
        }
    }
}
