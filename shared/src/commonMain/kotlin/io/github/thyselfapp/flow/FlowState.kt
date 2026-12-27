package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.canAddFragment
import io.github.thyselfapp.session.fragment
import io.github.thyselfapp.session.isEmpty
import io.github.thyselfapp.storage.StorageException.Kind

// None of these types' toString holds what the user wrote.

/** The texts shown with a session, given by the screen that loads the resources. */
class PracticeTexts(val questions: Map<Question, String>, val prompts: Map<Prompt, String>)

enum class Screen { LOADING, START, WRITING }

/** What is being waited for. While it is, nothing the user does changes anything. */
enum class Underway { OPENING, STARTING, FINISHING, DELETING, NEW_FILE, PUTTING_BACK }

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

    data class FinishSession(val at: At) : Ask

    data class DeleteDraft(val id: String) : Ask

    /** [carries] is whether the session held goes on in the new file. */
    data class NewFile(val sessionId: String?, val carries: Boolean) : Ask
}

/** What the last thing that failed was, until something else is done. */
sealed interface Failure {
    data class Start(val mode: Mode) : Failure

    data object Finish : Failure

    data class Delete(val id: String) : Failure
}

/** The one thing to tell the user. It's worked out from the state, in this order, and never remembered. */
enum class Message {
    DAMAGED_OPEN,
    DAMAGED,
    NEWER,
    NOT_SAVED_FULL,
    NOT_SAVED,
    CANNOT_FINISH,
    CANNOT_DELETE,
    CANNOT_START,
    DRAFT_UNREADABLE,
    CANNOT_OPEN,
    FINISHED,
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

    /**
     * Whether a listing step has its field: while a fragment is being changed, and while another may be added (a
     * short session has one for each question). The screen draws it from this, and typing is let in by it.
     */
    val listingFieldShown
        get() = step.kind == Step.Kind.LISTING &&
            (listing.editing != null || step.question?.let { session.canAddFragment(it, "x") } == true)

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
    /** DAMAGED or NEWER: the file can't be used, whatever else happens. */
    val file: Kind? = null,
    /** The held session isn't in the file, and why it couldn't be put there if that's been tried. */
    val missing: Kind? = null,
    /** Why the last save failed, until one works. */
    val saveFailed: Kind? = null,
    val failed: Failure? = null,
    val finished: Boolean = false,
) {
    /** Nothing is being waited for and no question is open. */
    val idle get() = underway == null && ask == null

    val canStart get() = screen == Screen.START && writing == null && unreadableDraft == null && !readFailed &&
        file == null && underway == null

    /** The database can be used, and it's known whether there's an unfinished session. */
    val canBackUp get() = screen == Screen.START && underway == null && !readFailed && file == null

    /** The settings can be opened. They don't need the database. */
    val canSet get() = screen == Screen.START && underway == null

    /** An empty session has nothing to lose, so nothing is said about saving it. */
    private val hasSomething get() = writing?.session?.isEmpty() == false

    /** There's an unfinished session to back up, readable or not. */
    val hasUnfinished get() = hasSomething || unreadableDraft != null

    /** The unfinished session can be shared: it has something in it, and nothing is being done with it. */
    val canShare get() = hasSomething && underway == null

    val message: Message?
        get() = when {
            file == Kind.DAMAGED && hasSomething -> Message.DAMAGED_OPEN

            file == Kind.DAMAGED -> Message.DAMAGED

            file == Kind.NEWER -> Message.NEWER

            missing != null && hasSomething -> notSaved(missing)

            failed == Failure.Finish -> Message.CANNOT_FINISH

            // What the user just asked for comes before the save.
            failed is Failure.Delete -> Message.CANNOT_DELETE

            // Not while a finish or a delete is under way: DraftSaver says Failed for those too.
            saveFailed != null && hasSomething && underway == null -> notSaved(saveFailed)

            failed is Failure.Start -> Message.CANNOT_START

            unreadableDraft != null -> Message.DRAFT_UNREADABLE

            readFailed -> Message.CANNOT_OPEN

            finished -> Message.FINISHED

            else -> null
        }

    private fun notSaved(kind: Kind) = if (kind == Kind.FULL) Message.NOT_SAVED_FULL else Message.NOT_SAVED
}

internal fun FlowState.noted(kind: Kind) =
    if (file == null && (kind == Kind.DAMAGED || kind == Kind.NEWER)) copy(file = kind) else this

/** What there is to tap, as far as a tap can change it. It has no words in it. See [layout]. */
data class Layout(
    val screen: Screen,
    val message: Message?,
    val ask: Ask?,
    val at: At?,
    val fragments: Int,
    val chosen: List<String>,
    val canBackUp: Boolean,
    val canSet: Boolean,
)

/** When this changes, something else can be under the finger. Typing doesn't change it. */
val FlowState.layout: Layout
    get() {
        val fragments = writing?.session?.notes.orEmpty().flatMap { it.fragments }
        val chosen = fragments.filter { it.chosen }.map { it.id }
        return Layout(screen, message, ask, writing?.at, fragments.size, chosen, canBackUp, canSet)
    }
