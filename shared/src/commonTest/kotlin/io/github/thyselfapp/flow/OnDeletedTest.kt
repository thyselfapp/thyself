package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.withFragment
import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [SessionFlow]'s onDeleted: once after each delete of the unfinished session that worked, and never after a failed one. */
class OnDeletedTest {
    private fun Rig.heldWithWriting() {
        storage.disk = newSession().withFragment(Question.ANXIOUS, "an invented worry").first
        load()
    }

    @Test
    fun theUsersDeleteTellsOnceAndOnlyWhenItIsDone() = test { rig ->
        rig.heldWithWriting()
        rig.storage.hold("delete")
        rig.flow.deleteDraft(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(0, rig.deletions)
        rig.storage.release("delete")
        rig.settle()
        assertEquals(1, rig.deletions)
    }

    @Test
    fun aQuestionAnsweredNoTellsNothing() = test { rig ->
        rig.heldWithWriting()
        rig.flow.deleteDraft(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = false)
        rig.settle()
        assertEquals(0, rig.deletions)
    }

    @Test
    fun aDeleteThatFailedTellsNothingUntilTheTryThatWorks() = test { rig ->
        rig.heldWithWriting()
        rig.storage.fail("delete", Kind.OTHER)
        rig.flow.deleteDraft(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(0, rig.deletions)
        rig.storage.fail("delete", null)
        rig.flow.tryAgain(Message.CANNOT_DELETE)
        rig.settle()
        assertEquals(1, rig.deletions)
    }

    @Test
    fun theSilentDeleteOfAnEmptySessionTellsToo() = test { rig ->
        rig.begin()
        rig.flow.back(rig.w.at)
        rig.settle()
        assertEquals(1, rig.deletions)
        rig.begin()
        rig.finish() // On the last step of an empty session, which is deleted instead.
        rig.settle()
        assertEquals(2, rig.deletions)
    }

    @Test
    fun theSilentDeleteThatFailedTellsNothing() = test { rig ->
        rig.begin()
        rig.storage.fail("delete", Kind.OTHER)
        rig.flow.back(rig.w.at)
        rig.settle()
        assertEquals(0, rig.deletions)
    }

    @Test
    fun anEmptySessionLetGoOfWhenTheAppOpensTellsToo() = test { rig ->
        rig.begin()
        rig.flow.back(rig.w.at)
        rig.storage.fail("delete", Kind.OTHER)
        rig.settle()
        assertEquals(0, rig.deletions)
        rig.storage.fail("delete", null)
        val reopened = Rig(this, rig.storage)
        reopened.load()
        assertEquals(1, reopened.deletions)
        reopened.scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
    }

    @Test
    fun anUnreadableSessionDeletedTellsToo() = test { rig ->
        rig.storage.unreadable = "unreadable-id"
        rig.load()
        rig.flow.deleteDraft("unreadable-id")
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(1, rig.deletions)
    }

    @Test
    fun finishingIsNotADelete() = test { rig ->
        rig.begin()
        rig.add("an invented worry")
        rig.settle()
        rig.finish()
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(0, rig.deletions)
    }

    @Test
    fun aCallbackThatThrowsDoesNotBreakTheFlow() = test { rig ->
        rig.heldWithWriting()
        rig.whenDeleted = { error("invented failure") }
        rig.flow.deleteDraft(rig.session.id)
        rig.flow.reply(rig.state.ask!!, yes = true)
        rig.settle()
        assertEquals(1, rig.deletions)
        assertNull(rig.state.underway)
        assertNull(rig.state.writing)
        assertTrue(rig.state.canStart)
        assertNull(rig.state.message)
    }
}
