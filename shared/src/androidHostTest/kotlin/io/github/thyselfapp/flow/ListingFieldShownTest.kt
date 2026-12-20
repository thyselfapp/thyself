package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.addFragment
import io.github.thyselfapp.session.newSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The rule the listing screen draws its field from, and typing is let in by. Invented words. */
class ListingFieldShownTest {
    private fun listing(question: Question, mode: Mode, fragments: Int = 0): Writing {
        var session = newSession(mode)
        repeat(fragments) { session = session.addFragment(question, "word $it") }
        return writingOf(session, Step(Step.Kind.LISTING, question))
    }

    @Test
    fun aFullSessionAlwaysHasTheField() {
        assertTrue(listing(Question.ANXIOUS, Mode.FULL).listingFieldShown)
        assertTrue(listing(Question.ANXIOUS, Mode.FULL, fragments = 4).listingFieldShown)
    }

    @Test
    fun aShortSessionHasItUntilTheQuestionHasItsFragment() {
        assertTrue(listing(Question.UPSET, Mode.SHORT).listingFieldShown)
        assertFalse(listing(Question.UPSET, Mode.SHORT, fragments = 1).listingFieldShown)
    }

    @Test
    fun changingAFragmentAlwaysHasIt() {
        val full = listing(Question.EXCITED, Mode.SHORT, fragments = 1)
        val id = full.session.notes.first { it.question == Question.EXCITED }.fragments.single().id
        assertTrue(full.copy(listing = ListingField("", editing = id)).listingFieldShown)
    }

    @Test
    fun anUnpackingStepNeverHasIt() {
        val session = newSession(Mode.FULL).addFragment(Question.ANXIOUS, "word")
        assertEquals(false, writingOf(session, Step(Step.Kind.UNPACKING, Question.ANXIOUS)).listingFieldShown)
    }
}
