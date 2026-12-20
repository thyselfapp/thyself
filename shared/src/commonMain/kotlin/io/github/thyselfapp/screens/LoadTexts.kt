package io.github.thyselfapp.screens

import io.github.thyselfapp.flow.PracticeTexts
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.allStringResources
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
