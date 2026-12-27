package io.github.thyselfapp.flow

import io.github.thyselfapp.settings.Settings

/** The pages. Closed, the start screen is showing. */
enum class SettingsPage { SETTINGS, }

/** Where a tap was drawn. [visit] is another one each time a page is gone to. */
data class SettingsAt(val page: SettingsPage, val visit: Int)

/** The one thing to tell the user on a settings page. */
enum class SettingsMessage {
    /** The setting couldn't be written. */
    FAILED,
}

/** Everything a settings page draws. [settings] are as they were last written, whatever page is open. */
data class SettingsState(
    val settings: Settings,
    val page: SettingsPage? = null,
    /** A change is being written. Until it is, no other one is begun. */
    val writing: Boolean = false,
    val message: SettingsMessage? = null,
    internal val visit: Int = 0,
) {
    val at get() = page?.let { SettingsAt(it, visit) }

    /** With the lock on it's hidden whatever that setting says, so there's nothing to change. */
    val canHide get() = !settings.lock
}

/** What there is to tap on a settings page, as far as a tap can change it. */
data class SettingsLayout(val at: SettingsAt?, val message: SettingsMessage?)

/** When this changes, something else can be under the finger, as with [FlowState.layout]. */
val SettingsState.layout get() = SettingsLayout(at, message)
