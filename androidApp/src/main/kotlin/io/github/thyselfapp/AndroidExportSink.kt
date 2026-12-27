package io.github.thyselfapp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.system.ErrnoException
import android.system.OsConstants
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import io.github.thyselfapp.export.ExportFiles
import io.github.thyselfapp.export.ExportOutcome
import io.github.thyselfapp.export.ExportSink
import io.github.thyselfapp.export.withinExportLimit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * The clipboard and Android's share sheet. This is the only file that touches either, and it's called only after a
 * tap. An error here can't hold the user's words, and isn't kept.
 */
class AndroidExportSink(
    private val activity: ComponentActivity,
    private val files: ExportFiles,
    private val locked: StateFlow<Boolean>,
    private val io: CoroutineDispatcher,
    private val main: CoroutineDispatcher,
) : ExportSink {
    override fun copy(text: String): ExportOutcome {
        files.empty()
        val clip = ClipData.newPlainText(activity.getString(R.string.app_name), text)
        // Android 13 and later then don't show the words in the preview. Before that it means nothing.
        clip.description.extras = PersistableBundle().apply { putBoolean(SENSITIVE, true) }
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        val marked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        return if (marked) ExportOutcome.SENT else ExportOutcome.SENT_WITHOUT_MARK
    }

    override suspend fun share(text: String, name: String): ExportOutcome {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        try {
            withContext(io) {
                if (withinExportLimit(text)) {
                    files.empty()
                    send.putExtra(Intent.EXTRA_TEXT, text)
                } else {
                    send.giveFile(addressOf(name, text))
                }
            }
        } catch (e: IOException) {
            // A folder that couldn't be made says only that it isn't there, so the space left is looked at too.
            val full = e.isOutOfSpace() || activity.cacheDir.usableSpace < text.length
            return if (full) ExportOutcome.OUT_OF_SPACE else ExportOutcome.FAILED
        }
        val started = withContext(main) { runCatching { start(send) }.getOrDefault(false) }
        if (!started) withContext(io) { files.empty() }
        return if (started) ExportOutcome.SENT else ExportOutcome.FAILED
    }

    private fun addressOf(name: String, text: String): Uri =
        FileProvider.getUriForFile(activity, "${activity.packageName}.exports", files.write(name, text))

    // The grant goes with the clip data, and lasts as long as the screen that receives it.
    private fun Intent.giveFile(address: Uri) {
        putExtra(Intent.EXTRA_STREAM, address)
        clipData = ClipData.newRawUri(null, address)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    // Not from an activity the user has left or turned: another app would come up over whatever they're doing. Nor over
    // the locked page, as the sheet shows the first words. In a task of its own, Android closes it once it's left, so
    // it isn't still there when the app has locked.
    private fun start(send: Intent): Boolean {
        val inFront = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (!inFront || locked.value) return false
        activity.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    private fun IOException.isOutOfSpace() = generateSequence<Throwable>(this) { it.cause }
        .any { it is ErrnoException && it.errno == OsConstants.ENOSPC }

    private companion object {
        // ClipDescription.EXTRA_IS_SENSITIVE, which has a name only from Android 13.
        const val SENSITIVE = "android.content.extra.IS_SENSITIVE"
    }
}
