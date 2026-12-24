package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Each row of the table: what's shown, when it goes, which comes first, and what Try again does. */
class MessagesTest {
    private fun Rig.writing() {
        begin()
        add("an invented worry")
        settle()
    }

    @Test
    fun aFailedSaveShowsFromFailedUntilSavedAndNotInBetween() = test { rig ->
        rig.writing()
        rig.storage.fail("save", Kind.OTHER)
        rig.add("two")
        rig.settle()
        assertEquals(Message.NOT_SAVED, rig.state.message)
        rig.storage.fail("save", null)
        rig.storage.hold("save")
        rig.add("three")
        rig.settle()
        assertEquals(Message.NOT_SAVED, rig.state.message) // Saving: no flicker.
        rig.storage.release("save")
        rig.settle()
        assertNull(rig.state.message)
    }

    @Test
    fun aFullDiskHasItsOwnMessageAndTryAgainRetriesTheSave() = test { rig ->
        rig.writing()
        rig.storage.fail("save", Kind.FULL)
        rig.add("two")
        rig.settle()
        assertEquals(Message.NOT_SAVED_FULL, rig.state.message)
        rig.storage.fail("save", null)
        rig.flow.tryAgain(Message.NOT_SAVED_FULL)
        rig.settle()
        assertNull(rig.state.message)
        assertEquals(rig.session, rig.storage.disk)
    }

    @Test
    fun theSaveMessageStaysOnTheStartScreenIfTheUserGoesBack() = test { rig ->
        rig.writing()
        rig.storage.fail("save", Kind.OTHER)
        rig.add("two")
        rig.flow.back(rig.w.at)
        rig.settle()
        assertEquals(Screen.START, rig.state.screen)
        assertEquals(Message.NOT_SAVED, rig.state.message)
    }

    @Test
    fun aSessionThatIsGoneFromTheFileIsPutBackWithAStartAndASaverThatGoesOnSaving() = test { rig ->
        rig.writing()
        rig.storage.disk = null
        rig.add("two")
        rig.settle()
        assertEquals(Message.NOT_SAVED, rig.state.message)
        rig.flow.tryAgain(Message.NOT_SAVED)
        rig.settle()
        assertNull(rig.state.message)
        assertEquals(rig.session, rig.storage.starts.last())
        rig.add("three")
        rig.settle()
        assertEquals(rig.session, rig.storage.disk)
    }

    @Test
    fun puttingBackThatFailsStaysAndCanBeTriedAgain() = test { rig ->
        rig.writing()
        rig.storage.disk = null
        rig.add("two")
        rig.settle()
        rig.storage.fail("start", Kind.FULL)
        rig.flow.tryAgain(Message.NOT_SAVED)
        rig.settle()
        assertEquals(Message.NOT_SAVED_FULL, rig.state.message)
        rig.storage.fail("start", null)
        rig.flow.tryAgain(Message.NOT_SAVED_FULL)
        rig.settle()
        assertNull(rig.state.message)
        assertEquals(rig.session, rig.storage.disk)
    }

    @Test
    fun startingThatFailsIsSaidAndTryAgainStartsTheSameMode() = test { rig ->
        rig.load()
        rig.storage.fail("start", Kind.OTHER)
        rig.flow.start(Mode.SHORT)
        rig.settle()
        assertEquals(Message.CANNOT_START, rig.state.message)
        rig.storage.fail("start", null)
        rig.flow.tryAgain(Message.CANNOT_START)
        rig.settle()
        assertEquals(Mode.SHORT, rig.session.mode)
        assertNull(rig.state.message)
    }

    @Test
    fun openingThatFailsIsSaidOffersNothingAndTryAgainOpens() = test { rig ->
        rig.storage.fail("draft", Kind.FULL)
        rig.load()
        assertEquals(Message.CANNOT_OPEN, rig.state.message)
        assertFalse(rig.state.canStart)
        rig.storage.fail("draft", null)
        rig.flow.tryAgain(Message.CANNOT_OPEN)
        rig.settle()
        assertNull(rig.state.message)
        assertTrue(rig.state.canStart)
    }

