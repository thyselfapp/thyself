package io.github.thyselfapp.flow

import io.github.thyselfapp.flow.Step.Kind.LISTING
import io.github.thyselfapp.flow.Step.Kind.UNPACKING
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.answer
import io.github.thyselfapp.session.choose
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.shown
import io.github.thyselfapp.session.withFragment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StepsTest {
    private val a = Question.ANXIOUS
    private val u = Question.UPSET
    private val e = Question.EXCITED

    private fun listing(q: Question) = Step(LISTING, q)
    private fun unpacking(q: Question?) = Step(UNPACKING, q)

    @Test
    fun aFullSessionHasAListingAndAnUnpackingStepForEachQuestion() {
        assertEquals(
            listOf(listing(a), unpacking(a), listing(u), unpacking(u), listing(e), unpacking(e)),
            stepsOf(Mode.FULL),
        )
        assertEquals(listOf(listing(a), listing(u), listing(e), unpacking(null)), stepsOf(Mode.SHORT))
    }

    @Test
    fun unpackingStepsWithNothingToChooseFromArePassedOverBothWays() = test { rig ->
        rig.begin()
        assertEquals(listing(a), rig.w.step)
        assertEquals(listOf(listing(a), listing(u), listing(e)), rig.w.steps)
        rig.flow.next(rig.w.at)
        assertEquals(listing(u), rig.w.step)
        rig.flow.back(rig.w.at)
        assertEquals(listing(a), rig.w.step)
    }

    @Test
    fun fragmentsMakeTheirUnpackingStepReachableAndTheLastStepHasFinish() = test { rig ->
        rig.begin()
        rig.add("one")
        assertEquals(listOf(listing(a), unpacking(a), listing(u), listing(e)), rig.w.steps)
        rig.flow.next(rig.w.at)
        assertEquals(unpacking(a), rig.w.step)
        rig.flow.next(rig.w.at)
        rig.flow.next(rig.w.at)
        assertEquals(listing(e), rig.w.step)
        assertTrue(rig.w.isLast)
        rig.add("two")
        assertFalse(rig.w.isLast)
        assertEquals(unpacking(e), rig.w.steps.last())
        rig.flow.next(rig.w.at)
        assertTrue(rig.w.isLast)
        rig.flow.back(rig.w.at)
        rig.flow.editFragment(rig.w.at, rig.ids().last())
        rig.flow.removeEdited(rig.w.at)
        assertTrue(rig.w.isLast)
    }

    @Test
    fun theShortSessionHasOneUnpackingStepForAllThree() = test { rig ->
        rig.begin(Mode.SHORT)
        rig.add("one")
        rig.flow.next(rig.w.at)
        rig.flow.next(rig.w.at)
        assertEquals(listing(e), rig.w.step)
        assertFalse(rig.w.isLast)
        rig.flow.next(rig.w.at)
        assertEquals(unpacking(null), rig.w.step)
        assertTrue(rig.w.isLast)
    }

    @Test
    fun theShortSessionPassesOverItsUnpackingStepWithNothingToChooseAndGoesBackFromIt() = test { rig ->
        rig.begin(Mode.SHORT)
        assertEquals(listOf(listing(a), listing(u), listing(e)), rig.w.steps)
        rig.flow.next(rig.w.at)
        rig.flow.next(rig.w.at)
        assertTrue(rig.w.isLast)
        rig.add("one")
        rig.flow.next(rig.w.at)
        assertEquals(unpacking(null), rig.w.step)
        rig.flow.back(rig.w.at)
        assertEquals(listing(e), rig.w.step)
    }

    @Test
    fun nextOnTheLastStepDoesNothing() = test { rig ->
        rig.begin()
        rig.flow.next(rig.w.at)
        rig.flow.next(rig.w.at)
        val before = rig.state
        rig.flow.next(rig.w.at)
        assertEquals(before, rig.state)
    }

    @Test
    fun backOnTheFirstStepGoesToTheStartScreenAndContinueReturnsToTheSameStep() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.flow.next(rig.w.at)
        rig.flow.back(rig.w.at)
        rig.flow.back(rig.w.at)
        assertEquals(Screen.START, rig.state.screen)
        assertEquals(1, rig.session.notes.sumOf { it.fragments.size })
        rig.flow.next(rig.w.at) // The start screen has no steps: nothing happens.
        assertEquals(Screen.START, rig.state.screen)
        rig.flow.continueDraft(rig.session.id)
        assertEquals(Screen.WRITING, rig.state.screen)
        assertEquals(listing(a), rig.w.step)
        rig.flow.next(rig.w.at)
        rig.flow.next(rig.w.at)
        rig.flow.back(rig.w.at)
        rig.flow.back(rig.w.at)
        rig.flow.back(rig.w.at)
        rig.flow.continueDraft(rig.session.id)
        assertEquals(listing(a), rig.w.step)
    }

    private fun picksUp(session: Session, step: Step) = test { rig ->
        rig.storage.disk = session
        rig.load()
        assertEquals(step, rig.w.step, session.notes.toString())
        rig.flow.continueDraft(session.id)
        assertEquals(step, rig.w.step)
    }

    private fun Session.with(q: Question, text: String, chosen: Boolean = false, answered: Boolean = false): Session {
        val (s, id) = withFragment(q, text)
        val c = if (chosen || answered) s.choose(id) else s
        val answerPrompt = Prompt.entries.first { it.question == q && it.inShortMode }
        if (!answered) return c
        val written = c.answer(id, shown(answerPrompt), "words")
        return written.copy(
            notes = written.notes.map { n ->
                n.copy(fragments = n.fragments.map { f -> if (f.id == id) f.copy(chosen = false) else f })
            },
        )
    }

    @Test
    fun aFullDraftOpensAtItsLatestStepWithSomethingInIt() {
        assertEquals(listing(a), newSession().latestStep()) // Never kept, but the rule gives the first.
        picksUp(newSession().with(a, "x"), listing(a))
        picksUp(newSession().with(u, "x"), listing(u))
        picksUp(newSession().with(e, "x"), listing(e))
        picksUp(newSession().with(a, "x").with(e, "y"), listing(e))
        picksUp(newSession().with(a, "x", chosen = true), unpacking(a))
        picksUp(newSession().with(a, "x", chosen = true).with(u, "y"), listing(u))
        picksUp(newSession().with(a, "x").with(u, "y", chosen = true), unpacking(u))
        picksUp(newSession().with(u, "y", chosen = true).with(e, "z"), listing(e))
        picksUp(newSession().with(e, "z", chosen = true), unpacking(e))
    }

    @Test
    fun anUnchosenFragmentWithWritingCountsAsSomethingToUnpack() {
        picksUp(newSession().with(a, "x", answered = true), unpacking(a))
    }

    @Test
    fun aShortDraftOpensAtItsLatestStep() {
        picksUp(newSession(Mode.SHORT).with(a, "x"), listing(a))
        picksUp(newSession(Mode.SHORT).with(u, "x"), listing(u))
        picksUp(newSession(Mode.SHORT).with(a, "x").with(e, "y"), listing(e))
        picksUp(newSession(Mode.SHORT).with(u, "x", chosen = true), unpacking(null))
        picksUp(newSession(Mode.SHORT).with(e, "x", answered = true), unpacking(null))
    }
}
