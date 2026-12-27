package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.Comparison
import io.github.thyselfapp.storage.Export
import io.github.thyselfapp.storage.SessionStore
import io.github.thyselfapp.storage.add
import io.github.thyselfapp.storage.allFinished
import io.github.thyselfapp.storage.compare
import kotlinx.datetime.LocalDate

/** Opens the phone's own file pickers. What they answer goes to [BackupFlow], whichever activity is there by then. */
interface BackupFiles {
    /** False if the picker for a new file, with [name] suggested, didn't open. */
    suspend fun chooseNew(name: String): Boolean

    suspend fun chooseExisting(): Boolean
}

enum class FileSaved { SAVED, NOT_EMPTY, FAILED }

sealed interface FileRead {
    class Whole(val bytes: ByteArray) : FileRead

    /** It's over the limit for a backup, and not all of it was read. */
    data object TooBig : FileRead
}

/** The one file the user picked. Anything thrown means that it failed. */
interface PickedFile {
    /** Writes only to a file that was read as empty, and says it's saved only once it has been read back the same. */
    suspend fun save(bytes: ByteArray): FileSaved

    suspend fun read(): FileRead
}

/** `thyself-backup-2026-12-08.json` */
fun backupFileName(date: LocalDate) = "thyself-backup-$date.json"

/** What [BackupFlow] needs of the store, so that tests can hold a call or make it fail. */
internal interface BackupStorage {
    suspend fun allFinished(): Export

    suspend fun compare(sessions: List<Session>): Comparison

    suspend fun add(sessions: List<Session>): List<String>
}

internal fun SessionStore.forBackup(): BackupStorage {
    val store = this
    return object : BackupStorage {
        override suspend fun allFinished() = store.allFinished()

        override suspend fun compare(sessions: List<Session>) = store.compare(sessions)

        override suspend fun add(sessions: List<Session>) = store.add(sessions)
    }
}
