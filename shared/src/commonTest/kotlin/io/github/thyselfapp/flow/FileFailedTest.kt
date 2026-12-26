package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A damaged or newer file found by the history is on the start screen too, as if SessionFlow had found it. */
class FileFailedTest {
    private fun Rig.writing() {
        begin()
        add("an invented worry")
        settle()
    }

    @Test
    fun aDamagedFileIsShownOnTheStartScreenAndOffersANewFile() = test { rig ->
        rig.load()
        rig.flow.fileFailed(Kind.DAMAGED)
        assertEquals(Message.DAMAGED, rig.state.message)
        assertEquals(false, rig.state.canStart)
        rig.flow.startNewFile(null)
        assertEquals(Ask.NewFile(null, carries = false), rig.state.ask)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(1, rig.storage.asides)
        assertTrue(rig.state.canStart)
    }

    @Test
    fun aNewerFileIsShownAndHasNoWayOn() = test { rig ->
        rig.load()
        rig.flow.fileFailed(Kind.NEWER)
        assertEquals(Message.NEWER, rig.state.message)
        rig.flow.startNewFile(null)
        assertNull(rig.state.ask)
    }

    @Test
    fun otherKindsChangeNothing() = test { rig ->
        rig.load()
        val before = rig.state
        for (kind in Kind.entries - setOf(Kind.DAMAGED, Kind.NEWER)) rig.flow.fileFailed(kind)
        assertEquals(before, rig.state)
    }

    @Test
    fun whatIsKnownAboutTheFileIsNotOverwritten() = test { rig ->
        rig.load()
        rig.flow.fileFailed(Kind.NEWER)
        rig.flow.fileFailed(Kind.DAMAGED)
        assertEquals(Message.NEWER, rig.state.message)
    }

    @Test
    fun aSessionBeingWrittenKeepsEveryWordAndIsSavedAgainOnceTheFileIsNew() = test { rig ->
        rig.writing()
        rig.type("still in the field")
        val before = rig.session
        rig.flow.fileFailed(Kind.DAMAGED)
        rig.settle()
        assertEquals(before, rig.session)
        assertEquals(Message.DAMAGED_OPEN, rig.state.message)
        assertEquals("still in the field", rig.w.listing.text)
        rig.flow.startNewFile(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(rig.session, rig.storage.disk)
        assertNull(rig.state.message)
    }

    @Test
    fun aFileFoundWhileTheReadIsUnderWayIsKept() = test { rig ->
        rig.storage.hold("draft")
        rig.flow.load()
        rig.settle()
        rig.flow.fileFailed(Kind.DAMAGED)
        rig.storage.release("draft")
        rig.settle()
        assertEquals(Screen.START, rig.state.screen)
        assertEquals(Message.DAMAGED, rig.state.message)
    }

    @Test
    fun aFinishedSessionNeverShowsAMessageItDidNotEarn() = test { rig ->
        rig.writing()
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Message.FINISHED, rig.state.message)
        rig.flow.fileFailed(Kind.OTHER)
        assertEquals(Message.FINISHED, rig.state.message)
        rig.flow.start(Mode.FULL)
        rig.settle()
        assertEquals(Screen.WRITING, rig.state.screen)
    }
}
