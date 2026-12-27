package io.github.thyselfapp.flow

import io.github.thyselfapp.backup.BackupCipher
import io.github.thyselfapp.backup.BackupFile
import io.github.thyselfapp.backup.OpenedBackup
import io.github.thyselfapp.backup.PassphraseCheck
import io.github.thyselfapp.backup.readBackup
import io.github.thyselfapp.backup.writeBackup
import io.github.thyselfapp.flow.BackupPage.BACKUP
import io.github.thyselfapp.flow.BackupPage.OPENING
import io.github.thyselfapp.flow.BackupPage.RESTORING
import io.github.thyselfapp.flow.BackupPage.SAVING
import io.github.thyselfapp.flow.BackupUnderway.ADDING
import io.github.thyselfapp.flow.BackupUnderway.CHOOSING_EXISTING
import io.github.thyselfapp.flow.BackupUnderway.CHOOSING_NEW
import io.github.thyselfapp.flow.BackupUnderway.COMPARING
import io.github.thyselfapp.flow.BackupUnderway.DECRYPTING
import io.github.thyselfapp.flow.BackupUnderway.ENCRYPTING
import io.github.thyselfapp.flow.BackupUnderway.READING
import io.github.thyselfapp.flow.BackupUnderway.WRITING
import io.github.thyselfapp.session.isEmpty
import io.github.thyselfapp.storage.SessionStore
import io.github.thyselfapp.storage.StorageException
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** What came of reading and encrypting. */
private sealed interface Made {
    class Whole(val file: Holding.Encrypted) : Made

    class SomeUnreadable(val count: Int) : Made

    /** Encrypting, or not enough memory for it. */
    data object Failed : Made

    /** Nothing to save, for the reason to be told, if there's one. */
    class Not(val message: BackupMessage?, val kind: Kind? = null) : Made
}

/**
 * The state of the backup pages, and what the user can do on them. No Compose and no Android. Make one for the
 * process, with a [scope] that outlives every screen and isn't the main thread. [today] is the phone's date now.
 *
 * Every change is a pure step from one [BackupState] to the next, applied with compare-and-set. A tap carries the
 * [BackupAt] it was drawn for, and does nothing on another page or if something is under way.
 *
 * A passphrase is only ever in a call that uses it. It's never in the state, and nothing thrown is passed on, because
 * what it says could quote it.
 */
