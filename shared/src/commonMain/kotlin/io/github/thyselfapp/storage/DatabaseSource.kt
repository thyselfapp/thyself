package io.github.thyselfapp.storage

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import io.github.thyselfapp.storage.StorageException.Kind

/** Where the database is and how to open it. Each platform has its own. */
internal interface DatabaseSource {
    /** Checks the file, opens it and checks the connection's settings. Throws [StorageException] or anything raw. */
    fun open(): SqlDriver

    /** Renames the damaged file and its journal, keeping every byte. The driver is closed first. */
    fun setAside()

    /** Which kind of error a raw exception from the driver is. */
    fun classify(e: Throwable): Kind
}

internal const val HEADER_SIZE = 100
private const val VERSION_AT = 60
private val magic = "SQLite format 3\u0000".encodeToByteArray()

/** An empty file is new. With a journal, SQLite repairs the file as it opens, so it's left to judge it. */
internal fun checkHeader(header: ByteArray, size: Long, hasJournal: Boolean, appVersion: Long) {
    if (size == 0L) return
    if (size < HEADER_SIZE || header.size < HEADER_SIZE || !header.copyOf(magic.size).contentEquals(magic)) {
        if (hasJournal) return
        throw StorageException(Kind.DAMAGED)
    }
    val version = (0 until 4).fold(0L) { acc, i -> (acc shl 8) or (header[VERSION_AT + i].toLong() and 0xff) }
    if (version > appVersion) throw StorageException(Kind.NEWER)
}

/** Reads the settings back from the open connection. */
internal fun verifySettings(driver: SqlDriver) {
    fun read(sql: String): String? = driver.executeQuery(
        null,
        sql,
        { c -> QueryResult.Value(if (c.next().value) c.getString(0) else null) },
        0,
    ).value
    if (read("PRAGMA secure_delete") != "1" || read("PRAGMA journal_mode")?.lowercase() != "delete") {
        throw StorageException(Kind.OTHER)
    }
}
