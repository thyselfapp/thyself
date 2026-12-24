package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ListingTest {
    private fun Rig.texts() = session.notes.flatMap { it.fragments }.map { it.text }

    @Test
    fun addingKeepsTheFragmentAndClearsTheField() = test { rig ->
        rig.begin()
        rig.add("  first  ")
        assertEquals(listOf("first"), rig.texts())
        assertEquals(ListingField(), rig.w.listing)
        rig.add("   ")
        rig.flow.addOrSave(rig.w.at)
        assertEquals(listOf("first"), rig.texts())
    }

    @Test
    fun theTextInTheFieldIsKeptOnceOnEachWayOut() = test { rig ->
        rig.begin()
        val ways = listOf<(Rig) -> Unit>(
            {
                it.flow.next(it.w.at)
                it.flow.back(it.w.at)
            },
            { it.flow.appBackgrounded() },
            { it.flow.addOrSave(it.w.at) },
        )
        ways.forEachIndexed { i, way ->
            rig.type("word $i")
            way(rig)
            assertEquals(i + 1, rig.texts().size, "way $i")
            assertEquals("word $i", rig.texts().last())
        }
        rig.type("by going back")
        rig.flow.back(rig.w.at)
        assertEquals(Screen.START, rig.state.screen)
        assertEquals(4, rig.texts().size)
        assertEquals("by going back", rig.texts().last())
    }

    @Test
    fun anEditIsKeptInItsOwnFragmentOnEachWayOut() {
        val ways = mapOf<String, (Rig) -> Unit>(
            "next" to { it.flow.next(it.w.at) },
            "back a step" to { it.flow.back(it.w.at) },
            "background" to { it.flow.appBackgrounded() },
        )
        for ((name, way) in ways) {
            test { rig ->
                rig.begin()
                rig.flow.next(rig.w.at)
                rig.add("one")
                rig.add("two")
                val ids = rig.ids()
                rig.flow.editFragment(rig.w.at, ids.first())
                rig.type("one edited")
                way(rig)
                assertEquals(listOf("one edited", "two"), rig.texts(), name)
                assertEquals(ids, rig.ids(), name)
                assertEquals(ListingField(), rig.w.listing, name)
            }
        }
    }

    @Test
    fun anEditIsKeptWhenLeavingForTheStartScreen() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.flow.editFragment(rig.w.at, rig.ids().first())
        rig.type("one edited")
        rig.flow.back(rig.w.at)
        rig.settle()
        assertEquals(Screen.START, rig.state.screen)
        assertEquals(listOf("one edited"), rig.texts())
        assertEquals(rig.session, rig.storage.disk)
    }

    @Test
    fun aSessionWithOneWordStillInTheFieldIsNotEmptyWhenLeft() = test { rig ->
        rig.begin()
        rig.type("only word")
        rig.flow.back(rig.w.at)
        rig.settle()
        assertEquals(listOf("only word"), rig.texts())
        assertEquals(rig.session, rig.storage.disk)
        assertEquals(false, rig.storage.calls.contains("delete"))
    }

    @Test
    fun tappingAChipEditsItInTheFieldAndSaveChangesOnlyThatFragment() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.add("two")
        val (first, second) = rig.ids()
        rig.flow.editFragment(rig.w.at, first)
        assertEquals(ListingField("one", first), rig.w.listing)
        rig.type("one changed")
        rig.flow.addOrSave(rig.w.at)
        assertEquals(listOf("one changed", "two"), rig.texts())
        assertEquals(ListingField(), rig.w.listing)
        assertEquals(listOf(first, second), rig.ids())
    }

    @Test
    fun tappingAnotherChipDuringAnEditSavesTheEditIntoItsOwnFragment() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.add("two")
        val (first, second) = rig.ids()
        rig.flow.editFragment(rig.w.at, first)
        rig.type("one edited")
        rig.flow.editFragment(rig.w.at, second)
        assertEquals(listOf("one edited", "two"), rig.texts())
        assertEquals(ListingField("two", second), rig.w.listing)
    }

    @Test
    fun typedTextIsAddedBeforeAChipIsEdited() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.type("new")
        rig.flow.editFragment(rig.w.at, rig.ids().first())
        assertEquals(listOf("one", "new"), rig.texts())
        assertEquals("one", rig.w.listing.text)
    }

    @Test
    fun cancelLeavesTheFragmentAsItWas() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.flow.editFragment(rig.w.at, rig.ids().first())
        rig.type("changed my mind")
        rig.flow.cancelEdit(rig.w.at)
        assertEquals(listOf("one"), rig.texts())
        assertEquals(ListingField(), rig.w.listing)
    }

    @Test
    fun savingABlankLeavesTheFragmentAsItWas() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.flow.editFragment(rig.w.at, rig.ids().first())
        rig.type("  ")
        rig.flow.addOrSave(rig.w.at)
        assertEquals(listOf("one"), rig.texts())
        assertNull(rig.w.listing.editing)
    }

    @Test
    fun removingAFragmentWithNoWritingNeedsNoQuestion() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.flow.editFragment(rig.w.at, rig.ids().first())
        rig.flow.removeEdited(rig.w.at)
        assertEquals(emptyList(), rig.texts())
        assertNull(rig.state.ask)
    }

    @Test
    fun removingAFragmentWithWritingAsksFirstAndNoChangesNothing() = test { rig ->
        rig.begin()
        rig.add("one")
        val id = rig.ids().first()
        rig.flow.next(rig.w.at)
        rig.flow.toggleChosen(rig.w.at, id)
        rig.flow.comesTo(rig.w.at, id, "written")
        rig.flow.back(rig.w.at)
        rig.flow.editFragment(rig.w.at, id)
        rig.type("one, not saved")
        rig.flow.removeEdited(rig.w.at)
        val ask = rig.state.ask
        assertEquals(Ask.RemoveFragment(rig.w.at, id), ask)
        val before = rig.state.writing
        rig.flow.reply(ask!!, yes = false)
        assertNull(rig.state.ask)
        assertEquals(before, rig.state.writing)
        assertEquals(ListingField("one, not saved", id), rig.w.listing)
        assertEquals(listOf("one"), rig.texts())
        rig.flow.removeEdited(rig.w.at)
        rig.flow.reply(rig.state.ask!!, yes = true)
        assertEquals(emptyList(), rig.texts())
        assertEquals(FieldTexts(), rig.w.typed)
    }

    @Test
    fun aShortSessionTakesOneFragmentAndTheFieldGoesWithIt() = test { rig ->
        rig.begin(Mode.SHORT)
        rig.add("one")
        rig.type("a second")
        assertEquals("", rig.w.listing.text)
        rig.flow.addOrSave(rig.w.at)
        assertEquals(listOf("one"), rig.texts())
        rig.flow.editFragment(rig.w.at, rig.ids().first())
        rig.type("one, edited")
        rig.flow.addOrSave(rig.w.at)
        assertEquals(listOf("one, edited"), rig.texts())
    }

    @Test
    fun typingOnAnUnpackingStepDoesNothing() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.flow.next(rig.w.at)
        rig.type("nowhere")
        assertEquals("", rig.w.listing.text)
        assertEquals(Question.ANXIOUS, rig.w.step.question)
    }

    @Test
    fun theSessionIsSavedAsItChanges() = test { rig ->
        rig.begin()
        rig.add("one")
        rig.add("two")
        rig.settle()
        assertEquals(rig.session, rig.storage.disk)
        assertEquals(Prompt.entries.size, 14)
    }
}
