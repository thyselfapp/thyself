package io.github.thyselfapp

import android.content.Context
import io.github.thyselfapp.flow.SessionFlow
import io.github.thyselfapp.screens.loadPracticeTexts
import io.github.thyselfapp.storage.androidSessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.offsetIn
import kotlin.time.Clock

/**
 * What lives as long as the process: one store, one [SessionFlow] and the scope they work in. Made the first time
 * it's asked for. Turning the phone or closing the activity loses nothing and cancels nothing.
 */
object AppProcess {
    private class Made(val flow: SessionFlow)

    private var made: Made? = null

    @Synchronized
    fun flow(context: Context): SessionFlow = made?.flow ?: make(context.applicationContext).also { made = Made(it) }

    @Suppress("InjectDispatcher") // The one place the scope for the process is made.
    private fun make(app: Context): SessionFlow {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        // The texts are a few short strings from the app's own resources, read once.
        val texts = runBlocking { loadPracticeTexts() }
        return SessionFlow(
            store = androidSessionStore(app),
            now = { Clock.System.now() },
            offsetAt = { it.offsetIn(TimeZoneContext.System.currentTimeZone()) },
            texts = texts,
            scope = scope,
        )
    }
}
