package io.github.thyselfapp.lock

import io.github.thyselfapp.flow.FakeSettings
import io.github.thyselfapp.flow.Rig
import io.github.thyselfapp.flow.SettingsFlow
import io.github.thyselfapp.flow.SettingsMessage
import io.github.thyselfapp.flow.test
import io.github.thyselfapp.settings.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A phone that notes what it's asked, and never answers by itself. */
private class FakeAsker : Asker {
    override var canAsk = true
    var throws = false
    val asks = mutableListOf<Why>()

    override fun ask(why: Why): Boolean {
        if (!throws) asks += why
        return !throws
    }
}

private const val SECOND = 1000L

class AppLockTest {
    private inner class LockRig(val rig: Rig, on: Boolean) {
        val store = FakeSettings(Settings(lock = on))
        val phone = FakeAsker()
        var time = 5 * SECOND
        val settings = SettingsFlow(store, rig.flow, rig.scope)
        var lock = AppLock(settings) { time }

        val locked get() = lock.locked.value
        val isOn get() = settings.state.value.settings.lock
        val message get() = settings.state.value.message

        fun come() {
            lock.activityStarted()
            lock.activityResumed(phone)
        }

        fun leave() = lock.activityStopped()

        fun away(seconds: Long) {
            leave()
            time += seconds * SECOND
        }

        fun answer(answer: Answer) {
            lock.answered(answer, phone)
            rig.settle()
        }

        fun unlocked() {
            come()
            answer(Answer.YES)
            assertFalse(locked)
            phone.asks.clear()
        }

        /** Opens the settings, and taps the lock's switch. */
        fun tap(on: Boolean) {
            settings.show()
            lock.change(checkNotNull(settings.state.value.at), on, phone)
            rig.settle()
        }
    }

    private fun lockTest(on: Boolean, body: LockRig.() -> Unit) = test { rig ->
        rig.load()
        LockRig(rig, on).body()
    }

    @Test
    fun withTheSettingOffItNeverLocks() = lockTest(on = false) {
        come()
        assertFalse(locked)
        away(3600)
        come()
        assertFalse(locked)
        assertEquals(emptyList(), phone.asks)
    }

    @Test
    fun withTheSettingOffALongCancelledAskDoesntLock() = lockTest(on = false) {
        come()
        tap(on = true)
        away(90)
        lock.activityStarted()
        answer(Answer.NO)
        lock.activityResumed(phone)
        assertFalse(locked)
        assertFalse(isOn)
        assertEquals(listOf(Why.CHANGE), phone.asks)
    }

    @Test
    fun itStartsLockedAndAsksOnceByItself() = lockTest(on = true) {
        assertTrue(locked)
        come()
        assertEquals(listOf(Why.UNLOCK), phone.asks)
        lock.activityResumed(phone)
        assertEquals(1, phone.asks.size)
        answer(Answer.NO)
        lock.activityResumed(phone)
        assertEquals(1, phone.asks.size, "Leaving the prompt doesn't bring it back")
        assertTrue(locked)
        lock.unlock(phone)
        assertEquals(2, phone.asks.size)
        answer(Answer.YES)
        assertFalse(locked)
    }

    @Test
    fun unlockAsksAgainWhenAnAnswerNeverCame() = lockTest(on = true) {
        come()
        lock.unlock(phone)
        lock.unlock(phone)
        assertEquals(3, phone.asks.size)
        answer(Answer.YES)
        assertFalse(locked)
        lock.unlock(phone)
        assertEquals(3, phone.asks.size, "A tap on the page that's gone")
    }

    @Test
    fun aMinuteAwayLocksAndLessDoesnt() = lockTest(on = true) {
        unlocked()
        away(59)
        come()
        assertFalse(locked)
        away(60)
        come()
        assertTrue(locked)
        assertEquals(listOf(Why.UNLOCK), phone.asks)
    }

    @Test
    fun eachTimeAwayIsCountedByItself() = lockTest(on = true) {
        unlocked()
        repeat(5) {
            away(40)
            come()
        }
        assertFalse(locked)
    }

    @Test
    fun itAsksByItselfAgainWhenItLocksAgain() = lockTest(on = true) {
        come()
        answer(Answer.NO)
        away(10)
        come()
        assertEquals(1, phone.asks.size)
        away(60)
        come()
        assertEquals(2, phone.asks.size)
    }

    @Test
    fun turningThePhoneChangesNothingAlsoBehindThePrompt() = lockTest(on = true) {
        come()
        leave()
        come()
        assertEquals(1, phone.asks.size)
        assertTrue(locked)
        answer(Answer.YES)
        assertFalse(locked)
        leave()
        come()
        assertFalse(locked)
    }

