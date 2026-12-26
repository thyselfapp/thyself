package io.github.thyselfapp.export

import io.github.thyselfapp.session.Answer
import io.github.thyselfapp.session.Fragment
import kotlin.test.Test
import kotlin.test.assertEquals

class OrderedAnswersTest {
    @Test
    fun answersFollowThePromptsAndUnknownOnesComeLastAsStored() {
        val fragment = Fragment(
            "f",
            "a worry",
            chosen = true,
            answers = listOf(
                Answer("later_two", "Later?", "Second unknown."),
                Answer("anxious_dangers", "Dangers?", "Third."),
                Answer("later_one", "Another later?", "First unknown."),
                Answer("anxious_steps", "Steps?", "First."),
                Answer("anxious_ok", "OK?", "   "),
            ),
            comesTo = "",
        )
        assertEquals(
            listOf("anxious_steps", "anxious_dangers", "later_two", "later_one"),
            orderedAnswers(fragment).map { it.promptId },
        )
    }
}
