package io.github.thyselfapp.session

import kotlin.time.Instant

// A call that isn't allowed returns the same session.

fun Session.canChoose(id: String): Boolean {
    val fragment = fragment(id)
    return finishedAt == null && fragment != null && !fragment.chosen &&
        (mode == Mode.SHORT || notesOf(id)?.fragments.orEmpty().count { it.chosen } < 2)
}

/** In short mode this moves the one choice. */
fun Session.choose(id: String): Session {
    if (!canChoose(id)) return this
    return mapFragments {
        when {
            it.id == id -> it.copy(chosen = true)
            mode == Mode.SHORT -> it.copy(chosen = false)
            else -> it
        }
    }
}

/** Keeps what was written, so choosing again gives it back. */
fun Session.unchoose(id: String): Session {
    if (finishedAt != null || fragment(id)?.chosen != true) return this
    return mapFragment(id) { it.copy(chosen = false) }
}

fun Session.removeFragment(id: String): Session {
    if (finishedAt != null || fragment(id) == null) return this
    return mapFragments { if (it.id == id) null else it }
}

private fun Session.canAnswer(fragment: Fragment?, prompt: Prompt) =
    finishedAt == null && fragment != null && fragment.chosen &&
        notesOf(fragment.id)?.question == prompt.question && (mode == Mode.FULL || prompt.inShortMode)

/** A blank [text] removes the answer. */
fun Session.answer(fragmentId: String, shown: ShownPrompt, text: String): Session {
    val fragment = fragment(fragmentId)
    val prompt = shown.prompt
    if (fragment == null || !canAnswer(fragment, prompt)) return this
    val others = fragment.answers.filter { it.promptId != prompt.id }
    val new = Answer(prompt.id, shown.text, text)
    val answers = when {
        text.isBlank() -> others
        others.size == fragment.answers.size -> others + new
        else -> fragment.answers.map { if (it.promptId == prompt.id) new else it }
    }
    return if (answers == fragment.answers) this else mapFragment(fragmentId) { it.copy(answers = answers) }
}

fun Session.setComesTo(fragmentId: String, text: String): Session {
    if (finishedAt != null || fragment(fragmentId)?.chosen != true) return this
    return mapFragment(fragmentId) { it.copy(comesTo = text) }
}

fun Session.finish(at: Instant): Session = if (finishedAt !=
    null
) {
    this
} else {
    copy(finishedAt = at.roundedDownToMillisecond())
}
