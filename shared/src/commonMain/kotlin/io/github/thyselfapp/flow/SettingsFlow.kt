package io.github.thyselfapp.flow

import io.github.thyselfapp.lock.Answer
import io.github.thyselfapp.settings.Settings
import io.github.thyselfapp.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The settings and their pages. It reads [store] once, as it's made. A change counts once it's written, and until then
 * the switch stays as it was.
 */
@Suppress("TooManyFunctions") // One for each thing a page or the lock can ask for, and each is short.
class SettingsFlow(
    private val store: SettingsStore,
    private val session: SessionFlow,
    private val scope: CoroutineScope,
) {
    private val core = MutableStateFlow(SettingsState(store.read()))

    private val writes = Mutex()

    val state: StateFlow<SettingsState> = core

    // Null if [change] says that nothing is to happen.
    private fun update(change: (SettingsState) -> SettingsState?): SettingsState? {
        while (true) {
            val old = core.value
            val new = change(old) ?: return null
            if (core.compareAndSet(old, new)) return new
        }
    }

    // A tap for another page does nothing.
    private fun tap(at: SettingsAt, change: (SettingsState) -> SettingsState?) =
        update { s -> if (s.at == at) change(s) else null }

    private fun SettingsState.on(page: SettingsPage?) = copy(page = page, visit = visit + 1, link = null)

    // The settings' message has been seen once their page is left. One that came while on another page hasn't.
    private fun SettingsState.leaving(page: SettingsPage) = if (page == SettingsPage.SETTINGS) failing(null) else this

    /** The start screen's Settings. */
    fun show() {
        val s = session.state.value
        if (!s.canSet || !s.idle) return
        update { if (it.page == null) it.on(SettingsPage.SETTINGS) else null }
    }

    /** Goes back a page. A change that's being written still counts. */
    fun back(at: SettingsAt) {
        tap(at) { it.leaving(at.page).on(at.page.above) }
    }

    /** Goes on to [page], from the page above it. */
    fun open(at: SettingsAt, page: SettingsPage) {
        tap(at) { if (page.above == at.page) it.leaving(at.page).on(page) else null }
    }

    /** A link on the page about the app was tapped. [failed] is its address if no app opened it. */
    fun linkTapped(at: SettingsAt, failed: String?) {
        tap(at) { it.copy(link = failed, linksFailed = it.linksFailed + if (failed == null) 0 else 1) }
    }

    /** Hide from screenshots, turned [on] or off. */
    fun hide(at: SettingsAt, on: Boolean) {
        // [on] is what the switch asks for, so that a second tap before it's drawn again asks for the same.
        tap(at) { s ->
            if (s.writing || !s.canHide || s.settings.hide == on) null else s.failing(null).copy(writes = 1)
        } ?: return
        write { it.copy(hide = on) }
    }

    /** Whether the phone has something to ask for, which can change while the app is away. */
    internal fun phoneCanAsk(can: Boolean) {
        update { it.copy(canAsk = can) }
    }

    /**
     * The lock's switch, turned [on] or off. True if Android is to be asked first, and then the change waits for
     * [lockAnswered]. A new tap replaces one that waits.
     */
    internal fun wantLock(at: SettingsAt, on: Boolean, canAsk: Boolean): Boolean {
        val s = tap(at) { s ->
            when {
                s.writing || s.settings.lock == on -> null
                canAsk -> s.failing(null).copy(canAsk = true, wantedLock = on)
                else -> s.failing(null).copy(canAsk = false, wantedLock = null, writes = if (on) 0 else 1)
            }
        } ?: return false
        // With nothing to ask with it can be turned off, but not on.
        if (s.writing) write { it.copy(lock = false) }
        return s.wantedLock != null
    }

    /** Makes the change that waits, or drops it. With nothing to ask with, it can only be turned off. */
    internal fun lockAnswered(answer: Answer) {
        var wanted: Boolean? = null
        update { s ->
            wanted = s.wantedLock
            val on = s.wantedLock ?: return@update null
            val waited = s.copy(wantedLock = null)
            when (answer) {
                Answer.YES -> waited.copy(writes = s.writes + 1)

                Answer.NO -> waited

                Answer.CANNOT -> if (on) {
                    waited.failing(SettingsMessage.LOCK_FAILED)
                } else {
                    waited.copy(
                        writes =
                        s.writes + 1,
                    )
                }
            }
        } ?: return
        val on = wanted ?: return
        if (answer == Answer.YES || (answer == Answer.CANNOT && !on)) write { it.copy(lock = on) }
    }

    /** Whatever Android says after this isn't about the switch. */
    internal fun dropLockChange() {
        update { it.copy(wantedLock = null) }
    }

    // One at a time, each from what the one before left: an answer for the lock can come while the other is written.
    private fun write(change: (Settings) -> Settings) {
        scope.launch {
            writes.withLock {
                val new = change(core.value.settings)
                val written = store.write(new)
                update { s ->
                    if (written) {
                        s.copy(settings = new, writes = s.writes - 1)
                    } else {
                        // If the page has been left, it's there on the next visit: the user may count on the change.
                        s.failing(SettingsMessage.FAILED).copy(writes = s.writes - 1)
                    }
                }
            }
        }
    }
}
