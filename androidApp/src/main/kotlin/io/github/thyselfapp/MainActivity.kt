package io.github.thyselfapp

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.view.contentcapture.ContentCaptureManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.thyselfapp.ui.AskKeyboardNotToLearn
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val flows get() = AppProcess.flows(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        hideAsSet()
        keepWordsInTheApp()
        val flows = flows
        val asker = AppProcess.asker(this)
        val sink = AppProcess.sink(this)
        val pickers = AppProcess.pickers(this)
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { flows.history.followWhileShown() } }
        setContent {
            AskKeyboardNotToLearn {
                App(flows, asker, sink, pickers) { enabled, onBack -> BackHandler(enabled, onBack) }
            }
        }
    }

    // Out of screenshots, recordings and recent apps. The flag is set by the time this returns, so before anything is
    // drawn: lifecycleScope starts at once on the main thread. After that it follows the settings, also while the
    // activity isn't on screen.
    private fun hideAsSet() {
        val settings = flows.settings.state
        lifecycleScope.launch {
            settings.collect {
                if (it.settings.hidden) window.addFlags(FLAG_SECURE) else window.clearFlags(FLAG_SECURE)
            }
        }
    }

    // What the user writes isn't offered to autofill services or to Android's content capture.
    private fun keepWordsInTheApp() {
        val decor = window.decorView
        decor.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            decor.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        }
        // Compose gives the capture service its text itself, whatever the window says. Only this stops it when
        // the window isn't hidden.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION") // From API 37, for FLAG_SECURE, which is off if the user turns hiding off.
            getSystemService(ContentCaptureManager::class.java)?.setContentCaptureEnabled(false)
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) flows.session.appBackgrounded()
    }
}
