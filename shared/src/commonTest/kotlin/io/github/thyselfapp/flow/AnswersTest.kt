package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Answer
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.answer
import io.github.thyselfapp.session.choose
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.withFragment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnswersTest {
    private fun Rig.unpack(mode: Mode, vararg words: String): List<String> {
        begin(mode)
        words.forEach { add(it) }
        flow.next(w.at)
        return ids()
    }

    @Test
    fun fullModeAllowsTwoChoicesAndShortModeMovesTheChoice() = test { rig ->
        val (a, b, c) = rig.unpack(Mode.FULL, "a", "b", "c")
        listOf(a, b, c).forEach { rig.flow.toggleChosen(rig.w.at, it) }
        assertEquals(listOf(true, true, false), rig.session.notes.first().fragments.map { it.chosen })
        rig.flow.toggleChosen(rig.w.at, a)
        rig.flow.toggleChosen(rig.w.at, c)
        assertEquals(listOf(false, true, true), rig.session.notes.first().fragments.map { it.chosen })
    }

    @Test
    fun shortModeChoosesOneOutOfAllThreeQuestions() = test { rig ->
        rig.begin(Mode.SHORT)
        rig.add("a")
        rig.flow.next(rig.w.at)
        rig.add("u")
        rig.flow.next(rig.w.at)
        rig.add("e")
        rig.flow.next(rig.w.at)
        val (a, u, e) = rig.ids()
        listOf(a, u, e).forEach { rig.flow.toggleChosen(rig.w.at, it) }
        assertEquals(listOf(e), rig.session.notes.flatMap { it.fragments }.filter { it.chosen }.map { it.id })
    }

    @Test
    fun anAnswerThatStartsWithASpaceOrANewLineKeepsItsFieldAsTyped() = test { rig ->
        val (a) = rig.unpack(Mode.FULL, "a")
        rig.flow.toggleChosen(rig.w.at, a)
        val key = FieldKey(a, Prompt.ANXIOUS_STEPS)
        for (text in listOf(" ", " leading", "\nnew line first", "  ", "")) {
            rig.flow.answer(rig.w.at, a, Prompt.ANXIOUS_STEPS, text)
            assertEquals(text, rig.w.text(key))
        }
        rig.flow.answer(rig.w.at, a, Prompt.ANXIOUS_STEPS, "  ")
        assertEquals(emptyList(), rig.session.fragments().single().answers) // The session drops a blank answer.
        assertEquals("  ", rig.w.text(key))
        rig.flow.comesTo(rig.w.at, a, " \nclosing")
        assertEquals(" \nclosing", rig.w.text(FieldKey(a, null)))
    }

    @Test
    fun answersAreOnlyForChosenFragmentsAndPromptsThatBelongToThem() = test { rig ->
        val (a) = rig.unpack(Mode.FULL, "a")
        rig.flow.answer(rig.w.at, a, Prompt.ANXIOUS_STEPS, "before choosing")
        rig.flow.toggleChosen(rig.w.at, a)
        rig.flow.answer(rig.w.at, a, Prompt.UPSET_BOTHERS, "wrong question")
        assertEquals(emptyList(), rig.session.fragments().single().answers)
        rig.flow.answer(rig.w.at, a, Prompt.ANXIOUS_OK, "right")
        assertEquals(
            listOf(Answer("anxious_ok", "Shown anxious_ok", "right")),
            rig.session.fragments().single().answers,
        )
    }

    @Test
    fun aShortSessionOffersOnlyItsOwnPrompts() = test { rig ->
        rig.begin(Mode.SHORT)
        rig.add("a")
        rig.flow.next(rig.w.at)
        rig.flow.next(rig.w.at)
        rig.flow.next(rig.w.at)
        val a = rig.ids().single()
        rig.flow.toggleChosen(rig.w.at, a)
        rig.flow.answer(rig.w.at, a, Prompt.ANXIOUS_OTHERS, "full only")
        assertEquals(emptyList(), rig.session.fragments().single().answers)
        rig.flow.answer(rig.w.at, a, Prompt.ANXIOUS_DANGERS, "short")
        assertEquals(1, rig.session.fragments().single().answers.size)
    }

    @Test
    fun anAnswerKeepsThePromptTextItWasWrittenUnder() = test { rig ->
        val (s, id) = newSession().withFragment(Question.ANXIOUS, "invented")
        val old = s.choose(
            id,
        ).answer(id, io.github.thyselfapp.session.ShownPrompt(Prompt.ANXIOUS_STEPS, "Older words?"), "first")
        rig.storage.disk = old
        rig.load()
        rig.flow.continueDraft(old.id)
        assertEquals("first", rig.w.text(FieldKey(id, Prompt.ANXIOUS_STEPS)))
        rig.flow.answer(rig.w.at, id, Prompt.ANXIOUS_STEPS, "second")
        assertEquals("Older words?", rig.session.fragments().single().answers.single().promptText)
        rig.flow.answer(rig.w.at, id, Prompt.ANXIOUS_DANGERS, "other")
        assertTrue(rig.session.fragments().single().answers.any { it.promptText == "Shown anxious_dangers" })
    }

    @Test
    fun choosingAndPuttingBackKeepsTheWritingAndSavesIt() = test { rig ->
        val (a) = rig.unpack(Mode.FULL, "a")
        rig.flow.toggleChosen(rig.w.at, a)
        rig.flow.answer(rig.w.at, a, Prompt.ANXIOUS_STEPS, "kept")
        rig.flow.toggleChosen(rig.w.at, a)
        rig.flow.toggleChosen(rig.w.at, a)
        rig.settle()
        assertEquals("kept", rig.storage.disk!!.fragments().single().answers.single().text)
    }

    private fun io.github.thyselfapp.session.Session.fragments() = notes.first().fragments
}