    @Test
    fun aNewerFileIsSaidWithNothingToTap() = test { rig ->
        rig.storage.fail("draft", Kind.NEWER)
        rig.load()
        assertEquals(Message.NEWER, rig.state.message)
        rig.flow.tryAgain(Message.NEWER)
        rig.settle()
        assertEquals(listOf("draft"), rig.storage.calls)
        assertFalse(rig.state.canStart)
    }

    @Test
    fun aDamagedFileOnOpeningIsSaidAndOnlyANewFileHelps() = test { rig ->
        rig.storage.damaged = true
        rig.load()
        assertEquals(Message.DAMAGED, rig.state.message)
        assertFalse(rig.state.canStart)
        rig.flow.startNewFile(null)
        assertEquals(Ask.NewFile(null, carries = false), rig.state.ask)
        rig.flow.reply(rig.state.ask!!, yes = false)
        assertEquals(0, rig.storage.asides)
        rig.flow.startNewFile(null)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(1, rig.storage.asides)
        assertNull(rig.state.message)
        assertTrue(rig.state.canStart)
    }

    @Test
    fun aDamagedFileFoundWhileDeletingAnEmptySessionOnOpeningIsSaid() = test { rig ->
        rig.begin()
        rig.storage.fail("delete", Kind.DAMAGED)
        val next = Rig(this, rig.storage) // The app starts again.
        next.load()
        assertEquals(Message.DAMAGED, next.state.message)
        assertFalse(next.state.canStart)
    }

    @Test
    fun aDamagedFileFoundWhileStartingIsSaidAsDamaged() = test { rig ->
        rig.load()
        rig.storage.damaged = true
        rig.flow.start(Mode.FULL)
        rig.settle()
        assertEquals(Message.DAMAGED, rig.state.message)
        assertFalse(rig.state.canStart)
    }

    @Test
    fun anUnreadableDraftHasItsMessage() = test { rig ->
        rig.storage.unreadable = "x"
        rig.load()
        assertEquals(Message.DRAFT_UNREADABLE, rig.state.message)
    }

