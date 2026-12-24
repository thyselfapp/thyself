package io.github.thyselfapp.flow

import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A session open when the file is damaged is carried into a new one. */
class NewFileTest {
    private fun Rig.damaged() {
        begin()
        add("an invented worry")
        settle()
        storage.damaged = true
        add("a second one")
        settle()
    }

    private fun Rig.chooseNewFile(yes: Boolean = true) {
        flow.startNewFile(session.id)
        flow.reply(state.ask!!, yes)
        settle()
    }

    @Test
    fun theMessageAndTheQuestionSayTheSessionGoesOn() = test { rig ->
        rig.damaged()
        assertEquals(Message.DAMAGED_OPEN, rig.state.message)
        rig.flow.startNewFile(rig.session.id)
        assertEquals(Ask.NewFile(rig.session.id, carries = true), rig.state.ask)
    }

    @Test
    fun noChangesNothing() = test { rig ->
        rig.damaged()
        rig.chooseNewFile(yes = false)
        assertEquals(0, rig.storage.asides)
        assertEquals(Message.DAMAGED_OPEN, rig.state.message)
    }

    @Test
    fun afterANewFileTheSessionIsInItWholeAndGoesOnSaving() = test { rig ->
        rig.damaged()
        val onScreen = rig.session
        rig.chooseNewFile()
        assertNull(rig.state.message)
        assertEquals(1, rig.storage.asides)
        assertEquals(onScreen, rig.storage.starts.last())
        assertEquals(onScreen, rig.storage.disk)
        rig.add("a third one")
        rig.settle()
        assertEquals(rig.session, rig.storage.disk)
        assertEquals(3, rig.ids().size)
    }

    @Test
    fun aWriteHeldInTheOldSaverIsLetFinishFirst() = test { rig ->
        rig.begin()
        rig.add("an invented worry")
        rig.settle()
        rig.storage.damaged = true
        rig.add("found damaged")
        rig.settle()
        rig.storage.hold("save")
        rig.add("written while held")
        rig.settle()
        rig.flow.startNewFile(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Underway.NEW_FILE, rig.state.underway)
        assertEquals(0, rig.storage.asides, "waits for the held write")
        rig.storage.release("save")
        rig.settle()
        assertEquals(1, rig.storage.asides)
        assertNull(rig.state.underway)
        assertEquals(rig.session, rig.storage.disk)
        assertNull(rig.state.message)
    }

    @Test
    fun aFinishThatFailedLeavesTheSessionUnfinishedInTheNewFile() = test { rig ->
        rig.begin()
        rig.add("an invented worry")
        rig.settle()
        rig.storage.damaged = true
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Message.DAMAGED_OPEN, rig.state.message)
        rig.chooseNewFile()
        assertNull(rig.storage.disk?.finishedAt)
        assertEquals(rig.session, rig.storage.disk)
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertNotNull(rig.storage.disk?.finishedAt)
    }

    @Test
    fun aFailureSettingTheFileAsideChangesNothingAndCanBeChosenAgain() = test { rig ->
        rig.damaged()
        rig.storage.fail("setAside", Kind.OTHER)
        rig.chooseNewFile()
        assertEquals(Message.DAMAGED_OPEN, rig.state.message)
        assertNull(rig.state.underway)
        assertEquals(0, rig.storage.asides)
        rig.storage.fail("setAside", null)
        rig.chooseNewFile()
        assertEquals(1, rig.storage.asides)
        assertEquals(rig.session, rig.storage.disk)
    }

    @Test
    fun aFailurePuttingItBackIsTriedAgainWithoutSettingAsideTwice() = test { rig ->
        rig.damaged()
        rig.storage.fail("start", Kind.FULL)
        rig.chooseNewFile()
        assertEquals(Message.NOT_SAVED_FULL, rig.state.message)
        assertEquals(1, rig.storage.asides)
        rig.add("typed meanwhile")
        rig.settle()
        rig.storage.fail("start", null)
        rig.flow.tryAgain(Message.NOT_SAVED_FULL)
        rig.settle()
        assertEquals(1, rig.storage.asides)
        assertNull(rig.state.message)
        assertEquals(rig.session, rig.storage.disk)
        assertTrue(rig.session.notes.sumOf { it.fragments.size } == 3)
    }

    @Test
    fun itCanBeChosenFromTheStartScreen() = test { rig ->
        rig.damaged()
        rig.flow.back(rig.w.at)
        rig.settle()
        assertEquals(Screen.START, rig.state.screen)
        assertEquals(Message.DAMAGED_OPEN, rig.state.message)
        val held = rig.session
        rig.flow.startNewFile(held.id)
        assertEquals(true, (rig.state.ask as Ask.NewFile).carries)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(held, rig.storage.disk)
        assertEquals(Screen.START, rig.state.screen)
        rig.flow.continueDraft(held.id)
        rig.add("goes on")
        rig.settle()
        assertEquals(rig.session, rig.storage.disk)
    }

    @Test
    fun anEmptySessionIsNotCarriedOver() = test { rig ->
        rig.begin()
        rig.storage.damaged = true
        rig.add("x")
        rig.flow.editFragment(rig.w.at, rig.ids().first())
        rig.flow.removeEdited(rig.w.at)
        rig.settle()
        assertEquals(Message.DAMAGED, rig.state.message) // Nothing is open that could be lost.
        rig.flow.startNewFile(rig.session.id)
        assertEquals(false, (rig.state.ask as Ask.NewFile).carries)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(1, rig.storage.asides)
        assertEquals(1, rig.storage.starts.size) // Only the first start.
        assertNull(rig.state.writing)
        assertTrue(rig.state.canStart)
    }

    @Test
    fun nothingTypedWhileItIsUnderWayIsLostOrAllowed() = test { rig ->
        rig.damaged()
        rig.storage.hold("setAside")
        rig.flow.startNewFile(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Underway.NEW_FILE, rig.state.underway)
        val before = rig.state
        rig.type("late")
        rig.flow.next(rig.w.at)
        rig.flow.back(rig.w.at)
        rig.flow.startNewFile(rig.session.id)
        assertEquals(before, rig.state)
        rig.storage.release("setAside")
        rig.settle()
        assertEquals(rig.session, rig.storage.disk)
    }

    @Test
    fun whatsInTheFieldGoesIntoTheNewFileToo() = test { rig ->
        rig.damaged()
        rig.type("still in the field")
        rig.chooseNewFile()
        assertTrue(rig.storage.disk!!.notes.flatMap { it.fragments }.any { it.text == "still in the field" })
    }

    @Test
    fun onlyNewerVersionsReachTheNewFile() = test { rig ->
        rig.damaged()
        val carried = rig.session
        val before = rig.storage.saves.size
        rig.chooseNewFile()
        rig.add("newer")
        rig.settle()
        assertEquals(carried, rig.storage.starts.last())
        assertEquals(listOf(rig.session), rig.storage.saves.drop(before))
    }
}
