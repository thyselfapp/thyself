package io.github.thyselfapp.lock

import io.github.thyselfapp.flow.SettingsAt
import io.github.thyselfapp.flow.SettingsFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What Android is asked to confirm. */
enum class Why { UNLOCK, CHANGE }

/** What came of asking. */
enum class Answer {
    /** Someone has just confirmed that it's them. */
    YES,

    /** They left it, or anything else that isn't one of the other two. */
    NO,

    /** There's nothing to ask with, or the prompt couldn't be started. */
    CANNOT,
}

private const val NO_FINGERPRINT_OR_FACE = 11
private const val NO_SENSOR = 12
private const val NO_PIN = 14

/**
 * What one of Android's error codes for the prompt comes to. Only these three say that there's nothing to ask with. A
 * sensor that's busy (1) isn't one: opening for that could be a way round the lock.
 */
fun answerToError(code: Int): Answer = when (code) {
    NO_FINGERPRINT_OR_FACE, NO_SENSOR, NO_PIN -> Answer.CANNOT
    else -> Answer.NO
}

/** Asks for the PIN or fingerprint, from the activity on screen. The answer goes to [AppLock.answered]. */
interface Asker {
    /** The phone has a PIN, pattern or password. */
    val canAsk: Boolean

    /** False if the prompt couldn't be started, and then there's no answer. */
    fun ask(why: Why): Boolean
}

/**
 * Whether the app is locked. It lives as long as the process, and is used only on the main thread. It's told when an
 * activity of the app starts, stops and resumes, and what Android answers. [elapsed] is in milliseconds, and goes on
 * while the phone sleeps.
 *
 * It's a door, not encryption, and nobody is locked out of their own writing: with nothing to ask with, it opens.
 */
class AppLock(private val settings: SettingsFlow, private val elapsed: () -> Long) {
    private val on get() = settings.state.value.settings.lock
    private val core = MutableStateFlow(on)
    private var started = 0
    private var left: Long? = null

    /** It has asked since it locked, or had an answer, so only a tap asks again. */
    private var hasAsked = false

    /** An activity made after the phone is turned gets the answer to the one before it, so this isn't in either. */
    private var asked: Why? = null

    val locked: StateFlow<Boolean> = core

    /** Android owes an answer, or never gave it. */
    val waiting get() = asked != null

    fun activityStarted() {
        val away = left?.takeIf { started == 0 }?.let { elapsed() - it } ?: 0
        if (on && away >= AWAY) lock()
        started++
    }

    fun activityStopped() {
        started--
        if (started == 0) left = elapsed()
    }

    /** Asks by itself, once each time it has locked. */
    fun activityResumed(asker: Asker) {
        settings.phoneCanAsk(asker.canAsk)
        if (core.value && !hasAsked) unlock(asker)
    }

    /** The locked page's Unlock. It always asks, whatever became of an ask before it. */
    fun unlock(asker: Asker) {
        if (!core.value) return
        hasAsked = true
        ask(asker, Why.UNLOCK)
    }

    /** The settings' switch for the lock, turned [on] or off. The change waits for the answer. */
    fun change(at: SettingsAt, on: Boolean, asker: Asker) {
        if (settings.wantLock(at, on, asker.canAsk)) ask(asker, Why.CHANGE)
    }

    /** What Android says, also about something asked before the app locked or was turned. */
    fun answered(answer: Answer, asker: Asker) {
        settings.phoneCanAsk(asker.canAsk)
        val why = asked
        asked = null
        when {
            core.value && answer == Answer.NO -> hasAsked = true
            core.value -> open()
            why == Why.CHANGE -> settings.lockAnswered(answer)
        }
        // The PIN can be a screen of its own, whose answer comes just before the app is in front again.
        if (answer == Answer.YES) left = elapsed()
    }

    private fun ask(asker: Asker, why: Why) {
        asked = why
        if (!asker.canAsk || !asker.ask(why)) answered(Answer.CANNOT, asker)
    }

    private fun lock() {
        core.value = true
        hasAsked = false
        // An answer from now on is about opening the app.
        settings.dropLockChange()
    }

    private fun open() {
        core.value = false
    }

    private companion object {
        const val AWAY = 60_000L
    }
}
