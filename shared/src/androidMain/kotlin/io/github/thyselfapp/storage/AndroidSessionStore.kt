package io.github.thyselfapp.storage

import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteFullException
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import io.github.thyselfapp.db.ThyselfDatabase
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.Dispatchers
import java.io.File

private const val NAME = "thyself.db"

/** `thyself.db` in the no-backup directory, which Android leaves out of every backup and transfer. */
@Suppress("InjectDispatcher") // The one place the real one is chosen.
fun androidSessionStore(context: Context): SessionStore {
    val app = context.applicationContext
    return SessionStore(
        FileDatabaseSource(
            File(app.noBackupFilesDir, NAME),
            {
                AndroidSqliteDriver(ThyselfDatabase.Schema, app, NAME, callback = Callback, useNoBackupDirectory = true)
            },
            ::androidKind,
        ),
        Dispatchers.IO,
    )
}

private object Callback : AndroidSqliteDriver.Callback(ThyselfDatabase.Schema) {
    // The helper has the write-ahead log off. These return a row, so execSQL would refuse them.
    override fun onConfigure(db: SupportSQLiteDatabase) {
        for (pragma in listOf("PRAGMA secure_delete=ON", "PRAGMA journal_mode=DELETE")) {
            db.query(pragma).use { it.moveToFirst() }
        }
    }

    // The default deletes the file, and with it every session.
    override fun onCorruption(db: SupportSQLiteDatabase) = Unit
}

private fun androidKind(e: Throwable): Kind {
    val all = e.withCausesAndSuppressed()
    return when {
        all.any { it is SQLiteFullException } -> Kind.FULL
        all.any { it is SQLiteDatabaseCorruptException } -> Kind.DAMAGED
        else -> Kind.OTHER
    }
}