@Suppress("TooManyFunctions") // One function for each thing a user can do, and for each thing it waits for.
class BackupFlow internal constructor(
    private val storage: BackupStorage,
    private val session: SessionFlow,
    private val cipher: BackupCipher,
    private val check: PassphraseCheck,
    private val today: () -> LocalDate,
    private val scope: CoroutineScope,
) {
    constructor(
        store: SessionStore,
        session: SessionFlow,
        cipher: BackupCipher,
        check: PassphraseCheck,
        today: () -> LocalDate,
        scope: CoroutineScope,
    ) : this(store.forBackup(), session, cipher, check, today, scope)

    private val core = MutableStateFlow(BackupState(file = session.state.value.file))

    val state: StateFlow<BackupState> = core

    // What Back cancels.
    @Volatile private var working: Job? = null

    @Volatile private var checking: Job? = null

    // A check can't be stopped half-way, so that quick typing would otherwise have many going at once.
    private val oneCheck = Mutex()

    init {
        scope.launch {
            session.state.map { it.file }.distinctUntilChanged().collect { file -> update { it.copy(file = file) } }
        }
    }

    private fun update(change: (BackupState) -> BackupState?): BackupState? {
        while (true) {
            val old = core.value
            val new = change(old)
            if (new == null || new == old || core.compareAndSet(old, new)) return new
        }
    }

    // A tap for another page does nothing. One that does something ends the passing messages.
    private fun tap(at: BackupAt, change: (BackupState) -> BackupState?) = update { s ->
        if (s.at ==
            at
        ) {
            change(s)
        } else {
            null
        }
    }

    // What [from] began has come to something. Back, or something begun since, has made it late.
    private fun ends(from: BackupState, change: (BackupState) -> BackupState) =
        update { s -> if (s.turn == from.turn && s.underway == from.underway) change(s) else null }

    private suspend fun <T> attempt(work: suspend () -> T) =
        runCatching { work() }.onFailure { if (it is CancellationException) throw it }

    private fun Result<*>.kind() = exceptionOrNull()?.let { (it as? StorageException)?.kind ?: Kind.OTHER }

    // Pages

    /** The start screen's Backup. */
    fun show() {
        val s = session.state.value
        if (!s.canBackUp || !s.idle) return
        update { if (it.page == null) it.on(BACKUP) else null }
    }

    /** The first page's way to save one. */
    fun showSaving(at: BackupAt) {
        tap(at) { s -> if (s.page == BACKUP && s.usable) s.on(SAVING) else null }
    }

    /** Closes a question, or goes back a page, which cancels what's under way but writing and adding. */
    fun back(at: BackupAt) {
        val left = tap(at) { s ->
            when {
                s.leaveOut != null -> s.copy(leaveOut = null)
                s.underway == WRITING || s.underway == ADDING -> null
                s.page == BACKUP -> s.on(null)
                else -> s.on(BACKUP)
            }
        }
        if (left != null && left.at != at) {
            working?.cancel()
            checking?.cancel()
        }
    }

    // The passphrase for a new backup

    /** The first field changed. Both are as they are now. */
    fun passphraseTyped(at: BackupAt, first: String, second: String) = look(at, first, second, PAUSE)

    /** Try again, when the passphrase couldn't be checked. */
    fun checkAgain(at: BackupAt, first: String, second: String) {
        if (core.value.strength == Strength.UNCHECKED) look(at, first, second, Duration.ZERO)
    }

    /** Only the second field changed, so that the first needs no other check. */
    fun repeatTyped(at: BackupAt, first: String, second: String) {
        tap(at) { s -> if (s.page == SAVING && s.idle) s.copy(differs = differ(first, second)) else null }
    }

    /**
     * The fields are new, as after the phone was turned, and have nothing in them. A question about them closes, and
     * so does a message whose Try again would need what was in them.
     */
    fun fieldsGone(at: BackupAt) {
        tap(at) { it.withoutTryAgain().copy(strength = null, differs = false, leaveOut = null, typed = it.typed + 1) }
            ?: return
        checking?.cancel()
    }

    private fun differ(first: String, second: String) = cipher.normalise(first) != cipher.normalise(second)

    private fun look(at: BackupAt, first: String, second: String, pause: Duration) {
        val asked = tap(at) { s ->
            if (s.page != SAVING || !s.idle) return@tap null
            val strength = if (first.isEmpty()) null else Strength.CHECKING
            (if (first.isEmpty()) s.withoutTryAgain() else s).copy(
                strength = strength,
                differs = differ(first, second),
                typed =
                s.typed + 1,
            )
        } ?: return
        checking?.cancel()
        if (asked.strength == null) return
        checking = scope.launch {
            delay(pause)
            val strength = strengthOf(first)
            update { s -> if (s.typed == asked.typed) s.copy(strength = strength) else null }
        }
    }

    private suspend fun strengthOf(passphrase: String): Strength? = oneCheck.withLock {
        if (passphrase.isEmpty()) return null
        val hard = attempt { check.hardToGuess(cipher.normalise(passphrase)) }.getOrNull()
        when (hard) {
            null -> Strength.UNCHECKED
            true -> Strength.HARD
            false -> Strength.EASY
        }
    }

    // Saving

    /** Encrypts everything and then opens the picker. Also what Try again does when the sessions couldn't be read. */
    fun save(at: BackupAt, first: String, second: String, files: BackupFiles) {
        val began = tap(at) { s ->
            when {
                s.page != SAVING || !s.usable -> null
                differ(first, second) -> s.copy(differs = true)
                else -> s.begun(ENCRYPTING).copy(differs = false)
            }
        }
        if (began?.underway == ENCRYPTING) encrypt(began, first, leftOut = 0, files)
    }

    /** Yes to the question about [count] sessions, with what's in the fields. No is [back]. */
    fun leaveOut(at: BackupAt, count: Int, first: String, second: String, files: BackupFiles) {
        val began = tap(at) { s ->
            when {
                s.leaveOut != count -> null
                s.file != null -> s.copy(leaveOut = null)
                differ(first, second) -> s.copy(leaveOut = null, differs = true)
                else -> s.begun(ENCRYPTING).copy(differs = false)
            }
        }
        if (began?.underway == ENCRYPTING) encrypt(began, first, count, files)
    }

    private fun encrypt(from: BackupState, passphrase: String, leftOut: Int, files: BackupFiles) {
        checking?.cancel()
        working = scope.launch {
            // Whatever the button did, and about this very text.
            val strength = strengthOf(passphrase)
            if (strength != Strength.HARD) {
                ends(from) { it.ended().copy(strength = strength.takeUnless { _ -> it.turned(from) }) }
                return@launch
            }
            // The check that was still to come was cancelled, so this is its answer.
            ends(from) { if (it.turned(from)) it else it.copy(strength = strength) }
            val made = attempt { made(passphrase, leftOut) }.getOrElse { Made.Failed }
            val next = ends(from) { s ->
                when (made) {
                    is Made.Whole -> s.withoutTyped().copy(underway = CHOOSING_NEW, holding = made.file)
                    is Made.SomeUnreadable -> s.ended().copy(leaveOut = made.count.takeUnless { s.turned(from) })
                    is Made.Not -> s.ended(made.message).let { if (s.turned(from)) it.withoutTryAgain() else it }
                    Made.Failed -> s.withoutTyped().ended(BackupMessage.FAILED)
                }
            } ?: return@launch
            (made as? Made.Not)?.kind?.let(session::fileFailed)
            if (next.underway == CHOOSING_NEW) {
                val opened = attempt { files.chooseNew(backupFileName(today())) }.getOrDefault(false)
                if (!opened) ends(next) { it.ended(BackupMessage.FAILED).copy(holding = null) }
            }
        }
    }

    // The fields have been emptied since, so there's nothing left to say yes with, or to call too easy.
    private fun BackupState.turned(from: BackupState) = typed != from.typed

    // Without knowing whether there's an unfinished session, a backup could leave it out and say nothing. Trying again
    // reads it again too.
    private suspend fun sessionsState(): FlowState {
        session.load()
        return session.state.first { it.screen != Screen.LOADING && it.underway != Underway.OPENING }
    }

    private suspend fun made(passphrase: String, leftOut: Int): Made {
        // Before the finished ones, so that one finished in between is in both and not in neither.
        val now = sessionsState()
        val read = attempt { storage.allFinished() }
        val export = read.getOrNull()
        if (now.readFailed || export == null) return Made.Not(BackupMessage.CANNOT_OPEN, read.kind())
        val held = now.writing?.session?.takeUnless { h -> h.isEmpty() || export.sessions.any { it.id == h.id } }
        val sessions = export.sessions + listOfNotNull(held)
        val unreadable = export.unreadable.size + if (now.unreadableDraft != null) 1 else 0
        return when {
            sessions.isEmpty() -> Made.Not(BackupMessage.NONE_READABLE.takeIf { unreadable > 0 })

            unreadable != 0 && unreadable != leftOut -> Made.SomeUnreadable(unreadable)

            else -> writeBackup(sessions, passphrase, cipher)?.let { Made.Whole(Holding.Encrypted(it)) }
                ?: Made.Not(BackupMessage.TOO_BIG)
        }
    }

    /** What the picker for a new file answered: null if it was left. */
    fun newPicked(file: PickedFile?) {
        val next = update { s ->
            when {
                s.underway == CHOOSING_NEW ->
                    if (file == null) s.ended().copy(holding = null) else s.begun(WRITING)

                // A picker left after Back was tapped.
                (file == null && s.page != null) || !canCome(s) -> null

                // The app was closed behind the picker, or Back was tapped before it answered.
                else -> s.copy(page = s.page ?: BACKUP, notice = BackupMessage.FAILED)
            }
        }
        val bytes = (next?.holding as? Holding.Encrypted)?.bytes
        if (next?.underway != WRITING || file == null || bytes == null) return
        scope.launch {
            val saved = attempt { file.save(bytes) }.getOrDefault(FileSaved.FAILED)
            ends(next) { s ->
                when (saved) {
                    FileSaved.SAVED -> s.on(BACKUP, BackupMessage.SAVED)
                    FileSaved.NOT_EMPTY -> s.ended(BackupMessage.NOT_EMPTY).copy(holding = null)
                    FileSaved.FAILED -> s.ended(BackupMessage.FAILED).copy(holding = null)
                }
            }
        }
    }

    // An answer nothing waits for is taken, unless the user has gone on to something else.
    private fun canCome(s: BackupState) = s.idle && session.state.value.screen != Screen.WRITING

    // Restoring

    /** The first page's way to restore: Android's picker comes first. */
    fun restore(at: BackupAt, files: BackupFiles) {
        val began = tap(at) { s -> if (s.page == BACKUP && s.usable) s.begun(CHOOSING_EXISTING) else null } ?: return
        scope.launch {
            val opened = attempt { files.chooseExisting() }.getOrDefault(false)
            if (!opened) ends(began) { it.ended(BackupMessage.NO_PICKER) }
        }
    }

    /** What the picker for restoring answered: null if it was left. */
    fun existingPicked(file: PickedFile?) {
        val next = update { s ->
            when {
                file == null -> s.takeIf { it.underway == CHOOSING_EXISTING }?.ended()
                s.underway != CHOOSING_EXISTING && !canCome(s) -> null
                else -> s.on(BACKUP).begun(READING)
            }
        }
        if (next?.underway != READING || file == null) return
        working = scope.launch {
            // Running out of memory is an Error, and counts as a file that can't be read.
            val read = attempt { read(file) }.getOrDefault(BackupMessage.FILE_UNREADABLE to null)
            ends(next) { s ->
                val (message, locked) = read
                if (locked == null) s.ended(message) else s.on(OPENING).copy(holding = Holding.Picked(locked))
            }
        }
    }

    private suspend fun read(file: PickedFile): Pair<BackupMessage?, BackupFile.Locked?> =
        when (val whole = file.read()) {
            FileRead.TooBig -> BackupMessage.FILE_TOO_BIG to null

            is FileRead.Whole -> when (val backup = readBackup(whole.bytes)) {
                BackupFile.NotABackup -> BackupMessage.NOT_BACKUP to null
                BackupFile.Newer -> BackupMessage.FILE_NEWER to null
                is BackupFile.Locked -> null to backup
            }
        }

    /** Open it. Any passphrase is tried. */
    fun open(at: BackupAt, passphrase: String) {
        val began = tap(at) { s -> if (s.page == OPENING && s.usable) s.begun(DECRYPTING) else null } ?: return
        val locked = (began.holding as? Holding.Picked)?.file ?: return
        working = scope.launch {
            val result = attempt { locked.open(passphrase, cipher) }
            val opened = result.getOrNull()
            val next = ends(began) { s ->
                when {
                    result.isFailure -> s.withoutTyped().ended(BackupMessage.FILE_UNREADABLE)
                    opened == null -> s.ended(BackupMessage.WRONG)
                    else -> s.on(RESTORING).copy(holding = Holding.Opened(opened)).begun(COMPARING)
                }
            }
            if (next?.underway == COMPARING && opened != null) compare(next, opened)
        }
    }

    // SessionFlow can hold one that isn't in the database, or know of one that can't be read.
    private fun holdsUnfinished() = session.state.value.let { it.writing != null || it.unreadableDraft != null }

    private suspend fun compare(from: BackupState, opened: OpenedBackup) {
        val result = attempt { opened.numbers(storage.compare(opened.sessions), holdsUnfinished()) }
        ends(from) { s ->
            s.ended(BackupMessage.CANNOT_OPEN.takeIf { result.isFailure }).copy(numbers = result.getOrNull())
        }
        result.kind()?.let(session::fileFailed)
    }

    /** Add them. */
    fun add(at: BackupAt) {
        val began = tap(at) { s -> if (s.canAdd) s.begun(ADDING) else null } ?: return
        val opened = (began.holding as? Holding.Opened)?.backup ?: return
        scope.launch {
            val holds = holdsUnfinished()
            val result = attempt { storage.add(opened.sessions.filterNot { holds && it.finishedAt == null }) }
            val ids = result.getOrDefault(emptyList()).toSet()
            // Before anything else can be tapped, so that no session is started next to the one added.
            if (opened.sessions.any { it.finishedAt == null && it.id in ids }) session.draftAdded()
            val next = ends(began) { s ->
                when {
                    result.kind() == Kind.FULL -> s.ended(BackupMessage.CANNOT_ADD_FULL)
                    result.isFailure -> s.ended(BackupMessage.CANNOT_ADD)
                    ids.isEmpty() -> s.begun(COMPARING)
                    else -> s.on(BACKUP, BackupMessage.ADDED).copy(added = s.numbers?.added(opened, ids))
                }
            }
            result.kind()?.let(session::fileFailed)
            // They were added meanwhile, from another window.
            if (next?.underway == COMPARING) compare(next, opened)
        }
    }

    /** What Try again does on the page for restoring. */
    fun tryAgain(at: BackupAt, message: BackupMessage) {
        val s = core.value
        if (s.page != RESTORING || s.message != message) return
        when (message) {
            BackupMessage.CANNOT_ADD, BackupMessage.CANNOT_ADD_FULL -> add(at)
            BackupMessage.CANNOT_OPEN -> compareAgain(at)
            else -> Unit
        }
    }

    private fun compareAgain(at: BackupAt) {
        val began = tap(at) { s -> if (s.usable) s.begun(COMPARING) else null } ?: return
        val opened = (began.holding as? Holding.Opened)?.backup ?: return
        working = scope.launch { compare(began, opened) }
    }

    private companion object {
        /** How long typing has to have stopped before the passphrase is checked. */
        val PAUSE = 400.milliseconds
    }
}
