package io.github.thyselfapp

import android.content.Context
import io.github.thyselfapp.settings.Settings
import io.github.thyselfapp.settings.SettingsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Two booleans in the app's own preferences. The data extraction rules keep them out of Android's backups. */
class AndroidSettingsStore(private val app: Context, private val io: CoroutineDispatcher) : SettingsStore {
    private val file get() = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    override fun read(): Settings {
        val new = Settings()
        // It throws if what's there isn't a boolean, or the file is out of reach.
        return runCatching {
            file.run { Settings(lock = getBoolean(LOCK, new.lock), hide = getBoolean(HIDE, new.hide)) }
        }.getOrDefault(new)
    }

    // Both each time: after a write that failed, Android's copy in memory has the new value all the same, and would
    // write it with the next one.
    override suspend fun write(settings: Settings): Boolean = withContext(io) {
        runCatching {
            file.edit().putBoolean(LOCK, settings.lock).putBoolean(HIDE, settings.hide).commit()
        }.getOrDefault(false)
    }

    private companion object {
        const val LOCK = "lock"
        const val HIDE = "hide"
    }
}
