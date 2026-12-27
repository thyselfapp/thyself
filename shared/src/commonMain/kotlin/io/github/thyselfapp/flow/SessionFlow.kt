package io.github.thyselfapp.flow

import io.github.thyselfapp.flow.Step.Kind.LISTING
import io.github.thyselfapp.flow.Step.Kind.UNPACKING
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.ShownPrompt
import io.github.thyselfapp.session.answer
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
import io.github.thyselfapp.storage.DraftStorage
import io.github.thyselfapp.storage.SaveStatus
import io.github.thyselfapp.storage.SessionStore
import io.github.thyselfapp.storage.StorageException
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.UtcOffset
import kotlin.concurrent.Volatile
import kotlin.time.Instant

/** The state and the session's saver change together, in one step. */
private data class Core(val state: FlowState = FlowState(), val held: Held? = null)

/** A saver that can be shut off for good, so that after a new file it can't write an older version. */
private class Held(storage: DraftStorage, session: Session, scope: CoroutineScope) {
    private class Gate(private val inner: DraftStorage) : DraftStorage {
        @Volatile var retired = false

        override suspend fun save(session: Session) {
            if (retired) throw StorageException(Kind.OTHER)
            inner.save(session)
        }

        override suspend fun delete(id: String) = inner.delete(id)
    }

    private val gate = Gate(storage)
    val saver = DraftSaver(gate, session, scope)

    @Volatile private var watching: Job? = null

    val retired get() = gate.retired

    fun retire(on: Boolean) {
        gate.retired = on
    }

    fun watch(scope: CoroutineScope, onStatus: (SaveStatus) -> Unit) {
        watching = scope.launch { saver.status.collect(onStatus) }
    }

    fun stop() = watching?.cancel()

