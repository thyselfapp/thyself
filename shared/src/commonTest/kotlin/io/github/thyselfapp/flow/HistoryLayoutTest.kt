package io.github.thyselfapp.flow

import io.github.thyselfapp.storage.StorageException.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

/** When the double-tap shield goes up on the history pages. Invented words. */
class HistoryLayoutTest {
    private val list = HistoryState(page = HistoryPage.LIST)
    private val reading = HistoryState(page = HistoryPage.READING, sessionId = "a", session = stored("a"))

    @Test
    fun anotherPageOrSessionIsAnotherLayout() {
        assertNotEquals(list.layout, reading.layout)
        assertNotEquals(list.layout, HistoryState().layout)
        assertNotEquals(reading.layout, reading.copy(sessionId = "b").layout)
    }

    @Test
    fun aSessionThatHasBeenReadBringsItsButtons() {
        assertNotEquals(reading.layout, reading.copy(session = null).layout)
    }

    @Test
    fun aQuestionAndAMessageAreOtherLayouts() {
        assertNotEquals(reading.layout, reading.copy(askDelete = true).layout)
        assertNotEquals(reading.layout, reading.copy(failed = HistoryFailure.DELETE).layout)
        assertNotEquals(list.layout, list.copy(notice = HistoryNotice.DELETED).layout)
        assertNotEquals(list.layout, list.copy(file = Kind.DAMAGED).layout)
    }

    @Test
    fun aListThatGrowsIsTheSameLayoutAndNothingWrittenIsSaid() {
        assertEquals(list.layout, list.copy(months = listOf(finished("a")).inMonths()).layout)
        assertFalse("worry" in reading.layout.toString())
    }
}
