package io.github.thyselfapp.screens

import io.github.thyselfapp.export.ExportText
import io.github.thyselfapp.flow.PracticeTexts
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.allStringResources
import io.github.thyselfapp.shared.resources.lock_ask
import io.github.thyselfapp.shared.resources.lock_ask_change
import org.jetbrains.compose.resources.getString

/**
 * The questions and prompts as the session stores them, read from `practice.xml`. A question's key is
 * `question_` and its name, a prompt's key is its ID, so a text can't be paired with the wrong one.
 */
suspend fun loadPracticeTexts(): PracticeTexts {
    suspend fun text(key: String) = getString(Res.allStringResources.getValue(key))
    return PracticeTexts(
        questions = Question.entries.associateWith { text("question_${it.name.lowercase()}") },
        prompts = Prompt.entries.associateWith { text(it.id) },
    )
}

/** The export's fixed words, read from `export.xml`, and the credit from `practice.xml`. */
suspend fun loadExportText(): ExportText = exportTextFrom { getString(Res.allStringResources.getValue(it)) }

/** Where each word comes from, apart from where it's read, so a test can read the files itself. */
internal suspend fun exportTextFrom(text: suspend (key: String) -> String): ExportText {
    suspend fun word(name: String) = text("export_$name")
    return ExportText(
        title = word("title"),
        dateRange = word("date_range"),
        startedFull = word("started_full"),
        startedShort = word("started_short"),
        notFinished = word("not_finished"),
        introFull = word("intro_full"),
        introShort = word("intro_short"),
        rangeIntro = word("range_intro"),
        fragments = word("fragments"),
        nothingWritten = word("nothing_written"),
        unpacked = word("unpacked"),
        comesTo = word("comes_to"),
        sessionsMany = word("sessions_many"),
        sessionsOne = word("sessions_one"),
        sessionsNone = word("sessions_none"),
        credit = text("credit"),
    )
}

/** What Android's prompt for the PIN or fingerprint says that it's for. */
data class LockTexts(val unlock: String, val change: String)

/** Read once, because the prompt can be asked for before anything is drawn. */
suspend fun loadLockTexts() = LockTexts(getString(Res.string.lock_ask), getString(Res.string.lock_ask_change))
