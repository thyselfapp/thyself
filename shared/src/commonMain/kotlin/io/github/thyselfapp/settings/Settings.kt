package io.github.thyselfapp.settings

/** The user's settings, with what they are on a new install. */
data class Settings(val lock: Boolean = false, val hide: Boolean = true) {
    /** Kept out of screenshots and recent apps. Always so with the lock on: they'd show the page it covers. */
    val hidden: Boolean get() = hide || lock
}

/** Where the settings are kept. Nothing the user wrote goes in it. */
interface SettingsStore {
    /** Each setting that's missing is as on a new install. If they can't be read, all of them are. */
    fun read(): Settings

    /** True once they're written. If it's false the old ones still hold, whatever [read] would say by then. */
    suspend fun write(settings: Settings): Boolean
}
