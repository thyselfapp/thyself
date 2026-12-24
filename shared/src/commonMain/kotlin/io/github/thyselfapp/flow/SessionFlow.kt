package io.github.thyselfapp.flow

import io.github.thyselfapp.flow.Step.Kind.LISTING
import io.github.thyselfapp.flow.Step.Kind.UNPACKING
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.ShownPrompt
import io.github.thyselfapp.session.answer
import io.github.thyselfapp.session.canAddFragment
import io.github.thyselfapp.session.choose
import io.github.thyselfapp.session.fragment
import io.github.thyselfapp.session.hasWriting
import io.github.thyselfapp.session.isEmpty
import io.github.thyselfapp.session.notesOf
import io.github.thyselfapp.session.setComesTo
import io.github.thyselfapp.session.startSession
import io.github.thyselfapp.session.unchoose
import io.github.thyselfapp.storage.Draft
import io.github.thyselfapp.storage.DraftSaver
import io.github.thyselfapp.storage.SessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.UtcOffset
import kotlin.time.Instant

/** The state and the saver change together, in one step. */
private data class Core(val state: FlowState = FlowState(), val saver: DraftSaver? = null)

@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class StateView(private val core: StateFlow<Core>) : StateFlow<FlowState> {
    override val value get() = core.value.state
    override val replayCache get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<FlowState>): Nothing {
        core.map { it.state }.distinctUntilChanged().collect(collector)
        awaitCancellation()
    }
}

/**
 * The state of the session screens, and what the user can do. No Compose and no Android. Make one for the process,
 * with a [scope] that outlives every screen. [now] and [offsetAt] are called when a session starts.
 *
 * Every change is a pure step from one [Core] to the next, applied with compare-and-set, so threads and quick taps
 * meet in one order and none is lost. The saver is told afterwards, with the newest session. A tap carries the [At] it
 * was drawn for, and does nothing if the session or step has changed, if something is under way or a question is open.
 */