    /** Every message shown while [body] runs, however short. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun TestScope.shown(rig: Rig, body: () -> Unit): List<Message> {
        val seen = mutableListOf<Message>()
        val following = launch(UnconfinedTestDispatcher(testScheduler)) {
            rig.flow.state.map { it.message }.distinctUntilChanged().collect { m -> m?.let { seen += it } }
        }
        body()
        rig.settle()
        following.cancel()
        return seen
    }

    @Test
    fun aFailedFinishOrDeleteNeverSaysTheWritingIsntSavedEvenForAMoment() = test { rig ->
        rig.writing()
        rig.settle()
        rig.storage.fail("save", Kind.OTHER)
        val finish = shown(rig) {
            rig.finish()
            rig.flow.reply(rig.state.ask!!, yes = true)
        }
        assertEquals(listOf(Message.CANNOT_FINISH), finish)
        rig.storage.fail("save", null)
        assertEquals(listOf(Message.CANNOT_FINISH), shown(rig) { rig.add("more") })
        rig.storage.fail("delete", Kind.OTHER)
        rig.flow.back(rig.w.at)
        while (rig.state.screen == Screen.WRITING) rig.flow.back(rig.w.at)
        val delete = shown(rig) {
            rig.flow.deleteDraft(rig.session.id)
            rig.flow.reply(rig.state.ask!!, yes = true)
        }
        assertEquals(listOf(Message.CANNOT_DELETE), delete)
    }

    @Test
    fun anEmptySessionThatCantBeDeletedSaysNothingEvenForAMoment() = test { rig ->
        rig.begin()
        rig.storage.fail("delete", Kind.OTHER)
        assertEquals(emptyList(), shown(rig) { rig.flow.back(rig.w.at) })
        val other = Rig(this)
        other.storage.disk = rig.session
        other.storage.fail("delete", Kind.OTHER)
        assertEquals(emptyList(), shown(other) { other.flow.load() })
    }

    @Test
    fun writingThatIsntSavedIsStillSaidAfterAFailedFinishGoes() = test { rig ->
        rig.writing()
        rig.storage.fail("save", Kind.FULL)
        rig.settle()
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Message.CANNOT_FINISH, rig.state.message)
        rig.add("more")
        rig.settle()
        assertEquals(Message.NOT_SAVED_FULL, rig.state.message)
    }

    @Test
    fun nothingIsSaidAboutAMissingSessionOnceThereIsNothingInIt() = test { rig ->
        rig.begin()
        rig.storage.disk = null
        rig.add("one")
        rig.settle()
        assertEquals(Message.NOT_SAVED, rig.state.message)
        rig.flow.editFragment(rig.w.at, rig.ids().single())
        rig.flow.removeEdited(rig.w.at)
        rig.settle()
        assertEquals(null, rig.state.message)
        rig.flow.back(rig.w.at)
        rig.settle()
        assertTrue(rig.state.canStart)
    }

    @Test
    fun theFirstRowThatHoldsIsShown() = test { rig ->
        rig.writing()
        rig.storage.fail("save", Kind.FULL)
        rig.add("two")
        rig.settle()
        assertEquals(Message.NOT_SAVED_FULL, rig.state.message)
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Message.CANNOT_FINISH, rig.state.message) // Before the save's.
        rig.storage.disk = null
        rig.storage.fail("save", null)
        rig.flow.tryAgain(Message.CANNOT_FINISH)
        rig.settle()
        assertEquals(Message.NOT_SAVED, rig.state.message) // The session isn't in the file: before the finish's.
        rig.storage.damaged = true
        rig.flow.tryAgain(Message.NOT_SAVED)
        rig.settle()
        assertEquals(Message.DAMAGED_OPEN, rig.state.message) // The file, before everything.
    }

    @Test
    fun aTryAgainForAnotherMessageDoesNothing() = test { rig ->
        rig.writing()
        rig.storage.fail("save", Kind.OTHER)
        rig.add("two")
        rig.settle()
        val calls = rig.storage.calls.size
        rig.flow.tryAgain(Message.CANNOT_START)
        rig.flow.tryAgain(Message.CANNOT_FINISH)
        rig.settle()
        assertEquals(calls, rig.storage.calls.size)
    }

    @Test
    fun aHeldSessionThatIsntOnDiskOffersContinueAndDeleteAndNeverAnotherStart() = test { rig ->
        rig.writing()
        rig.storage.disk = null
        rig.add("two")
        rig.flow.back(rig.w.at)
        rig.settle()
        val held = rig.session
        assertEquals(Message.NOT_SAVED, rig.state.message)
        assertFalse(rig.state.canStart)
        rig.flow.start(Mode.SHORT)
        rig.flow.load()
        rig.settle()
        assertEquals(held, rig.session)
        rig.flow.continueDraft(held.id)
        assertEquals(Screen.WRITING, rig.state.screen)
        rig.flow.back(rig.w.at)
        rig.flow.deleteDraft(held.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertNull(rig.state.writing)
        assertNull(rig.state.message)
        assertTrue(rig.state.canStart)
    }

    @Test
    fun aMissingSessionIsSaidBeforeAFailedFinish() = test { rig ->
        rig.writing()
        rig.storage.disk = null
        rig.add("two")
        rig.settle()
        rig.storage.fail("save", Kind.OTHER)
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Failure.Finish, rig.state.failed)
        assertEquals(Message.NOT_SAVED, rig.state.message)
    }

    @Test
    fun aFailedDeleteIsSaidBeforeAFailedSave() = test { rig ->
        rig.writing()
        rig.storage.fail("save", Kind.FULL)
        rig.add("two")
        rig.flow.back(rig.w.at)
        rig.settle()
        assertEquals(Message.NOT_SAVED_FULL, rig.state.message)
        rig.storage.fail("delete", Kind.OTHER)
        rig.flow.deleteDraft(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Kind.FULL, rig.state.saveFailed)
        assertEquals(Message.CANNOT_DELETE, rig.state.message)
    }

    @Test
    fun aNewerFileIsSaidBeforeAFailedSave() = test { rig ->
        rig.writing()
        rig.storage.fail("save", Kind.NEWER)
        rig.add("two")
        rig.settle()
        assertEquals(Kind.NEWER, rig.state.saveFailed)
        assertEquals(Message.NEWER, rig.state.message)
    }
}
