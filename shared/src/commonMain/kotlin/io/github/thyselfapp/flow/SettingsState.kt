package io.github.thyselfapp.flow

import io.github.thyselfapp.settings.Settings

/** The pages. Closed, the start screen is showing. */
enum class SettingsPage(internal val above: SettingsPage?) {
    SETTINGS(null),
    ABOUT(SETTINGS),
    LICENCES(ABOUT),
}

/** Where a tap was drawn. [visit] is another one each time a page is gone to. */
data class SettingsAt(val page: SettingsPage, val visit: Int)

/** The one thing to tell the user on a settings page. */
enum class SettingsMessage {
    /** The setting couldn't be written. */
    FAILED,

    /** The phone has something to ask for, but the prompt couldn't be started or gave an error. */
    LOCK_FAILED,

    /** The phone has no PIN, pattern or password. */
    NO_PIN,

    /** No app opened the link. [SettingsState.link] is its address. */
    LINK_FAILED,
}

/** Everything a settings page draws. [settings] are as they were last written, whatever page is open. */
data class SettingsState(
    val settings: Settings,
    val page: SettingsPage? = null,
    /** Changes that are being written. Until they are, no other is begun, but the lock's answer can bring a second. */
    internal val writes: Int = 0,
    private val failed: SettingsMessage? = null,
    /** The phone has a PIN, pattern or password. */
    val canAsk: Boolean = true,
    /** What the lock is to be once Android says that it's them. It isn't under way: the answer may never come. */
    internal val wantedLock: Boolean? = null,
    /** The address that no app opened. */
    val link: String? = null,
    /** Goes up with each link that no app opened, so that the page goes back up to the message each time. */
    val linksFailed: Int = 0,
    internal val visit: Int = 0,
) {
    val writing get() = writes > 0

    val at get() = page?.let { SettingsAt(it, visit) }

    /** Of what's true, the first in the order of [SettingsMessage]. */
    val message get() = when {
        page == SettingsPage.ABOUT || page == SettingsPage.LICENCES -> SettingsMessage.LINK_FAILED.takeIf {
            link != null
        }

        failed == SettingsMessage.LOCK_FAILED && !canAsk -> SettingsMessage.NO_PIN

        else -> failed ?: SettingsMessage.NO_PIN.takeIf { !canAsk }
    }

    /** With the lock on it's hidden whatever that setting says, so there's nothing to change. */
    val canHide get() = !settings.lock

    /** It can always be turned off. */
    val canLock get() = settings.lock || canAsk

    /** With [message] as what went wrong, or null once it no longer matters. */
    internal fun failing(message: SettingsMessage?) = copy(failed = message)
}

/** What there is to tap on a settings page, as far as a tap can change it. */
data class SettingsLayout(val at: SettingsAt?, val message: SettingsMessage?, val lock: Boolean, val linksFailed: Int)

/** When this changes, something else can be under the finger, as with [FlowState.layout]. */
val SettingsState.layout get() = SettingsLayout(at, message, settings.lock, linksFailed)
