package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.addFragment
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** When the start screen has its way to a backup, and when an unfinished session is something to save. */
class BackupButtonTest {
    private val session = newSession(Mode.SHORT)
    private val start = FlowState(screen = Screen.START)

    private fun held(session: Session) =
        start.copy(writing = writingOf(session, Step(Step.Kind.LISTING, Question.ANXIOUS)))

    @Test
    fun itsThereWithAndWithoutAnUnfinishedSession() {
        assertTrue(start.canBackUp)
        assertTrue(held(session).canBackUp)
        assertTrue(start.copy(unreadableDraft = "id").canBackUp)
    }

    @Test
    fun itsNotThereWhenTheFlowWouldRefuse() {
        assertFalse(start.copy(screen = Screen.WRITING).canBackUp)
        assertFalse(start.copy(screen = Screen.LOADING).canBackUp)
        assertFalse(start.copy(readFailed = true).canBackUp)
        assertFalse(start.copy(file = Kind.DAMAGED).canBackUp)
        for (underway in Underway.entries) assertFalse(start.copy(underway = underway).canBackUp)
    }

    @Test
    fun anUnfinishedSessionCountsUnlessItsEmpty() {
        assertFalse(start.hasUnfinished)
        assertFalse(held(session).hasUnfinished)
        assertTrue(held(session.addFragment(Question.ANXIOUS, "kettle")).hasUnfinished)
        assertTrue(start.copy(unreadableDraft = "id").hasUnfinished)
    }

    @Test
    fun theButtonComingIsAnotherLayout() {
        assertNotEquals(start.layout, start.copy(underway = Underway.entries.first()).layout)
    }
}
