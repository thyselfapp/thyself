package io.github.thyselfapp

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.contentcapture.ContentCaptureManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val flow get() = AppProcess.flow(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        keepWordsInTheApp()
        val flow = flow
        val history = AppProcess.history(this)
        val sink = AppProcess.sink(this)
        AppProcess.registerPickers(this)
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { history.followWhileShown() } }
        setContent { App(flow, history, sink) { enabled, onBack -> BackHandler(enabled, onBack) } }
    }

    // What the user writes isn't offered to autofill services or to Android's content capture.
    private fun keepWordsInTheApp() {
        val decor = window.decorView
        decor.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            decor.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        }
        // Compose gives the capture service its text itself, whatever the window says. Only this stops it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION") // Deprecated only from API 37, and nothing else stops Compose's text.
            getSystemService(ContentCaptureManager::class.java)?.setContentCaptureEnabled(false)
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) flow.appBackgrounded()
    }
}
