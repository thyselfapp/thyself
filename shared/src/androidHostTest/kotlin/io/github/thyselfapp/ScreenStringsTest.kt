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
        "backup_title" to "Backup",
        "backup_about" to
            "A backup is one file with all your sessions, locked with a passphrase. Keep it somewhere " +
            "other than this phone.",
        "backup_save" to "Save a backup",
        "restore_start" to "Restore from a backup",
        "backup_lost" to
            "Without the passphrase, nobody can open the backup, and that includes you. Thyself " +
            "doesn't keep it, so write it down somewhere safe.",
        "backup_words" to
            "Four or more random words with spaces between them work well. Avoid names, dates and " +
            "well-known phrases.",
        "passphrase" to "Passphrase",
        "passphrase_again" to "The same passphrase again",
        "passphrase_show" to "Show it",
        "passphrase_hide" to "Hide it",
        "passphrase_easy" to "That's too easy to guess. Try adding another word or two.",
        "passphrase_checking" to "Checking how hard it is to guess.",
        "passphrase_unchecked" to "The passphrase couldn't be checked, so the backup can't be saved yet.",
        "passphrase_differs" to "The two aren't the same yet.",
        "backup_choose" to "Choose where to save it",
        "backup_working" to "This takes a few seconds.",
        "backup_saved" to "Backup saved.",
        "backup_failed" to "The backup wasn't saved. Try again, under a new name.",
        "backup_too_big" to
            "You've written more than one backup can hold, so it wasn't saved. You can still share " +
            "your sessions from Past sessions.",
        "backup_not_empty" to
            "That file already has something in it, so it was left as it is. Save the backup under a " +
            "new name.",
        "restore_open" to "Open it",
        "restore_no_picker" to "Choosing a file didn't start.",
        "restore_unreadable" to "That file couldn't be read.",
        "restore_too_big" to
            "That file is too big for this version of Thyself. If it's a backup, update the app to " +
            "open it.",
        "restore_not_backup" to "That file isn't a Thyself backup, or part of it is missing.",
        "backup_newer" to "That backup was made by a newer version of Thyself. Update the app to open it.",
        "restore_wrong" to "That didn't open it. Either the passphrase is different, or the file is damaged.",
        "restore_has_one" to "1 session in the backup.",
        "restore_has_many" to "%1\$d sessions in the backup.",
        "restore_new_none" to "They're all on this phone already.",
        "restore_new_one" to "1 of them isn't on this phone yet.",
        "restore_new_many" to "%1\$d of them aren't on this phone yet.",
        "restore_different_one" to
            "1 isn't the same as the one on this phone, which stays as it is. Keep the backup if you " +
            "may want its version.",
        "restore_different_many" to
            "%1\$d aren't the same as the ones on this phone, which stay as they are. Keep the backup " +
            "if you may want its versions.",
        "restore_bad_one" to "1 can't be read, and won't be added.",
        "restore_bad_many" to "%1\$d can't be read, and won't be added.",
        "restore_draft_stays" to
            "The unfinished session in the backup can't be added while you have one here. It stays in " +
            "the backup.",
        "restore_add" to "Add them",
        "restore_added_one" to "1 session added.",
        "restore_added_many" to "%1\$d sessions added.",
        "restore_failed" to "The sessions couldn't be added. Nothing on this phone has changed.",
        "restore_full" to "Your phone is out of space, so no sessions were added.",
        "settings_title" to "Settings",
        "setting_on" to "On",
        "setting_off" to "Off",
        "hide_title" to "Hide from screenshots",
        "hide_about" to
            "Keeps Thyself out of screenshots, screen recordings and the list of recent apps. " +
            "Your keyboard can still show in a recording.",
        "hide_with_lock" to "Always on while Thyself asks before opening.",
        "setting_failed" to "That couldn't be saved, so nothing has changed.",
        "lock_title" to "Ask before opening",
        "lock_about" to
            "Asks for your fingerprint, face, PIN, pattern or password when Thyself starts, and " +
            "when you come back after a minute or more.",
        "lock_no_pin" to
            "Your phone has no PIN, pattern or password, so there's nothing to ask for. You can " +
            "set one in Android's settings.",
        "lock_locked" to "Thyself is locked.",
        "lock_unlock" to "Unlock",
        "lock_ask" to "Unlock Thyself",
        "lock_ask_change" to "Confirm it's you",
        "lock_failed" to
            "Android couldn't ask for your PIN or fingerprint, so Thyself can't ask before " +
            "opening.",
        "about_title" to "About Thyself",
        "about_version" to "Version %1\$s",
        "about_private" to
            "Thyself keeps what you write on this phone. It can't use the internet, has no " +
            "account and collects nothing. It hands your words to other apps only when you share " +
            "them, copy them, save a backup or use the menu on selected text.",
        "about_keyboard" to
            "Your keyboard sees what you type. Thyself asks it not to learn from that, but what " +
            "it does is up to the keyboard.",
        "about_article" to "Open the article",
        "about_archived" to "Open an archived copy",
        "about_not_endorsed" to "Thyself isn't made or endorsed by The School of Life.",
        "about_licence" to
            "Thyself is free software under the GNU General Public License, version 3 or later. " +
            "It comes with no warranty.",
        "about_source" to "Open the source code",
        "link_failed" to "No app on this phone opened the link. The address is %1\$s",
        "licences_title" to "Licences",
        "licences_about" to "Thyself is built with these.",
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
