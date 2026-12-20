package io.github.thyselfapp.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The rules for a field driven by a String whose text may come back late. */
class FieldSyncTest {
    /** Types one letter at a time, as the keyboard would, composing the whole word. */
    private fun FieldSync.type(text: String, composing: Boolean = true): String? =
        edit(TextFieldValue(text, TextRange(text.length), if (composing) TextRange(0, text.length) else null))

    @Test
    fun acceptedAtOnceIsKeptWithItsComposingText() {
        val sync = FieldSync("")
        assertEquals("a", sync.type("a"))
        assertEquals("a", sync.show("a").text)
        val shown = sync.show("a")
        assertEquals(TextRange(0, 1), shown.composition)
        assertEquals(TextRange(1), shown.selection)
    }

    @Test
    fun theSameTextAgainTouchesNothing() {
        val sync = FieldSync("")
        sync.type("ab")
        sync.show("ab")
        val first = sync.show("ab")
        assertEquals(first, sync.show("ab"))
        assertNull(sync.edit(first.copy(selection = TextRange(0))), "A move of the cursor is not a change of text")
        assertEquals(TextRange(0), sync.show("ab").selection)
    }

    @Test
    fun lateAnswersNeverTakeLettersAway() {
        val sync = FieldSync("")
        val sent = listOf("h", "he", "hel", "hell", "hello").map { sync.type(it) }
        assertEquals(listOf("h", "he", "hel", "hell", "hello"), sent)
        // The caller is still on the old text for a few frames, then answers one report at a time.
        assertEquals("hello", sync.show("").text)
        assertEquals("hello", sync.show("").text)
        for (answer in listOf("h", "he", "hel", "hell", "hello")) {
            assertEquals("hello", sync.show(answer).text, "while the answer is $answer")
        }
        assertEquals(false, sync.waiting)
    }

    @Test
    fun answersThatSkipSomeAreStillAnswers() {
        val sync = FieldSync("")
        listOf("a", "ab", "abc").forEach { sync.type(it) }
        assertEquals("abc", sync.show("ab").text)
        assertEquals("abc", sync.show("abc").text)
        assertEquals(false, sync.waiting)
    }

    @Test
    fun aTextTypedAndDeletedAgainIsNotMistakenForAChange() {
        val sync = FieldSync("")
        listOf("a", "ab", "a").forEach { sync.type(it) }
        // The answers come in the order they were sent: a, ab, a.
        assertEquals("a", sync.show("a").text)
        assertEquals("a", sync.show("ab").text)
        assertEquals("a", sync.show("a").text)
        assertEquals(false, sync.waiting)
    }

    @Test
    fun theCallerWinsWhenItReallyChangesTheText() {
        val sync = FieldSync("")
        sync.type("word")
        sync.show("word")
        // Cleared after Add.
        val cleared = sync.show("")
        assertEquals("", cleared.text)
        assertEquals(TextRange(0), cleared.selection)
        // Another fragment opened for editing: the cursor goes to the end.
        val other = sync.show("another")
        assertEquals("another", other.text)
        assertEquals(TextRange(7), other.selection)
        assertNull(other.composition)
    }

    @Test
    fun theCallerWinsWhileReportsAreStillWaiting() {
        val sync = FieldSync("")
        sync.type("x")
        sync.type("xy")
        // It answers with something we never sent: it tidied the text, or cleared it.
        assertEquals("other", sync.show("other").text)
        assertEquals(false, sync.waiting)
        // And an answer to the old reports that turns up after that is a change, not a late answer.
        assertEquals("x", sync.show("x").text)
    }

    @Test
    fun aRefusedChangeStaysOnlyUntilTheWaitEnds() {
        val sync = FieldSync("abc")
        sync.type("abcz")
        // The caller never answers, however often it is drawn again.
        repeat(5) { assertEquals("abcz", sync.show("abc").text) }
        sync.giveUp("abc", sync.edits)
        assertEquals("abc", sync.show("abc").text)
        assertEquals(false, sync.waiting)
    }

    @Test
    fun aWaitThatBeganBeforeAKeystrokeDoesNotCutTheNewOneShort() {
        val sync = FieldSync("")
        sync.type("a")
        val editsThen = sync.edits
        sync.type("ab")
        sync.giveUp("a", editsThen)
        assertEquals("ab", sync.show("a").text)
        assertEquals(true, sync.waiting)
    }

    @Test
    fun givingUpWithNothingWaitingChangesNothing() {
        val sync = FieldSync("abc")
        sync.show("abc")
        sync.giveUp("zzz", sync.edits)
        assertEquals("abc", sync.show("abc").text)
    }
}
