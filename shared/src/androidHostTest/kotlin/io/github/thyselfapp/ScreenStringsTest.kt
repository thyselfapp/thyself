package io.github.thyselfapp

import io.github.thyselfapp.screens.promptResource
import io.github.thyselfapp.screens.splitAsk
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Reads the files from the module directory, as PracticeStringsTest does. Holds its own copy of every text, so that
// changing one in the file fails it.
class ScreenStringsTest {
    private fun stringsOf(name: String): List<Pair<String, String>> {
        val file = File("src/commonMain/composeResources/values/$name")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val found = mutableListOf<Pair<String, String>>()
        val children = root.childNodes
        for (i in 0 until children.length) {
            val element = children.item(i) as? Element ?: continue
            if (element.tagName == "string") found += element.getAttribute("name") to element.textContent
        }
        return found
    }

    private val expected = linkedMapOf(
        "app_name" to "Thyself",
        "start_full" to "Full session",
        "start_full_time" to "20 to 30 minutes",
        "start_short" to "Short session",
        "start_short_time" to "About 5 minutes",
        "draft_continue" to "Continue your session",
        "draft_started" to "Started on %1\$s",
        "draft_delete" to "Delete it",
        "draft_delete_ask" to "Delete this session? What you wrote in it will be gone.",
        "back" to "Back",
        "next" to "Next",
        "add" to "Add",
        "save" to "Save",
        "finish" to "Finish",
        "cancel" to "Cancel",
        "part_of" to "Question %1\$d of 3",
        "part_last" to "Last part",
        "finish_ask" to "Finish this session? You won't be able to change it afterwards.",
        "finished" to "Session saved.",
        "fragment_edit" to "Change \"%1\$s\"",
        "fragment_remove" to "Remove",
        "fragment_remove_ask" to "Remove this? What you wrote about it will be gone too.",
        "fragment_has_writing" to "You wrote about this",
        "fragment_field" to "A word or two",
        "two_chosen" to "That's two. To choose another, put one back.",
        "not_saved_full" to
            "Your phone is out of space, so your latest changes aren't saved yet. They're still here.",
        "not_saved" to "Your latest changes aren't saved yet. They're still here.",
        "cannot_start" to "The session couldn't be started.",
        "cannot_finish" to "The session couldn't be finished. What you wrote is still here.",
        "cannot_delete" to "The session couldn't be deleted.",
        "cannot_open" to "Your sessions couldn't be opened.",
        "try_again" to "Try again",
        "draft_unreadable" to "Your unfinished session can't be read. You can delete it and start another.",
        "damaged" to "The file with your sessions is damaged and can't be opened.",
        "damaged_open" to "The file with your sessions is damaged, so your latest changes can't be saved to it. " +
            "They're still here.",
        "damaged_new" to "Start a new file",
        "damaged_ask" to "Start a new file? Thyself can't open the damaged one, so the sessions in it won't be " +
            "shown any more. It stays on this phone until you uninstall Thyself or clear its data.",
        "damaged_ask_open" to "Start a new file? This session goes on in it. Thyself can't open the damaged one, " +
            "so the older sessions won't be shown any more. It stays on this phone until you uninstall Thyself or " +
            "clear its data.",
        "newer" to "Your sessions were saved by a newer version of Thyself. Update the app to open them.",
        "history_title" to "Past sessions",
        "unreadable_mark" to "Can't be read",
        "reading_unreadable" to "This session can't be read. You can delete it, but not share it.",
        "left_out" to
            "You didn't choose this one. If you share or copy, it's listed, but what you wrote about it is left out.",
        "share" to "Share",
        "copy" to "Copy",
        "session_delete" to "Delete this session",
        "session_deleted" to "Session deleted.",
        "session_gone" to "That session is no longer there.",
        "none_readable" to "None of these sessions can be read.",
        "copy_too_long" to "This is too long to copy. Share it instead.",
        "copied_older" to "Copied. On this version of Android, other apps may be able to see what you copied.",
        "cannot_share" to "Sharing didn't start.",
        "cannot_copy" to "It couldn't be copied.",
        "cache_full" to "Your phone is out of space, so this couldn't be shared.",
        "draft_export" to "Share or copy it",
        "range_title" to "Share several sessions",
        "range_last7" to "Last 7 days",
        "range_last30" to "Last 30 days",
        "range_all" to "Everything",
        "range_between" to "Between two dates",
        "range_from" to "From",
        "range_to" to "To",
        "left_out_ask_one" to "Leave one session out? It can't be read.",
        "left_out_ask_many" to "Leave %1\$d sessions out? They can't be read.",
        "left_out_yes" to "Leave out and go on",
    )

    @Test
    fun theFileHasEveryKeyWithItsTextAndNothingElse() {
        val found = stringsOf("strings.xml")
        assertEquals(found.map { it.first }.toSet().size, found.size, "A key twice")
        assertEquals(expected, found.toMap())
        assertEquals(expected.keys.toList(), found.map { it.first }, "Order of the strings")
    }

    @Test
    fun nothingNeedsEscapingForComposeResources() {
        for ((key, text) in stringsOf("strings.xml")) {
            assertTrue('\\' !in text, "Backslash in $key")
            assertEquals(text.trim(), text, "Edge white space in $key")
            assertTrue('\n' !in text, "Line break in $key")
        }
    }

    @Test
    fun practiceHasExactlyOnePromptForEachPromptId() {
        val names = stringsOf("practice.xml").map { it.first }
        for (prompt in Prompt.entries) assertEquals(1, names.count { it == prompt.id }, "Prompt ${prompt.id}")
        for (question in Question.entries) {
            assertEquals(1, names.count { it == "question_${question.name.lowercase()}" }, "Question $question")
        }
        // Every other string that starts like a question's prompts is one of the headings, and nothing else.
        val headings = setOf("anxious_practical", "anxious_emotional", "anxious_worst_case")
        val starts = setOf("anxious", "upset", "excited")
        val promptLike = names.filter { it.substringBefore('_') in starts && it !in headings }
        assertEquals(Prompt.entries.map { it.id }.sorted(), promptLike.sorted(), "A prompt without an ID")
    }

    @Test
    fun everyQuestionIsItsFirstSentenceAndWhatFollowsIt() {
        val strings = stringsOf("strings.xml").toMap()
        for (key in listOf(
            "draft_delete_ask",
            "finish_ask",
            "fragment_remove_ask",
            "damaged_ask",
            "damaged_ask_open",
        )) {
            val text = strings.getValue(key)
            val (question, detail) = splitAsk(text)
            assertTrue(question.endsWith("?") && question.count { it == '?' } == 1, "$key: the question")
            assertEquals(text, "$question ${detail ?: error("$key: nothing after the question")}", key)
        }
        assertEquals("One." to null, splitAsk("One."))
        assertEquals("One?" to "Two. Three.", splitAsk("One? Two. Three."))
    }

    @Test
    fun everyPromptHasItsText() {
        // Looked up by group, so a prompt in the wrong group fails here and not on a phone, and each one's string is
        // the one named for its stored ID.
        Prompt.entries.forEach {
            assertEquals(it.id, promptResource(it).key, it.name)
        }
    }
}
