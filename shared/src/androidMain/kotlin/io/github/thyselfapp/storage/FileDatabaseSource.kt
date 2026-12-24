package io.github.thyselfapp.storage

import app.cash.sqldelight.db.SqlDriver
import io.github.thyselfapp.db.ThyselfDatabase
import io.github.thyselfapp.storage.StorageException.Kind
import java.io.File
import java.io.RandomAccessFile

private val sidecars = listOf("", "-journal", "-wal", "-shm")

/** A database in one file, checked before it's opened. The same code runs on Android and in the JVM tests. */
internal class FileDatabaseSource(
    private val file: File,
    private val createDriver: () -> SqlDriver,
    private val classifier: (Throwable) -> Kind,
) : DatabaseSource {
    @Suppress("TooGenericExceptionCaught") // Closes the driver and passes on whatever it was.
    override fun open(): SqlDriver {
        val header = ByteArray(HEADER_SIZE)
        val size = if (file.exists()) file.length() else 0L
        val read = minOf(size, HEADER_SIZE.toLong()).toInt()
        if (read > 0) RandomAccessFile(file, "r").use { it.readFully(header, 0, read) }
        val hasJournal = File(file.path + "-journal").length() > 0
        checkHeader(header.copyOf(read), size, hasJournal, ThyselfDatabase.Schema.version)
        val driver = createDriver()
        try {
            verifySettings(driver)
        } catch (e: Throwable) {
            runCatching { driver.close() }
            throw e
        }
        return driver
    }

    // The file goes last: SQLite deletes a journal it finds beside a new file. So a name is taken once its file is
    // there, and trying again after a failure half way puts the file with the journal already moved, unless there's
    // another journal by then: nothing is ever renamed over an older copy.
    override fun setAside() {
        val dir = file.absoluteFile.parentFile
        fun aside(n: Int, suffix: String) = File(dir, "${file.name}.damaged-$n$suffix")
        val present = sidecars.filter { File(dir, file.name + it).exists() }
        var n = 1
        while (aside(n, "").exists() || present.any { aside(n, it).exists() }) n++
        for (suffix in present.reversed()) {
            if (!File(dir, file.name + suffix).renameTo(aside(n, suffix))) throw StorageException(Kind.OTHER)
        }
    }

    override fun classify(e: Throwable) = classifier(e)
}

/** The exception, its causes and what was suppressed: a failed rollback can bury the error that caused it. */
internal fun Throwable.withCausesAndSuppressed(limit: Int = 16): List<Throwable> {
    val found = mutableListOf<Throwable>()
    val queue = ArrayDeque(listOf(this))
    while (queue.isNotEmpty() && found.size < limit) {
        val next = queue.removeFirst()
        if (found.none { it === next }) {
            found += next
            queue += listOfNotNull(next.cause) + next.suppressed
        }
    }
    return found
}
