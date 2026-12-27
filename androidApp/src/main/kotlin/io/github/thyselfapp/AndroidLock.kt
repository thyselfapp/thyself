package io.github.thyselfapp

import android.app.KeyguardManager
import androidx.activity.ComponentActivity
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.registerForAuthenticationResult
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import io.github.thyselfapp.lock.Answer
import io.github.thyselfapp.lock.AppLock
import io.github.thyselfapp.lock.Asker
import io.github.thyselfapp.lock.Why
import io.github.thyselfapp.lock.answerToError
import io.github.thyselfapp.screens.LockTexts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Asks for the PIN or fingerprint, and tells [lock] what Android says and when the [activity] comes and goes. This is
 * the only file that touches either. To be made in `onCreate`, each time: the library gives an answer only to the last
 * launcher registered, also when what asked was the activity before the phone was turned.
 */
class AndroidLock(private val activity: ComponentActivity, private val lock: AppLock, private val texts: LockTexts) :
    Asker,
    DefaultLifecycleObserver {
    // There's one launcher, whatever it asks for: with two, the library would answer only the second.
    private val launcher = activity.registerForAuthenticationResult { lock.answered(answer(it), this) }

    init {
        activity.lifecycle.addObserver(this)
    }

    override val canAsk get() = activity.getSystemService(KeyguardManager::class.java).isDeviceSecure

    // Whatever is thrown, the prompt isn't there, and the user mustn't be locked out for it.
    override fun ask(why: Why): Boolean = runCatching {
        val title = when (why) {
            Why.UNLOCK -> texts.unlock
            Why.CHANGE -> texts.change
        }
        launcher.launch(biometricRequest(title, Biometric.Fallback.DeviceCredential) {})
    }.isSuccess

    override fun onStart(owner: LifecycleOwner) = lock.activityStarted()

    override fun onStop(owner: LifecycleOwner) = lock.activityStopped()

    // On Android 8 to 10 the PIN is a screen of its own, whose answer comes just after this. Without the wait, someone
    // who took a minute over it would be asked again on top of their yes.
    override fun onResume(owner: LifecycleOwner) {
        if (!lock.waiting) return lock.activityResumed(this)
        owner.lifecycleScope.launch {
            delay(ANSWER_MILLIS)
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                lock.activityResumed(this@AndroidLock)
            }
        }
    }

    private fun answer(result: AuthenticationResult): Answer =
        if (result.isSuccess()) Answer.YES else result.error()?.let { answerToError(it.errorCode) } ?: Answer.NO

    private companion object {
        const val ANSWER_MILLIS = 300L
    }
}
