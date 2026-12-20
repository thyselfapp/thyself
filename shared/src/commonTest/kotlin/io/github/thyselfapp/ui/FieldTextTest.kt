package io.github.thyselfapp.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import io.github.thyselfapp.flow.test
import io.github.thyselfapp.session.Mode
import kotlin.test.Test
import kotlin.test.assertEquals

/** A field and the session behind it, without a screen: typing as a keyboard does it, drawn after every key. */
class FieldTextTest {
    private class Field(val caller: () -> String, val onValueChange: (String) -> Unit) {
        var own = TextFieldValue(caller())

        /** Drawing it, which also forgets what the caller overruled. */
        val shown get() = fieldValue(own, caller()).also { own = it }

        /** Puts [letter] at the cursor of what's shown, still being composed. */
        fun type(letter: Char) {
            val at = shown.selection.end
            val text = shown.text.replaceRange(at, at, letter.toString())
            keyboard(TextFieldValue(text, TextRange(at + 1), TextRange(0, text.length)))
        }

        /** What the keyboard says, which it can also do before the field is drawn again. */
        fun keyboard(new: TextFieldValue) {
            val edit = fieldEdit(own, new, caller())
            own = edit.own
            edit.report?.let(onValueChange)
        }

        fun delete() {
            keyboard(TextFieldValue(shown.text.dropLast(1), TextRange(shown.text.length - 1)))
        }
    }

    @Test
    fun whileTheCallerAgreesTheCursorAndTheComposingTextAreKept() {
        val own = TextFieldValue("word", TextRange(2), TextRange(0, 4))
        assertEquals(own, fieldValue(own, "word"))
    }

    @Test
    fun anotherTextFromTheCallerWinsWithTheCursorAtTheEnd() {
        val own = TextFieldValue("word", TextRange(2), TextRange(0, 4))
        assertEquals(TextFieldValue("other", TextRange(5)), fieldValue(own, "other"))
        assertEquals(TextFieldValue(""), fieldValue(own, ""))
    }

    @Test
    fun aLetterTypedDeletedAndReplacedStaysReplaced() = test { rig ->
        rig.begin()
        val field = Field({ rig.w.listing.text }, { rig.type(it) })
        field.type('a')
        field.delete()
        field.type('b')
        field.type('c')
        assertEquals("bc", field.shown.text)
        assertEquals("bc", rig.w.listing.text)
    }

    @Test
    fun typingGoesOnStraightAfterAddAndInAnotherFragment() = test { rig ->
        rig.begin(Mode.FULL)
        val field = Field({ rig.w.listing.text }, { rig.type(it) })
        "one".forEach(field::type)
        rig.flow.addOrSave(rig.w.at)
        assertEquals("", field.shown.text)
        "two".forEach(field::type)
        assertEquals("two", rig.w.listing.text)
        rig.flow.editFragment(rig.w.at, rig.ids().first())
        field.type('s')
        assertEquals("ones", field.shown.text)
        rig.flow.addOrSave(rig.w.at)
        assertEquals(listOf("ones", "two"), rig.session.notes.flatMap { it.fragments }.map { it.text })
    }

    @Test
    fun aWordAddedAndOpenedAgainIsNoLongerBeingComposed() = test { rig ->
        rig.begin()
        val field = Field({ rig.w.listing.text }, { rig.type(it) })
        "calm".forEach(field::type)
        rig.flow.addOrSave(rig.w.at)
        assertEquals("", field.shown.text)
        rig.flow.editFragment(rig.w.at, rig.ids().single())
        assertEquals(TextFieldValue("calm", TextRange(4)), field.shown)
    }

    @Test
    fun aKeyboardThatConfirmsAWordJustAfterItWasAddedDoesntPutItBack() = test { rig ->
        rig.begin()
        val field = Field({ rig.w.listing.text }, { rig.type(it) })
        "rent due".forEach(field::type)
        rig.flow.addOrSave(rig.w.at)
        field.keyboard(TextFieldValue("rent due", TextRange(8))) // The same text, no longer being composed.
        assertEquals("", rig.w.listing.text)
        assertEquals("", field.shown.text)
        rig.flow.next(rig.w.at)
        assertEquals(1, rig.ids().size)
    }

    @Test
    fun severalKeysBeforeTheFieldIsDrawnAgainAreAllKept() = test { rig ->
        rig.begin()
        val field = Field({ rig.w.listing.text }, { rig.type(it) })
        for (text in listOf("o", "on", "one")) field.keyboard(TextFieldValue(text, TextRange(text.length)))
        assertEquals("one", rig.w.listing.text)
        assertEquals("one", field.shown.text)
    }

    @Test
    fun whatTheSessionRefusesIsntShown() = test { rig ->
        rig.begin()
        rig.add("one")
        while (!rig.w.isLast) rig.flow.next(rig.w.at)
        rig.finish()
        val before = rig.state
        val field = Field({ rig.w.listing.text }, { rig.type(it) })
        field.type('x')
        assertEquals("", field.shown.text)
        assertEquals(before, rig.state)
    }
}
