package io.github.thyselfapp.flow

import io.github.thyselfapp.settings.Settings
import io.github.thyselfapp.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The settings and their pages. It reads [store] once, as it's made. A change counts once it's written, and until then
 * the switch stays as it was.
 */
class SettingsFlow(
    private val store: SettingsStore,
    private val session: SessionFlow,
    private val scope: CoroutineScope,
) {
    private val core = MutableStateFlow(SettingsState(store.read()))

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

    private fun SettingsState.on(page: SettingsPage?) = copy(page = page, visit = visit + 1)

    /** The start screen's Settings. */
    fun show() {
        val s = session.state.value
        if (!s.canSet || !s.idle) return
        update { if (it.page == null) it.on(SettingsPage.SETTINGS) else null }
    }

    /** Goes back a page. A change that's being written still counts. */
    fun back(at: SettingsAt) {
        tap(at) { it.on(null).copy(message = null) }
    }

    /** Hide from screenshots, turned [on] or off. */
    fun hide(at: SettingsAt, on: Boolean) = change(at) { s -> if (s.canHide) s.settings.copy(hide = on) else null }

    // [wanted] is what the switch asks for, so that a second tap before it's drawn again asks for the same.
    private fun change(at: SettingsAt, wanted: (SettingsState) -> Settings?) {
        var new: Settings? = null
        tap(at) { s ->
            new = wanted(s)?.takeIf { it != s.settings && !s.writing }
            if (new == null) null else s.copy(writing = true, message = null)
        } ?: return
        val settings = new ?: return
        scope.launch {
            val written = store.write(settings)
            update { s ->
                if (written) {
                    s.copy(settings = settings, writing = false)
                } else {
                    // If the page has been left, it's there on the next visit: the user may count on the change.
                    s.copy(writing = false, message = SettingsMessage.FAILED)
                }
            }
        }
    }
}