    @Test
    fun withTwoWindowsItCountsFromWhenBothAreLeft() = lockTest(on = true) {
        unlocked()
        come()
        away(3600)
        come()
        assertFalse(locked, "One was there all along")
        leave()
        time += 50 * SECOND
        leave()
        time += 59 * SECOND
        come()
        assertFalse(locked)
        away(60)
        come()
        come()
        assertTrue(locked)
        assertEquals(1, phone.asks.size, "One ask for both")
    }

    @Test
    fun aYesAfterItHasLockedAgainUnlocks() = lockTest(on = true) {
        come()
        away(120)
        lock.activityStarted()
        answer(Answer.YES)
        lock.activityResumed(phone)
        assertFalse(locked)
        assertEquals(1, phone.asks.size)
    }

    @Test
    fun aYesJustBeforeTheAppIsInFrontStartsTheMinuteAgain() = lockTest(on = true) {
        come()
        away(120)
        answer(Answer.YES)
        come()
        assertFalse(locked)
        assertEquals(1, phone.asks.size)
    }

    @Test
    fun aNoAfterItHasLockedAgainDoesntBringThePromptStraightBack() = lockTest(on = true) {
        come()
        away(120)
        lock.activityStarted()
        answer(Answer.NO)
        lock.activityResumed(phone)
        assertTrue(locked)
        assertEquals(1, phone.asks.size)
    }

    @Test
    fun aNewProcessTakesTheAnswerToTheOneBefore() = lockTest(on = true) {
        come()
        lock = AppLock(settings) { time }
        lock.activityStarted()
        answer(Answer.YES)
        lock.activityResumed(phone)
        assertFalse(locked)
        assertEquals(1, phone.asks.size)
    }

    @Test
    fun withNothingToAskWithItOpensAndTheSettingStays() {
        for (how in listOf("no PIN", "a start that throws", "an error")) {
            lockTest(on = true) {
                phone.canAsk = how != "no PIN"
                phone.throws = how == "a start that throws"
                come()
                if (how == "an error") answer(Answer.CANNOT)
                assertFalse(locked, how)
                assertTrue(isOn, how)
                phone.canAsk = true
                phone.throws = false
                away(60)
                come()
                assertTrue(locked, "It asks again once it can, after $how")
            }
        }
    }

    @Test
    fun onlyThreeErrorsMeanThatThereIsNothingToAskWith() {
        val opening = (0..30).filter { answerToError(it) == Answer.CANNOT }
        assertEquals(listOf(11, 12, 14), opening)
        // Busy for a moment, timed out, cancelled by Android, too many tries, left by the user, the button.
        for (code in listOf(1, 3, 5, 7, 9, 10, 13)) assertEquals(Answer.NO, answerToError(code), "Error $code")
    }

    @Test
    fun aSensorThatIsBusyDoesntOpen() = lockTest(on = true) {
        come()
        answer(answerToError(1))
        assertTrue(locked)
        lock.unlock(phone)
        assertEquals(2, phone.asks.size)
    }

    @Test
    fun theOtherAnswersAfterItHasLockedAgainAndToANewProcess() {
        for (new in listOf(true, false)) {
            for (answer in listOf(Answer.NO, Answer.CANNOT)) {
                lockTest(on = true) {
                    come()
                    away(120)
                    if (new) lock = AppLock(settings) { time }
                    lock.activityStarted()
                    answer(answer)
                    lock.activityResumed(phone)
                    assertEquals(answer == Answer.NO, locked)
                    assertEquals(1, phone.asks.size)
                }
            }
        }
    }

    @Test
    fun itKnowsWhetherAnAnswerIsOwed() = lockTest(on = true) {
        assertFalse(lock.waiting)
        come()
        assertTrue(lock.waiting)
        away(120)
        lock.activityStarted()
        assertTrue(lock.waiting, "On the PIN's own screen all that time")
        answer(Answer.YES)
        assertFalse(lock.waiting)
    }

    @Test
    fun aTapFromAPageThatIsGoneChangesNothing() = lockTest(on = false) {
        come()
        settings.show()
        val earlier = checkNotNull(settings.state.value.at)
        settings.back(earlier)
        lock.change(earlier, on = true, phone)
        assertEquals(emptyList(), phone.asks)
        answer(Answer.YES)
        assertFalse(isOn)
    }

    @Test
    fun aYesTurnsItOnAndOff() = lockTest(on = false) {
        come()
        tap(on = true)
        assertFalse(isOn, "Not before the answer")
        assertEquals(emptyList(), store.writes)
        answer(Answer.YES)
        assertTrue(isOn)
        assertFalse(locked)
        tap(on = false)
        assertTrue(isOn)
        answer(Answer.YES)
        assertFalse(isOn)
        assertEquals(listOf(Why.CHANGE, Why.CHANGE), phone.asks)
        assertEquals(listOf(true, false), store.writes.map { it.lock })
    }

