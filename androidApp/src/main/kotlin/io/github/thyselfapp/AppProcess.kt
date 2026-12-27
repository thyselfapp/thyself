package io.github.thyselfapp

import android.content.Context
import android.os.SystemClock
import androidx.activity.ComponentActivity
import io.github.thyselfapp.backup.AndroidBackupCipher
import io.github.thyselfapp.backup.AndroidPassphraseCheck
import io.github.thyselfapp.export.ExportFiles
import io.github.thyselfapp.export.ExportSink
import io.github.thyselfapp.flow.BackupFiles
import io.github.thyselfapp.flow.BackupFlow
import io.github.thyselfapp.flow.Flows
import io.github.thyselfapp.flow.HistoryFlow
import io.github.thyselfapp.flow.SessionFlow
import io.github.thyselfapp.flow.SettingsFlow
import io.github.thyselfapp.lock.AppLock
import io.github.thyselfapp.lock.Asker
import io.github.thyselfapp.screens.LockTexts
import io.github.thyselfapp.screens.loadExportText
import io.github.thyselfapp.screens.loadLockTexts
import io.github.thyselfapp.screens.loadPracticeTexts
import io.github.thyselfapp.storage.androidSessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.offsetIn
import kotlinx.datetime.todayIn
import java.io.File
import kotlin.time.Clock

/**
 * What lives as long as the process: one store, the four flows, the lock, the files they use and the scope they
 * work in. Made the first time it's asked for. Turning the phone or closing the activity loses nothing and cancels
 * nothing.
 */
object AppProcess {
    private class Made(
        val flows: Flows,
        val lockTexts: LockTexts,
        val files: ExportFiles,
        val backupFiles: AndroidBackupFiles,
    )

    private var made: Made? = null

    @Synchronized
    private fun made(context: Context) = made ?: make(context.applicationContext).also { made = it }

    fun flows(context: Context): Flows = made(context).flows

    /** For each new activity: asks for the PIN or fingerprint from it, and tells the lock when it comes and goes. */
    fun asker(activity: ComponentActivity): Asker = made(activity).run { AndroidLock(activity, flows.lock, lockTexts) }

    /** For each new activity: what Android's file pickers answer goes to the backup's flow. */
    fun pickers(activity: ComponentActivity): BackupFiles =
        made(activity).run { backupFiles.also { it.register(activity, flows.backup) } }

    /** Shares and copies from the [activity] on screen. */
    @Suppress("InjectDispatcher") // The one place the dispatchers are chosen.
    fun sink(activity: ComponentActivity): ExportSink =
        made(activity).run { AndroidExportSink(activity, files, flows.lock.locked, Dispatchers.IO, Dispatchers.Main) }

    @Suppress("InjectDispatcher") // The one place the scope for the process is made, and the dispatchers chosen.
    private fun make(app: Context): Made {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        // The texts are a few short strings from the app's own resources, read once.
        val (texts, exportText) = runBlocking { loadPracticeTexts() to loadExportText() }
        val files = ExportFiles(File(app.cacheDir, "exports"))
        // One left from last time may hold a session deleted since.
        scope.launch(Dispatchers.IO) { files.empty() }
        val store = androidSessionStore(app)
        val zone = { TimeZoneContext.System.currentTimeZone() }
        val flow = SessionFlow(
            store = store,
            now = { Clock.System.now() },
            offsetAt = { it.offsetIn(zone()) },
            texts = texts,
            scope = scope,
            onDeleted = files::empty,
        )
        val history = HistoryFlow(
            store = store,
            session = flow,
            text = exportText,
            today = { Clock.System.todayIn(zone()) },
            onDeleted = files::empty,
            scope = scope,
        )
        val backup = BackupFlow(
            store = store,
            session = flow,
            cipher = AndroidBackupCipher(),
            check = AndroidPassphraseCheck(),
            today = { Clock.System.todayIn(zone()) },
            scope = scope,
        )
        // Read here, before the first page is drawn.
        val settings = SettingsFlow(AndroidSettingsStore(app, Dispatchers.IO), flow, scope)
        val lock = AppLock(settings, SystemClock::elapsedRealtime)
        return Made(
            Flows(flow, history, backup, settings, lock),
            runBlocking { loadLockTexts() },
            files,
            AndroidBackupFiles(app, lock.locked, Dispatchers.IO, Dispatchers.Main),
        )
    }
}