@Suppress("TooManyFunctions") // One function for each thing a user can do.
class SessionFlow internal constructor(
    private val storage: FlowStorage,
    private val now: () -> Instant,
    private val offsetAt: (Instant) -> UtcOffset,
    private val texts: PracticeTexts,
    private val scope: CoroutineScope,
) {
    constructor(
        store: SessionStore,
        now: () -> Instant,
        offsetAt: (Instant) -> UtcOffset,
        texts: PracticeTexts,
        scope: CoroutineScope,
    ) : this(store.forFlow(), now, offsetAt, texts, scope)

    private val core = MutableStateFlow(Core())

    val state: StateFlow<FlowState> = StateView(core)

    private fun update(change: (Core) -> Core?): Core? {
        while (true) {
            val old = core.value
            val new = change(old)
            if (new != null && new != old) {
                if (!core.compareAndSet(old, new)) continue
                // A new saver starts with what it was made from.
                val changed = old.state.writing?.session != new.state.writing?.session
                if (changed && old.saver === new.saver) pushToSaver()
            }
            return new
        }
    }

    // Reads the newest each time and looks again afterwards, so that an older version can't be the last one given.
    private fun pushToSaver() {
        do {
            val c = core.value
            val session = c.state.writing?.session ?: return
            c.saver?.change(session)
        } while (core.value.state.writing?.session != session)
    }

    private fun Core.with(change: FlowState.() -> FlowState) = copy(state = state.change())

    private fun current(c: Core, at: At): Writing? = c.state.writing?.takeIf {
        c.state.screen == Screen.WRITING && c.state.idle && it.at == at
    }

    private fun edit(at: At, change: (Writing) -> Writing?) {
        update { c -> current(c, at)?.let(change)?.let { w -> c.with { copy(writing = w) } } }
    }

    private suspend fun <T> attempt(work: suspend () -> T) =
        runCatching { work() }.onFailure { if (it is CancellationException) throw it }

    // Starting and opening

    /** Reads the unfinished session, if nothing is held. */
    fun load() {
        val began = update { c ->
            val s = c.state
            if (s.underway != null || s.writing != null || s.screen == Screen.WRITING) return@update null
            c.with { copy(underway = Underway.OPENING, readFailed = false) }
        }
        if (began != null) scope.launch { open() }
    }

    private suspend fun open() {
        val read = attempt { storage.draft() }
        val draft = read.getOrNull()
        val saver = (draft as? Draft.Open)?.let { DraftSaver(storage, it.session, scope) }
        // An empty session is let go of only once it's deleted.
        val emptied = saver != null && (draft as Draft.Open).session.isEmpty() && attempt { saver.discard() }.isSuccess
        update { c ->
            val open = (draft as? Draft.Open)?.takeUnless { emptied }
            c.copy(saver = saver.takeUnless { emptied }).with {
                copy(
                    screen = Screen.START,
                    underway = null,
                    writing = open?.let { writingOf(it.session) },
                    unreadableDraft = (draft as? Draft.Unreadable)?.id,
                    readFailed = read.isFailure,
                )
            }
        }
    }

    /** Starts a session in [mode], if the start screen offers one. */
    fun start(mode: Mode) {
        val at = now()
        val session = startSession(texts.questions, mode, at, offsetAt(at))
        val began = update { c ->
            if (c.state.canStart) c.with { copy(underway = Underway.STARTING) } else null
        }
        if (began != null) scope.launch { begin(session) }
    }

    private suspend fun begin(session: Session) {
        val result = attempt { storage.start(session) }
        update { c ->
            when {
                c.state.underway != Underway.STARTING -> null

                result.isFailure -> c.with { copy(underway = null) }

                else -> c.copy(saver = DraftSaver(storage, session, scope)).with {
                    copy(screen = Screen.WRITING, writing = writingOf(session), underway = null)
                }
            }
        }
    }

    /** Goes back into the held session, on the step it was left on. */
    fun continueDraft(sessionId: String) {
        update { c ->
            val s = c.state
            if (s.screen == Screen.START && s.idle && s.writing?.session?.id == sessionId) {
                c.with { copy(screen = Screen.WRITING) }
            } else {
                null
            }
        }
    }

    // Moving

    fun next(at: At) = edit(at) { w ->
        val s = w.settled()
        s.steps.dropWhile { it != s.step }.getOrNull(1)?.let(s::movedTo)
    }

    /** On the first step this goes to the start screen, and deletes a session with nothing in it. */
    fun back(at: At) {
        val left = update { c ->
            val w = current(c, at)?.settled() ?: return@update null
            val previous = w.steps.takeWhile { it != w.step }.lastOrNull()
            when {
                previous != null -> c.with { copy(writing = w.movedTo(previous)) }
                w.session.isEmpty() -> c.with { copy(writing = w, underway = Underway.DELETING) }
                else -> c.with { copy(writing = w, screen = Screen.START) }
            }
        }
        if (left?.state?.underway == Underway.DELETING) scope.launch { discardEmpty(left.saver) }
    }

    // A failure is said to nobody: the session stays held, empty, and is tried again the next time the app starts.
    private suspend fun discardEmpty(saver: DraftSaver?) {
        val gone = attempt { saver?.discard() }.isSuccess
        update { c ->
            if (c.state.underway != Underway.DELETING) return@update null
            c.copy(saver = c.saver.takeUnless { gone }).with {
                copy(screen = Screen.START, underway = null, writing = writing.takeUnless { gone })
            }
        }
    }

    /** The app goes to the background, not just turned over. */
    fun appBackgrounded() {
        update { c ->
            val w = c.state.takeIf { it.screen == Screen.WRITING && it.idle }?.writing
            w?.let { c.with { copy(writing = it.settled()) } }
        }
    }

    // The listing step

    fun listingTextChanged(at: At, text: String) = edit(at) { w ->
        val canType = w.step.kind == LISTING && (w.listing.editing != null || w.session.canAddTo(w.step))
        if (canType) w.copy(listing = w.listing.copy(text = text)) else null
    }

    /** Adds what's typed, or saves it into the fragment being edited. */
    fun addOrSave(at: At) = edit(at) { it.settled() }

    fun editFragment(at: At, fragmentId: String) = edit(at) { w ->
        if (w.step.kind != LISTING || w.session.fragmentsOn(w.step).none { it.id == fragmentId }) return@edit null
        val settled = w.settled()
        settled.session.fragment(fragmentId)?.let { settled.copy(listing = ListingField(it.text, fragmentId)) }
            ?: settled
    }

    fun cancelEdit(at: At) = edit(at) { w -> if (w.listing.editing == null) null else w.copy(listing = ListingField()) }

    /** Removes the fragment being edited, after asking if it has writing. */
    fun removeEdited(at: At) {
        update { c ->
            val w = current(c, at) ?: return@update null
            val fragment = w.listing.editing?.let { w.session.fragment(it) } ?: return@update null
            if (fragment.hasWriting()) {
                c.with { copy(ask = Ask.RemoveFragment(at, fragment.id)) }
            } else {
                c.with { copy(writing = w.withoutFragment(fragment.id)) }
            }
        }
    }

    /** The user's reply to the open question. A reply to any other is ignored. */
    fun reply(ask: Ask, yes: Boolean) {
        update { c ->
            if (c.state.ask != ask) return@update null
            val closed = c.with { copy(ask = null) }
            when {
                !yes -> closed

                ask is Ask.RemoveFragment -> current(closed, ask.at)?.let { w ->
                    closed.with { copy(writing = w.withoutFragment(ask.fragmentId)) }
                } ?: closed

                else -> closed
            }
        }
    }

    // The unpacking step

    /** Chooses a fragment, or puts it back. */
    fun toggleChosen(at: At, fragmentId: String) = edit(at) { w ->
        val fragment = w.session.fragmentsOn(w.step).firstOrNull { it.id == fragmentId }
        if (w.step.kind != UNPACKING || fragment == null) return@edit null
        val next = if (fragment.chosen) w.session.unchoose(fragmentId) else w.session.choose(fragmentId)
        if (next == w.session) null else w.withSession(next)
    }

    /** Kept as typed, though the session drops a blank answer. A prompt that has an answer keeps its stored text. */
    fun answer(at: At, fragmentId: String, prompt: Prompt, text: String) = edit(at) { w ->
        val fragment = w.session.fragmentsOn(w.step).firstOrNull { it.id == fragmentId } ?: return@edit null
        val fits = fragment.chosen && w.step.kind == UNPACKING &&
            w.session.notesOf(fragmentId)?.question == prompt.question &&
            (w.session.mode == Mode.FULL || prompt.inShortMode)
        if (!fits) return@edit null
        val shown = fragment.answers.firstOrNull { it.promptId == prompt.id }?.promptText
            ?: texts.prompts.getValue(prompt)
        w.copy(typed = w.typed.with(FieldKey(fragmentId, prompt), text))
            .withSession(w.session.answer(fragmentId, ShownPrompt(prompt, shown), text))
    }

    /** Kept as typed. */
    fun comesTo(at: At, fragmentId: String, text: String) = edit(at) { w ->
        val chosen = w.step.kind == UNPACKING && w.session.fragmentsOn(w.step).any { it.id == fragmentId && it.chosen }
        if (chosen) {
            w.copy(typed = w.typed.with(FieldKey(fragmentId, null), text))
                .withSession(w.session.setComesTo(fragmentId, text))
        } else {
            null
        }
    }
}

private fun Session.canAddTo(step: Step) = step.question?.let { canAddFragment(it, "x") } == true
