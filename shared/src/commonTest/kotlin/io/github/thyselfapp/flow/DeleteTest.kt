package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.withFragment
import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeleteTest {
    private fun Rig.heldWithWriting() {
        storage.disk = newSession().withFragment(Question.ANXIOUS, "an invented worry").first
        load()
    }

    @Test
    fun deletingAsksFirstAndNoChangesNothing() = test { rig ->
        rig.heldWithWriting()
        val id = rig.session.id
        rig.flow.deleteDraft(id)
        assertEquals(Ask.DeleteDraft(id), rig.state.ask)
        rig.flow.reply(rig.state.ask!!, yes = false)
        rig.settle()
        assertTrue(rig.storage.disk != null)
        assertTrue(rig.state.writing != null)
        assertEquals(false, rig.state.canStart)
    }

    @Test
    fun yesDeletesItAndTheStartScreenOffersToStart() = test { rig ->
        rig.heldWithWriting()
        rig.flow.deleteDraft(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertNull(rig.storage.disk)
        assertNull(rig.state.writing)
        assertTrue(rig.state.canStart)
        assertNull(rig.state.message)
    }

    @Test
    fun anEmptyHeldSessionIsDeletedWithoutAskingAndItsFailureIsSaid() = test { rig ->
        rig.begin()
        rig.storage.fail("delete", Kind.OTHER)
        rig.flow.back(rig.w.at)
        rig.settle()
        assertNull(rig.state.message)
        rig.flow.deleteDraft(rig.session.id)
        assertNull(rig.state.ask)
        rig.settle()
        assertEquals(Message.CANNOT_DELETE, rig.state.message)
        rig.storage.fail("delete", null)
        rig.flow.tryAgain(Message.CANNOT_DELETE)
        rig.settle()
        assertNull(rig.storage.disk)
        assertNull(rig.state.message)
    }

    @Test
    fun aFailedDeleteShowsItsOwnMessageNotTheSavers() = test { rig ->
        rig.heldWithWriting()
        rig.storage.fail("delete", Kind.OTHER)
        rig.flow.deleteDraft(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Message.CANNOT_DELETE, rig.state.message)
        assertTrue(rig.state.writing != null)
        rig.storage.fail("delete", null)
        rig.flow.tryAgain(Message.CANNOT_DELETE)
        rig.settle()
        assertNull(rig.storage.disk)
        assertNull(rig.state.message)
    }

    @Test
    fun theDeleteMessageGoesWhenSomethingElseIsDoneAndTheSaverSaysSaved() = test { rig ->
        rig.heldWithWriting()
        rig.storage.fail("delete", Kind.OTHER)
        rig.flow.deleteDraft(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        rig.storage.fail("delete", null)
        rig.flow.continueDraft(rig.session.id)
        rig.settle()
        assertNull(rig.state.message)
        assertEquals(Screen.WRITING, rig.state.screen)
    }

    @Test
    fun anUnreadableDraftIsDeletedAfterAsking() = test { rig ->
        rig.storage.unreadable = "unreadable-id"
        rig.load()
        assertEquals(Message.DRAFT_UNREADABLE, rig.state.message)
        rig.flow.deleteDraft("unreadable-id")
        assertEquals(Ask.DeleteDraft("unreadable-id"), rig.state.ask)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertNull(rig.state.unreadableDraft)
        assertTrue(rig.state.canStart)
        rig.flow.start(Mode.FULL)
        rig.settle()
        assertEquals(Screen.WRITING, rig.state.screen)
    }

    @Test
    fun anUnreadableDraftThatCantBeDeletedIsSaidAndTryAgainDeletesIt() = test { rig ->
        rig.storage.unreadable = "unreadable-id"
        rig.load()
        rig.storage.fail("delete", Kind.OTHER)
        rig.flow.deleteDraft("unreadable-id")
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Message.CANNOT_DELETE, rig.state.message) // Before the message that it can't be read.
        assertEquals("unreadable-id", rig.state.unreadableDraft)
        assertEquals(false, rig.state.canStart)
        rig.storage.fail("delete", null)
        rig.flow.tryAgain(Message.CANNOT_DELETE)
        rig.settle()
        assertNull(rig.storage.unreadable)
        assertNull(rig.state.message)
        assertTrue(rig.state.canStart)
    }

    @Test
    fun aDeleteForAnotherSessionDoesNothing() = test { rig ->
        rig.heldWithWriting()
        rig.flow.deleteDraft("another")
        assertNull(rig.state.ask)
        rig.flow.reply(Ask.DeleteDraft(rig.session.id), yes = true) // Never asked.
        rig.settle()
        assertTrue(rig.storage.disk != null)
    }
}
