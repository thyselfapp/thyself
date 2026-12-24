package io.github.thyselfapp.flow

import io.github.thyselfapp.flow.Step.Kind.LISTING
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.withFragment
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.datetime.LocalDate
import kotlinx.datetime.UtcOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuardsTest {
    @Test
    fun startingWaitsForTheFileAndThenOffersBothModes() = test { rig ->
        rig.storage.hold("draft")
        rig.flow.load()
        rig.settle()
        assertEquals(Screen.LOADING, rig.state.screen)
        assertFalse(rig.state.canStart)
        rig.flow.start(Mode.FULL)
        rig.settle()
        assertNull(rig.state.writing)
        rig.storage.release("draft")
        rig.settle()
        assertTrue(rig.state.canStart)
        assertEquals(listOf("draft"), rig.storage.calls)
    }

    @Test
    fun aSessionIsStartedOnceEvenIfTappedTwiceAndTheStoreHasIt() = test { rig ->
        rig.load()
        rig.storage.hold("start")
        rig.flow.start(Mode.FULL)
        rig.flow.start(Mode.SHORT)
        rig.settle()
        assertEquals(Underway.STARTING, rig.state.underway)
        rig.storage.release("start")
        rig.settle()
        assertEquals(Mode.FULL, rig.session.mode)
        assertEquals(rig.session, rig.storage.disk)
        assertEquals(1, rig.storage.calls.count { it == "start" })
    }

    @Test
    fun theOffsetIsAskedForWhenASessionStartsNotBefore() = test { rig ->
        rig.load()
        rig.offset = UtcOffset(hours = 13)
        rig.flow.start(Mode.SHORT)
        rig.settle()
        assertEquals(UtcOffset(hours = 13), rig.session.offset)
    }

    @Test
    fun aFailedStartLeavesTheStartScreenAndStartingAgainWorks() = test { rig ->
        rig.load()
        rig.storage.fail("start", Kind.OTHER)
        rig.flow.start(Mode.SHORT)
        rig.settle()
        assertNull(rig.state.underway)
        assertTrue(rig.state.canStart)
        assertNull(rig.state.writing)
        rig.storage.fail("start", null)
        rig.flow.start(Mode.SHORT)
        rig.settle()
        assertEquals(Screen.WRITING, rig.state.screen)
    }

    @Test
    fun aFileThatCantBeReadOffersNothingToStart() = test { rig ->
        rig.storage.fail("draft", Kind.OTHER)
        rig.load()
        assertTrue(rig.state.readFailed)
        assertFalse(rig.state.canStart)
        rig.storage.fail("draft", null)
        rig.load()
        assertTrue(rig.state.canStart)
    }

    @Test
    fun anUnreadableDraftIsShownAndNothingIsOfferedToStart() = test { rig ->
        rig.storage.unreadable = "bad-id"
        rig.load()
        assertEquals("bad-id", rig.state.unreadableDraft)
        assertFalse(rig.state.canStart)
    }

    @Test
    fun aHeldSessionMeansNoNewOneCanBeStartedAndContinuingReadsNothingAgain() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.flow.back(rig.w.at)
        assertFalse(rig.state.canStart)
        rig.flow.start(Mode.SHORT)
        rig.settle()
        assertEquals(Mode.FULL, rig.session.mode)
        rig.storage.fail("save", Kind.OTHER)
        val id = rig.session.id
        rig.flow.continueDraft(id)
        rig.add("two")
        rig.settle()
        rig.storage.fail("save", null)
        rig.flow.addOrSave(rig.w.at) // Nothing typed, nothing to add: the held session is the one on screen.
        assertEquals(id, rig.session.id)
        assertEquals(1, rig.storage.calls.count { it == "draft" })
    }

    @Test
    fun anEmptySessionIsDeletedOnLeavingWithoutAQuestion() = test { rig ->
        rig.begin()
        rig.flow.back(rig.w.at)
        assertEquals(Underway.DELETING, rig.state.underway)
        rig.settle()
        assertNull(rig.state.writing)
        assertNull(rig.storage.disk)
        assertNull(rig.state.ask)
        assertTrue(rig.state.canStart)
    }

    @Test
    fun anEmptySessionStaysHeldIfItsDeleteFailsAndNothingIsSaid() = test { rig ->
        rig.begin()
        rig.storage.fail("delete", Kind.OTHER)
        rig.flow.back(rig.w.at)
        rig.settle()
        assertEquals(Screen.START, rig.state.screen)
        assertTrue(rig.state.writing != null)
        assertFalse(rig.state.canStart)
        assertTrue(rig.storage.disk != null)
    }

    @Test
    fun anEmptySessionFoundInTheFileIsDeletedAndKeptOnlyIfThatFails() = test { rig ->
        rig.storage.disk = newSession()
        rig.load()
        assertNull(rig.storage.disk)
        assertNull(rig.state.writing)
        assertTrue(rig.state.canStart)

        val other = Rig(this)
        other.storage.disk = newSession()
        other.storage.fail("delete", Kind.OTHER)
        other.load()
        assertTrue(other.state.writing != null)
    }

    @Test
    fun aSessionFoundInTheFileIsOffered() = test { rig ->
        rig.storage.disk = newSession().withFragment(Question.ANXIOUS, "invented").first
        rig.load()
        assertEquals(Screen.START, rig.state.screen)
        assertEquals(rig.storage.disk, rig.state.writing?.session)
        assertEquals(LocalDate(2026, 12, 8), rig.session.date)
    }

    @Test
    fun aFinishDrawnBeforeItTurnedIntoNextDoesNothing() = test { rig ->
        rig.begin()
        repeat(2) { rig.flow.next(rig.w.at) }
        val at = rig.w.at
        assertTrue(rig.w.isLast)
        rig.add("one") // Now there's something to unpack.
        assertFalse(rig.w.isLast)
        rig.flow.finish(at)
        assertNull(rig.state.ask)
        assertEquals(at, rig.w.at)
    }

    @Test
    fun continuingUsesTheSameSaverSoWritesStayOneAtATime() = test { rig ->
        rig.begin()
        rig.storage.hold("save")
        rig.add("one")
        rig.settle()
        rig.flow.back(rig.w.at)
        rig.flow.continueDraft(rig.session.id)
        rig.add("two")
        rig.settle()
        assertEquals(1, rig.storage.calls.count { it == "save" })
        rig.storage.release("save")
        rig.settle()
        assertEquals(rig.session, rig.storage.disk)
    }

    @Test
    fun aSessionThatIsNotOnDiskIsOfferedAndNoOtherCanBeStarted() = test { rig ->
        rig.begin()
        rig.storage.fail("save", Kind.OTHER)
        rig.add("one")
        rig.settle()
        rig.flow.back(rig.w.at)
        rig.settle()
        val held = rig.session
        assertTrue(rig.storage.disk != held)
        assertFalse(rig.state.canStart)
        rig.flow.start(Mode.SHORT)
        rig.load() // The file has an older version: it isn't read over the one held.
        assertEquals(held, rig.session)
        rig.flow.continueDraft(held.id)
        assertEquals(Screen.WRITING, rig.state.screen)
        assertEquals(held, rig.session)
    }

    @Test
    fun aTapDrawnForAnotherFragmentDoesNothing() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.add("two")
        val (one, two) = rig.ids()
        val adding = rig.w.at
        rig.flow.editFragment(adding, one)
        val changingOne = rig.w.at
        rig.flow.editFragment(changingOne, two)
        val before = rig.state
        for (at in listOf(adding, changingOne)) {
            rig.flow.removeEdited(at)
            rig.flow.cancelEdit(at)
            rig.flow.addOrSave(at)
            rig.flow.listingTextChanged(at, "late")
        }
        assertEquals(before, rig.state)
        rig.flow.removeEdited(rig.w.at)
        assertEquals(listOf(one), rig.ids())
    }

    @Test
    fun openingAgainOnceItIsKnownDoesNothing() = test { rig ->
        rig.storage.unreadable = "u1"
        rig.load()
        rig.flow.deleteDraft("u1")
        val asking = rig.state
        rig.flow.load() // The phone was turned.
        assertEquals(asking, rig.state)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        val before = rig.state
        assertTrue(before.canStart)
        rig.flow.load()
        assertEquals(before, rig.state)
    }

    @Test
    fun aTapForAnotherStepOrSessionDoesNothing() = test { rig ->
        rig.begin()
        rig.add("one")
        val at = rig.w.at
        val before = rig.state
        rig.flow.next(at.copy(step = Step(LISTING, Question.UPSET)))
        rig.flow.next(at.copy(sessionId = "another"))
        rig.flow.listingTextChanged(at.copy(sessionId = "another"), "x")
        rig.flow.editFragment(at.copy(sessionId = "another"), rig.ids().first())
        assertEquals(before, rig.state)
        rig.flow.next(at)
        val moved = rig.state
        rig.flow.next(at) // A second quick tap, drawn for the step that's gone.
        rig.flow.back(at)
        assertEquals(moved, rig.state)
    }

    @Test
    fun whileAQuestionIsOpenOrSomethingIsUnderWayNothingBehindItChanges() = test { rig ->
        rig.begin()
        rig.add("one")
        val id = rig.ids().first()
        rig.flow.next(rig.w.at)
        rig.flow.toggleChosen(rig.w.at, id)
        rig.flow.comesTo(rig.w.at, id, "w")
        rig.flow.back(rig.w.at)
        rig.flow.editFragment(rig.w.at, id)
        rig.flow.removeEdited(rig.w.at)
        val asked = rig.state
        assertTrue(asked.ask != null)
        rig.flow.next(rig.w.at)
        rig.flow.back(rig.w.at)
        rig.flow.listingTextChanged(rig.w.at, "typing")
        rig.flow.addOrSave(rig.w.at)
        rig.flow.cancelEdit(rig.w.at)
        rig.flow.appBackgrounded()
        rig.flow.removeEdited(rig.w.at)
        assertEquals(asked, rig.state)
        rig.flow.reply(Ask.RemoveFragment(rig.w.at, "another"), yes = true)
        assertEquals(asked, rig.state)

        rig.flow.reply(asked.ask, yes = false)
        rig.flow.cancelEdit(rig.w.at)
        rig.flow.back(rig.w.at) // Leaves, with something held.
        assertEquals(Screen.START, rig.state.screen)
    }

    @Test
    fun whileADeleteIsUnderWayTypingAndBackAndTheBackgroundDoNothing() = test { rig ->
        rig.begin()
        rig.storage.hold("delete")
        rig.flow.back(rig.w.at)
        assertEquals(Underway.DELETING, rig.state.underway)
        val before = rig.state
        rig.flow.listingTextChanged(rig.w.at, "late")
        rig.flow.back(rig.w.at)
        rig.flow.next(rig.w.at)
        rig.flow.appBackgrounded()
        rig.flow.continueDraft(rig.session.id)
        assertEquals(before, rig.state)
        rig.storage.release("delete")
        rig.settle()
        assertNull(rig.state.writing)
    }

    @Test
    fun noToStringHoldsTheUsersWords() = test { rig ->
        rig.begin()
        rig.add("$INVENTED fragment")
        rig.type("$INVENTED field")
        val id = rig.ids().first()
        assertEquals("$INVENTED field", rig.w.listing.text)
        val typing = listOf(rig.state, rig.w, rig.w.listing).map { it.toString() }
        rig.flow.next(rig.w.at)
        rig.flow.toggleChosen(rig.w.at, id)
        rig.flow.answer(rig.w.at, id, Prompt.ANXIOUS_STEPS, "$INVENTED answer")
        rig.flow.comesTo(rig.w.at, id, "$INVENTED closing")
        rig.settle()
        val shown = listOf(rig.state, rig.state.writing, rig.w.typed, rig.w.listing, rig.w.at, rig.state.ask).map {
            it.toString()
        }
        (typing + shown).forEach { assertFalse(INVENTED in it, it) }
        assertEquals("$INVENTED closing", rig.w.text(FieldKey(id, null))) // They're there, only not in the text.
    }

    @Test
    fun aSessionJustStartedOrReadIsNotWrittenAgain() = test { rig ->
        rig.begin()
        rig.settle()
        assertEquals(listOf("draft", "start"), rig.storage.calls)
        val other = Rig(this)
        other.storage.disk = newSession().withFragment(Question.EXCITED, "invented").first
        other.load()
        other.settle()
        assertEquals(listOf("draft"), other.storage.calls)
    }
}