    @Test
    fun anyOtherAnswerDropsTheChange() {
        for (on in listOf(true, false)) {
            lockTest(on = !on) {
                if (!on) unlocked() else come()
                tap(on)
                answer(Answer.NO)
                assertEquals(!on, isOn)
                answer(Answer.YES)
                assertEquals(!on, isOn, "It was dropped")
                assertNull(message)
                assertEquals(emptyList(), store.writes)
            }
        }
    }

    @Test
    fun aNewTapReplacesTheChangeThatWaits() = lockTest(on = false) {
        come()
        tap(on = true)
        tap(on = true)
        assertEquals(2, phone.asks.size, "A lost answer doesn't leave the switch dead")
        answer(Answer.YES)
        assertTrue(isOn)
        assertEquals(1, store.writes.size)
    }

    @Test
    fun aChangeThatWaitsWhenTheAppLocksIsDropped() = lockTest(on = true) {
        unlocked()
        tap(on = false)
        away(60)
        lock.activityStarted()
        assertTrue(locked)
        // The answer to the switch says that it's them, so it opens, but the switch stays.
        answer(Answer.YES)
        assertFalse(locked)
        assertTrue(isOn)

        tap(on = false)
        away(60)
        come()
        lock.unlock(phone)
        answer(Answer.YES)
        assertFalse(locked)
        assertTrue(isOn)
        assertEquals(emptyList(), store.writes)
    }

    @Test
    fun withoutAPinItCantBeTurnedOnAndIsTurnedOffWithoutAsking() {
        lockTest(on = false) {
            phone.canAsk = false
            come()
            assertEquals(SettingsMessage.NO_PIN, message)
            assertFalse(settings.state.value.canLock)
            tap(on = true)
            assertFalse(isOn)
            assertEquals(SettingsMessage.NO_PIN, message)
        }
        lockTest(on = true) {
            phone.canAsk = false
            come()
            assertTrue(settings.state.value.canLock)
            tap(on = false)
            assertFalse(isOn)
            assertEquals(emptyList(), phone.asks)
        }
    }

    @Test
    fun aPinSetOrRemovedMeanwhileIsSeen() = lockTest(on = false) {
        phone.canAsk = false
        come()
        away(10)
        phone.canAsk = true
        come()
        assertNull(message)
        assertTrue(settings.state.value.canLock)
        // Removed without the app being left.
        phone.canAsk = false
        tap(on = true)
        assertEquals(SettingsMessage.NO_PIN, message)
        assertEquals(emptyList(), phone.asks)
    }

    @Test
    fun whenThePromptFailsItIsLeftOffWithAMessageOrTurnedOffWithout() {
        for (throws in listOf(true, false)) {
            lockTest(on = false) {
                come()
                phone.throws = throws
                tap(on = true)
                if (!throws) answer(Answer.CANNOT)
                assertFalse(isOn)
                assertEquals(SettingsMessage.LOCK_FAILED, message)
                phone.throws = false
                tap(on = true)
                assertNull(message, "It goes with the next tap")
            }
            lockTest(on = true) {
                unlocked()
                phone.throws = throws
                tap(on = false)
                if (!throws) answer(Answer.CANNOT)
                assertFalse(isOn)
                assertNull(message)
            }
        }
    }

    @Test
    fun aPromptThatFailsBecauseThePinIsGoneSaysThat() = lockTest(on = false) {
        come()
        tap(on = true)
        phone.canAsk = false
        answer(Answer.CANNOT)
        assertEquals(SettingsMessage.NO_PIN, message)
    }

    @Test
    fun aLockThatCouldntBeWrittenStaysAsItWas() = lockTest(on = false) {
        come()
        store.fails = true
        tap(on = true)
        answer(Answer.YES)
        assertFalse(isOn)
        assertEquals(SettingsMessage.FAILED, message)
        away(60)
        come()
        assertFalse(locked)
    }

    @Test
    fun anAnswerWhileTheHidingIsWrittenKeepsBoth() = lockTest(on = false) {
        come()
        tap(on = true)
        val gate = CompletableDeferred<Unit>()
        store.gate = gate
        settings.hide(checkNotNull(settings.state.value.at), on = false)
        answer(Answer.YES)
        store.gate = CompletableDeferred()
        gate.complete(Unit)
        rig.settle()
        assertTrue(settings.state.value.writing, "The second is still to be written")
        store.gate?.complete(Unit)
        rig.settle()
        assertFalse(settings.state.value.writing)
        assertEquals(Settings(lock = true, hide = false), settings.state.value.settings)
        assertEquals(Settings(lock = true, hide = false), store.kept)
    }
}
