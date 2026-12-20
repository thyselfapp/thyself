package io.github.thyselfapp.session

/** The prompts for unpacking, in the spec's order. An ID is stored with every answer: never change or reuse one. */
enum class Prompt(val id: String, val question: Question, val inShortMode: Boolean) {
    ANXIOUS_STEPS("anxious_steps", Question.ANXIOUS, true),
    ANXIOUS_OTHERS("anxious_others", Question.ANXIOUS, false),
    ANXIOUS_WHEN("anxious_when", Question.ANXIOUS, false),
    ANXIOUS_FEELING("anxious_feeling", Question.ANXIOUS, false),
    ANXIOUS_POINTS_TO("anxious_points_to", Question.ANXIOUS, false),
    ANXIOUS_DANGERS("anxious_dangers", Question.ANXIOUS, true),
    ANXIOUS_OK("anxious_ok", Question.ANXIOUS, false),
    UPSET_BOTHERS("upset_bothers", Question.UPSET, true),
    UPSET_FRIEND("upset_friend", Question.UPSET, true),
    EXCITED_DESCRIBE("excited_describe", Question.EXCITED, false),
    EXCITED_MISSING("excited_missing", Question.EXCITED, true),
    EXCITED_TALK("excited_talk", Question.EXCITED, false),
    EXCITED_CHANGE("excited_change", Question.EXCITED, true),
    EXCITED_LIKE_THIS("excited_like_this", Question.EXCITED, false),
    ;

    companion object {
        fun fromId(id: String): Prompt? = entries.firstOrNull { it.id == id }
    }
}

/** A prompt with its text as shown, so an ID and a text can't be paired wrongly. */
data class ShownPrompt(val prompt: Prompt, val text: String)
