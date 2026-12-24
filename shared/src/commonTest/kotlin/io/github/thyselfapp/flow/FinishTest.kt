package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FinishTest {
    private fun Rig.withOneFragment() {
        begin()
        add("an invented worry")
        settle()
    }

    @Test
    fun finishingAsksFirstAndNoChangesNothing() = test { rig ->
        rig.withOneFragment()
        val saved = rig.storage.disk
        rig.finish()
        val ask = rig.state.ask
        assertEquals(Ask.FinishSession(rig.w.at), ask)
        rig.flow.reply(ask!!, yes = false)
        rig.settle()
        assertNull(rig.state.ask)
        assertEquals(Screen.WRITING, rig.state.screen)
        assertEquals(saved, rig.storage.disk)
        assertNull(rig.storage.disk?.finishedAt)
    }

    @Test
    fun yesFinishesAndGoesToTheStartScreenOnlyOnceItHasWorked() = test { rig ->
        rig.withOneFragment()
        rig.finish()
        rig.storage.hold("save")
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Underway.FINISHING, rig.state.underway)
        assertEquals(Screen.WRITING, rig.state.screen)
        rig.storage.release("save")
        rig.settle()
        assertEquals(Screen.START, rig.state.screen)
        assertNull(rig.state.writing)
        assertEquals(Message.FINISHED, rig.state.message)
        assertNotNull(rig.storage.disk?.finishedAt)
        assertTrue(rig.state.canStart)
    }

    @Test
    fun theFinishedMessageGoesWhenAnotherSessionStarts() = test { rig ->
        rig.withOneFragment()
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        rig.flow.start(io.github.thyselfapp.session.Mode.SHORT)
        rig.settle()
        assertNull(rig.state.message)
    }

    @Test
    fun theFieldIsSettledBeforeTheQuestionSoOneWordIsKept() = test { rig ->
        rig.withOneFragment()
        while (!rig.w.isLast) rig.flow.next(rig.w.at)
        rig.type("second word")
        rig.finish()
        assertEquals(2, rig.ids().size)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(2, rig.storage.disk!!.notes.sumOf { it.fragments.size })
    }

    @Test
    fun anEmptySessionIsDeletedInsteadWithoutAQuestionOrAMessage() = test { rig ->
        rig.begin()
        rig.finish()
        assertNull(rig.state.ask)
        rig.settle()
        assertNull(rig.storage.disk)
        assertNull(rig.state.writing)
        assertNull(rig.state.message)
    }

    @Test
    fun whileFinishingNothingBehindItChangesAndASecondTapIsIgnored() = test { rig ->
        rig.withOneFragment()
        rig.finish()
        val ask = rig.state.ask!!
        rig.storage.hold("save")
        rig.flow.reply(ask, yes = true)
        rig.flow.reply(ask, yes = true)
        val before = rig.state
        rig.flow.listingTextChanged(rig.w.at, "late")
        rig.flow.next(rig.w.at)
        rig.flow.back(rig.w.at)
        rig.finish()
        rig.flow.appBackgrounded()
        assertEquals(before, rig.state)
        rig.storage.release("save")
        rig.settle()
        assertEquals(
            2,
            rig.storage.calls.count {
                it == "save"
            },
            rig.storage.saves.map { it.finishedAt != null }.toString(),
        )
    }

    @Test
    fun aFailedFinishKeepsEverythingSaysSoAndTryAgainFinishes() = test { rig ->
        rig.withOneFragment()
        rig.storage.fail("save", Kind.OTHER)
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Screen.WRITING, rig.state.screen)
        assertEquals(Message.CANNOT_FINISH, rig.state.message)
        assertNull(rig.session.finishedAt)
        rig.storage.fail("save", null)
        rig.flow.tryAgain(Message.CANNOT_FINISH)
        rig.settle()
        assertNotNull(rig.storage.disk?.finishedAt)
        assertEquals(Message.FINISHED, rig.state.message)
    }

    @Test
    fun theFinishMessageGoesOnAnyChangeAndThenTheStatusIsAboutSavingOnly() = test { rig ->
        rig.withOneFragment()
        rig.storage.fail("save", Kind.OTHER)
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Message.CANNOT_FINISH, rig.state.message)
        rig.storage.fail("save", null)
        val calls = rig.storage.calls.count { it == "save" }
        rig.add("more")
        rig.settle()
        assertEquals(null, rig.state.message)
        assertTrue(rig.storage.calls.count { it == "save" } > calls)
    }

    @Test
    fun theFinishMessageGoesOnLeavingTheStepToo() = test { rig ->
        rig.withOneFragment()
        rig.storage.fail("save", Kind.FULL)
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Message.CANNOT_FINISH, rig.state.message)
        rig.flow.back(rig.w.at)
        rig.settle()
        assertNull(rig.state.message) // Everything written had been saved before the finish.
    }

    @Test
    fun aFinishThatFindsTheSessionGoneIsPutBackAndThenFinishedAgain() = test { rig ->
        rig.withOneFragment()
        rig.storage.disk = null
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(Message.NOT_SAVED, rig.state.message)
        assertEquals(Screen.WRITING, rig.state.screen)
        rig.flow.tryAgain(Message.NOT_SAVED)
        rig.settle()
        assertNull(rig.state.message)
        assertEquals(rig.session, rig.storage.disk)
        assertNull(rig.storage.disk?.finishedAt)
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertNotNull(rig.storage.disk?.finishedAt)
    }

    @Test
    fun finishingKeepsTheTextOfEveryField() = test { rig ->
        rig.withOneFragment()
        val id = rig.ids().first()
        rig.flow.next(rig.w.at)
        rig.flow.toggleChosen(rig.w.at, id)
        rig.flow.answer(rig.w.at, id, Prompt.ANXIOUS_STEPS, "first step")
        rig.flow.comesTo(rig.w.at, id, "what it comes to")
        val text = rig.session.notes.first().fragments.single().text
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        val kept = rig.storage.disk!!.notes.first().fragments.single()
        assertEquals("first step", kept.answers.single().text)
        assertEquals("what it comes to", kept.comesTo)
        assertEquals(text, kept.text)
        assertFalse(rig.storage.disk!!.finishedAt == null)
    }
}
