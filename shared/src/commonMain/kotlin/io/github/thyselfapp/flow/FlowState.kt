package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.fragment

// None of these types' toString holds what the user wrote.

/** The texts shown with a session, given by the screen that loads the resources. */
class PracticeTexts(val questions: Map<Question, String>, val prompts: Map<Prompt, String>)

enum class Screen { LOADING, START, WRITING }

/** What is being waited for. While it is, nothing the user does changes anything. */
enum class Underway { OPENING, STARTING, DELETING }

/**
 * Where a tap was drawn: the session, the step, and the fragment being changed there. A tap for anything else than
 * what's there now does nothing, so a late Remove can't remove the fragment that was opened after it.
 */
data class At(val sessionId: String, val step: Step, val editing: String?)

/** A field on the unpacking step: an answer to [prompt], or the closing line when it is null. */
data class FieldKey(val fragmentId: String, val prompt: Prompt?)

/** The one-line field of a listing step. [editing] is the ID of the fragment it changes. */
data class ListingField(val text: String = "", val editing: String? = null) {
    override fun toString() = "ListingField(editing=${editing != null})"
}

/** A question to answer before something is done. */
sealed interface Ask {
    data class RemoveFragment(val at: At, val fragmentId: String) : Ask
}

/** What was typed into each field, exactly. Its toString says nothing of it. */
class FieldTexts private constructor(private val texts: Map<FieldKey, String>) {
    constructor() : this(emptyMap())

    operator fun get(key: FieldKey): String? = texts[key]

    fun with(key: FieldKey, text: String) = FieldTexts(texts + (key to text))

    fun without(fragmentId: String) = FieldTexts(texts.filterKeys { it.fragmentId != fragmentId })

    override fun equals(other: Any?) = other is FieldTexts && other.texts == texts

    override fun hashCode() = texts.hashCode()

    override fun toString() = "FieldTexts(${texts.size})"
}

/** The open session. [typed] holds each field as the user typed it, which the session can't: it drops blank answers. */
data class Writing(
    val session: Session,
    val step: Step,
    /** The steps that can be reached, in order. */
    val steps: List<Step>,
    val typed: FieldTexts,
    val listing: ListingField,
) {
    val at get() = At(session.id, step, listing.editing)
    val isLast get() = step == steps.last()

    fun text(key: FieldKey): String = typed[key] ?: session.fragment(key.fragmentId)?.let { f ->
        if (key.prompt == null) f.comesTo else f.answers.firstOrNull { it.promptId == key.prompt.id }?.text
    }.orEmpty()

    override fun toString() = "Writing(step=$step, steps=${steps.size}, fragments=${session.notes.sumOf {
        it.fragments.size
    }})"
}

/** Everything a screen draws. [writing] is the one session held, which stays while the start screen is up. */
data class FlowState(
    val screen: Screen = Screen.LOADING,
    val writing: Writing? = null,
    val unreadableDraft: String? = null,
    /** Whether there's an unfinished session is unknown, so nothing is offered. */
    val readFailed: Boolean = false,
    val underway: Underway? = null,
    val ask: Ask? = null,
) {
    /** Nothing is being waited for and no question is open. */
    val idle get() = underway == null && ask == null

    val canStart get() = screen == Screen.START && writing == null && unreadableDraft == null && !readFailed &&
        underway == null
}
