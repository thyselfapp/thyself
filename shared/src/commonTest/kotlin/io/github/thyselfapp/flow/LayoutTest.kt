package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.addFragment
import io.github.thyselfapp.session.choose
import io.github.thyselfapp.session.newSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

/** When the double-tap shield goes up: whenever something else can be under the finger. Invented words. */
class LayoutTest {
    private val session = newSession(Mode.SHORT)
    private val listing = writingOf(session, Step(Step.Kind.LISTING, Question.ANXIOUS))
    private val state = FlowState(screen = Screen.WRITING, writing = listing)

    private fun with(writing: Writing) = state.copy(writing = writing)

    @Test
    fun anotherStepIsAnotherLayout() {
        val next = writingOf(session, Step(Step.Kind.LISTING, Question.UPSET))
        assertNotEquals(state.layout, with(next).layout)
    }

    @Test
    fun anAddedFragmentIsAnotherLayout() {
        val added = session.addFragment(Question.ANXIOUS, "kettle")
        assertNotEquals(state.layout, with(writingOf(added, listing.step)).layout)
    }

    @Test
    fun choosingAFragmentIsAnotherLayout() {
        val added = session.addFragment(Question.ANXIOUS, "kettle")
        val step = Step(Step.Kind.UNPACKING, null)
        val id = added.notes.first().fragments.single().id
        val chosen = with(writingOf(added.choose(id), step))
        assertNotEquals(with(writingOf(added, step)).layout, chosen.layout)
        assertFalse("kettle" in chosen.layout.toString())
    }

    @Test
    fun aQuestionAnEditAndAnotherScreenAreOtherLayouts() {
        assertNotEquals(state.layout, state.copy(ask = Ask.FinishSession(listing.at)).layout)
        assertNotEquals(state.layout, with(listing.copy(listing = ListingField("", editing = "id"))).layout)
        assertNotEquals(state.layout, state.copy(screen = Screen.START).layout)
    }

    @Test
    fun aMessageComingOrGoingMovesWhatIsUnderIt() {
        val start = FlowState(screen = Screen.START)
        assertNotEquals(start.layout, start.copy(readFailed = true).layout)
        assertNotEquals(start.layout, start.copy(finished = true).layout)
    }

    @Test
    fun typingIsNotAndIsNotSaid() {
        val typed = with(listing.copy(listing = ListingField("kettle")))
        assertEquals(state.layout, typed.layout)
        val added = with(writingOf(session.addFragment(Question.ANXIOUS, "kettle"), listing.step))
        assertFalse("kettle" in added.layout.toString())
    }
}