    suspend fun untilIdle() = saver.status.first { it !is SaveStatus.Saving }
}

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
 * with a [scope] that outlives every screen. [now] and [offsetAt] are called when a session starts. [onDeleted] is
 * called after each delete of the unfinished session that worked, the silent one of an empty session included.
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
    private val onDeleted: () -> Unit = {},
) {
    constructor(
        store: SessionStore,
        now: () -> Instant,
        offsetAt: (Instant) -> UtcOffset,
        texts: PracticeTexts,
        scope: CoroutineScope,
        onDeleted: () -> Unit = {},
    ) : this(store.forFlow(), now, offsetAt, texts, scope, onDeleted)

    private val core = MutableStateFlow(Core())

    val state: StateFlow<FlowState> = StateView(core)

    private fun update(change: (Core) -> Core?): Core? {
        while (true) {
            val old = core.value
            val new = change(old)
            if (new != null && new != old) {
                if (!core.compareAndSet(old, new)) continue
                afterChange(old, new)
            }
            return new
        }
    }

    private fun afterChange(old: Core, new: Core) {
        // A new saver starts with what it was made from.
        val changed = old.state.writing?.session != new.state.writing?.session
        if (changed && old.held === new.held) pushToSaver()
        if (old.held !== new.held) {
            old.held?.stop()
            new.held?.let { h -> h.watch(scope) { saved(h, it) } }
        }
    }

    // Reads the newest each time and looks again afterwards, so that an older version can't be the last one given.
    private fun pushToSaver() {
        do {
            val c = core.value
            val session = c.state.writing?.session ?: return
            c.held?.saver?.change(session)
        } while (core.value.state.writing?.session != session)
    }

    private fun Core.with(change: FlowState.() -> FlowState) = copy(state = state.change())

    private fun current(c: Core, at: At): Writing? = c.state.writing?.takeIf {
        c.state.screen == Screen.WRITING && c.state.idle && it.at == at
    }

    // Anything that changes the session or leaves the step ends "nothing else was done since".
    private fun edit(at: At, change: (Writing) -> Writing?) {
        update { c ->
            current(c, at)?.let(change)?.let { w -> c.with { copy(writing = w, failed = null, finished = false) } }
        }
    }

    private fun Throwable?.kind() = (this as? StorageException)?.kind ?: Kind.OTHER

    private fun Result<*>.kind() = exceptionOrNull().kind()

    // DraftSaver says Failed after a finish or a delete that failed too. Trying the save again at once, before anyone
    // is told, leaves its status to be about saving only.
    private fun <T> Result<T>.orSaveAgain(held: Held?) = onFailure { held?.saver?.retry() }

    private suspend fun <T> attempt(work: suspend () -> T) =
        runCatching { work() }.onFailure { if (it is CancellationException) throw it }

    private fun saved(held: Held, status: SaveStatus) {
        update { c ->
            when {
                // One that was shut off speaks of the old file, and could call a new one damaged.
                c.held !== held || held.retired -> null

                status is SaveStatus.Failed -> c.with {
                    copy(saveFailed = status.kind, missing = missing ?: status.kind.takeIf { it == Kind.GONE })
                        .noted(status.kind)
                }

                status == SaveStatus.Saved -> c.with { copy(saveFailed = null) }

                else -> null
            }
        }
    }

    // Starting and opening

    /** Reads the unfinished session, if it isn't known yet. Turning the phone calls this again. */
    fun load() {
        val began = update { c ->
            val s = c.state
            val known = s.screen != Screen.LOADING && !s.readFailed
            if (!s.idle || known) return@update null
            c.with { copy(underway = Underway.OPENING, readFailed = false) }
        }
        if (began != null) scope.launch { open() }
    }

    /**
     * An unfinished session was added to the database from a backup. With none held, it's read as at the start, and
     * until it has been nothing can be started.
     */
    fun draftAdded() {
        if (readAdded()) return
        // Something is under way, which can only be a start that will find the session there and fail.
        scope.launch {
            state.first { it.idle }
            readAdded()
        }
    }

    private fun readAdded(): Boolean {
        val began = update { c ->
            val s = c.state
            if (s.screen != Screen.START || !s.idle || s.writing != null) return@update null
            c.with { copy(underway = Underway.OPENING, readFailed = false, failed = null, finished = false) }
        }
        if (began != null) scope.launch { open() }
        return began != null
    }

    private suspend fun open() {
        val read = attempt { storage.draft() }
        val draft = read.getOrNull()
        val file = read.exceptionOrNull()?.kind()?.takeIf { it == Kind.DAMAGED || it == Kind.NEWER }
        val held = (draft as? Draft.Open)?.let { Held(storage, it.session, scope) }
        // An empty session is let go of only once it's deleted.
        val empty = held != null && (draft as Draft.Open).session.isEmpty()
        val deleted = if (empty) attempt { held.saver.discard() }.orSaveAgain(held) else null
        val emptied = deleted?.isSuccess == true
        if (emptied) tellDeleted()
        update { c ->
            val open = (draft as? Draft.Open)?.takeUnless { emptied }
            c.copy(held = held.takeUnless { emptied }).with {
                copy(
                    screen = Screen.START,
                    underway = null,
                    writing = open?.let { writingOf(it.session) },
                    unreadableDraft = (draft as? Draft.Unreadable)?.id,
                    readFailed = read.isFailure,
                    // One found since the read began, by the history, is kept.
                    file = file ?: this.file,
                ).let { if (deleted?.isFailure == true) it.noted(deleted.kind()) else it }
            }
        }
    }

    /** The file is damaged or newer, as the history found it. Whatever is held is left as it is. */
    fun fileFailed(kind: Kind) {
        update { c -> c.with { noted(kind) } }
    }

    // A callback that throws mustn't leave the flow stuck on "deleting".
    private fun tellDeleted() {
        runCatching(onDeleted)
    }

    /** Starts a session in [mode], if the start screen offers one. */
    fun start(mode: Mode) {
        val at = now()
        val session = startSession(texts.questions, mode, at, offsetAt(at))
        val began = update { c ->
            if (c.state.canStart) {
                c.with {
                    copy(underway = Underway.STARTING, failed = null, finished = false)
                }
            } else {
                null
            }
        }
        if (began != null) scope.launch { begin(session) }
    }

    private suspend fun begin(session: Session) {
        val result = attempt { storage.start(session) }
        update { c ->
            when {
                c.state.underway != Underway.STARTING -> null

                result.isFailure -> c.with {
                    copy(underway = null, failed = Failure.Start(session.mode)).noted(result.kind())
                }

                else -> c.copy(held = Held(storage, session, scope)).with {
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
                c.with { copy(screen = Screen.WRITING, failed = null, finished = false) }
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
            val cleared = c.with { copy(failed = null, finished = false) }
            when {
                previous != null -> cleared.with { copy(writing = w.movedTo(previous)) }
                w.session.isEmpty() -> cleared.with { copy(writing = w, underway = Underway.DELETING) }
                else -> cleared.with { copy(writing = w, screen = Screen.START) }
            }
        }
        left?.takeIf { it.state.underway == Underway.DELETING }?.let { scope.launch { discard(it, silent = true) } }
    }

    // A silent delete says nothing if it fails: the session stays held, empty, and is tried again when the app starts.
    private suspend fun discard(from: Core, silent: Boolean) {
        val id = checkNotNull(from.state.writing?.session?.id ?: from.state.unreadableDraft)
        val result = attempt { from.held?.saver?.discard() ?: storage.delete(id) }.orSaveAgain(from.held)
        if (result.isSuccess) tellDeleted()
        update { c ->
            if (c.state.underway != Underway.DELETING) return@update null
            val gone = result.isSuccess
            c.copy(held = c.held.takeUnless { gone }).with {
                val next = copy(
                    screen = Screen.START,
                    underway = null,
                    writing = writing.takeUnless { gone },
                    unreadableDraft = unreadableDraft.takeUnless { gone },
                    failed = if (gone || silent) null else Failure.Delete(id),
                    saveFailed = saveFailed.takeUnless { gone },
                    missing = missing.takeUnless { gone },
                )
                if (gone) next else next.noted(result.kind())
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
        if (w.listingFieldShown) w.copy(listing = w.listing.copy(text = text)) else null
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
        val done = update { c ->
            if (c.state.ask != ask) return@update null
            val closed = c.with { copy(ask = null) }
            if (yes) confirmed(closed, ask) ?: closed else closed
        }
        val job = done?.takeIf { it.state.underway != null }
        when {
            job == null -> Unit
            ask is Ask.FinishSession -> finishNow(job)
            ask is Ask.DeleteDraft -> deleteNow(job)
            ask is Ask.NewFile -> newFile(job)
        }
    }

    private fun confirmed(c: Core, ask: Ask): Core? {
        val started = c.with { copy(failed = null, finished = false) }
        return when (ask) {
            is Ask.RemoveFragment -> current(c, ask.at)?.let { w ->
                started.with { copy(writing = w.withoutFragment(ask.fragmentId)) }
            }

            is Ask.FinishSession -> current(c, ask.at)?.let { started.with { copy(underway = Underway.FINISHING) } }

            is Ask.DeleteDraft -> started.with { copy(underway = Underway.DELETING) }

            is Ask.NewFile -> started.takeIf { c.state.writing?.session?.id == ask.sessionId }
                ?.with { copy(underway = Underway.NEW_FILE) }
        }
    }

    private fun finishNow(from: Core) {
        scope.launch {
            val result = attempt { checkNotNull(from.held).saver.finish(now()) }.orSaveAgain(from.held)
            update { c ->
                if (c.state.underway != Underway.FINISHING) return@update null
                val kind = result.kind()
                if (result.isSuccess) {
                    c.copy(held = null).with {
                        copy(
                            screen = Screen.START,
                            writing = null,
                            underway = null,
                            failed = null,
                            saveFailed = null,
                            missing = null,
                            finished = true,
                        )
                    }
                } else {
                    // A finish that found the session gone is put back, not tried again.
                    c.with {
                        copy(
                            underway = null,
                            failed = Failure.Finish.takeUnless { kind == Kind.GONE },
                            missing = kind.takeIf { it == Kind.GONE } ?: missing,
                        ).noted(kind)
                    }
                }
            }
        }
    }

    private fun deleteNow(from: Core) {
        scope.launch { discard(from, silent = false) }
    }

    /** Finishes the held session, after asking. An empty one is deleted instead, without asking. */
    fun finish(at: At) {
        val done = update { c ->
            // A Finish drawn before something to unpack turned it into Next is too late.
            val w = current(c, at)?.takeIf { it.isLast }?.settled() ?: return@update null
            val next = c.with { copy(writing = w, failed = null, finished = false) }
            if (w.session.isEmpty()) {
                next.with {
                    copy(underway = Underway.DELETING)
                }
            } else {
                next.with { copy(ask = Ask.FinishSession(w.at)) }
            }
        }
        done?.takeIf { it.state.underway == Underway.DELETING }?.let { scope.launch { discard(it, silent = true) } }
    }

    /** Deletes the held session, or the one that can't be read. An empty held one needs no question. */
    fun deleteDraft(id: String) {
        val done = update { c ->
            val s = c.state
            val held = s.writing?.takeIf { it.session.id == id }
            when {
                s.screen != Screen.START || !s.idle || (held == null && s.unreadableDraft != id) -> null

                held?.session?.isEmpty() == true ->
                    c.with { copy(underway = Underway.DELETING, failed = null, finished = false) }

                else -> c.with { copy(ask = Ask.DeleteDraft(id)) }
            }
        }
        done?.takeIf { it.state.underway == Underway.DELETING }?.let { deleteNow(it) }
    }

    // The damaged file

    /** Asks to start a new file, from the start screen or a step. [sessionId] is the held session, if any. */
    fun startNewFile(sessionId: String?) {
        update { c ->
            val s = c.state
            val held = s.writing?.let { if (s.screen == Screen.WRITING) it.settled() else it }
            val here = s.file == Kind.DAMAGED && s.idle && s.screen != Screen.LOADING
            if (!here || held?.session?.id != sessionId) {
                null
            } else {
                val ask = Ask.NewFile(sessionId, carries = held?.session?.isEmpty() == false)
                c.with { copy(writing = held, ask = ask) }
            }
        }
    }

    // In this order: the old saver is shut off and left to finish what it's writing, the file is set aside, and the
    // session, unless it's empty, goes into the new one.
    private fun newFile(from: Core) {
        scope.launch {
            from.held?.run {
                retire(true)
                untilIdle()
            }
            val result = attempt { storage.setAside() }
            if (result.isFailure) {
                from.held?.retire(false)
                update { c -> c.with { copy(underway = null).noted(result.kind()) } }
                from.held?.saver?.retry()
                return@launch
            }
            val kept = update { c ->
                val empty = c.state.writing?.session?.isEmpty() != false
                c.copy(held = c.held.takeUnless { empty }).with {
                    copy(
                        file = null,
                        missing = null,
                        saveFailed = null,
                        failed = null,
                        readFailed = false,
                        unreadableDraft = null,
                        screen = if (empty) Screen.START else screen,
                        writing = writing.takeUnless { empty },
                        underway = if (empty) null else underway,
                    )
                }
            }
            if (kept?.state?.writing != null) putBack(freshFile = true)
        }
    }

    // The session as it is on screen goes into the file, still unfinished, with a new saver. The old one must be done
    // writing, and is never called again.
    private suspend fun putBack(freshFile: Boolean) {
        val old = core.value.held
        old?.retire(true)
        old?.untilIdle()
        val session = core.value.state.writing?.session
        val result = attempt { storage.start(checkNotNull(session)) }
        if (result.isFailure && !freshFile) old?.retire(false)
        update { c ->
            val current = c.state.writing?.session
            if (current == null || current.id != session?.id) return@update null
            if (result.isSuccess) {
                c.copy(held = Held(storage, current, scope)).with {
                    copy(underway = null, missing = null, saveFailed = null, failed = null)
                }
            } else {
                c.with { copy(underway = null, missing = result.kind()).noted(result.kind()) }
            }
        }
        if (result.isFailure && !freshFile) old?.saver?.retry()
    }

    // What "Try again" does for each message that has it.
    fun tryAgain(message: Message) {
        val s = state.value
        if (!s.idle || s.message != message) return
        when (message) {
            Message.CANNOT_OPEN -> load()

            Message.CANNOT_START -> (s.failed as? Failure.Start)?.let { start(it.mode) }

            Message.CANNOT_DELETE -> underway(Underway.DELETING)?.let { deleteNow(it) }

            Message.CANNOT_FINISH -> underway(Underway.FINISHING)?.let { finishNow(it) }

            Message.NOT_SAVED, Message.NOT_SAVED_FULL ->
                if (s.missing != null) {
                    underway(Underway.PUTTING_BACK)?.let { scope.launch { putBack(freshFile = false) } }
                } else {
                    core.value.held?.saver?.retry()
                }

            else -> Unit
        }
    }

    private fun underway(what: Underway) = update { c ->
        if (c.state.idle) c.with { copy(underway = what, failed = null) } else null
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
