package io.github.thyselfapp.storage

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.thyselfapp.db.ThyselfDatabase
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

// SQLite's own result codes.
private const val SQLITE_CORRUPT = 11
private const val SQLITE_FULL = 13
private const val SQLITE_NOTADB = 26

internal fun jdbcKind(e: Throwable): Kind {
    val codes = e.withCausesAndSuppressed().filterIsInstance<java.sql.SQLException>().map { it.errorCode and 0xff }
    return when {
        SQLITE_FULL in codes -> Kind.FULL
        SQLITE_CORRUPT in codes || SQLITE_NOTADB in codes -> Kind.DAMAGED
        else -> Kind.OTHER
    }
}

/** A store on a real file in a temp directory, with the JDBC driver standing in for Android's. */
open class StoreTest {
    protected val dir: File = Files.createTempDirectory("thyself-store").toFile()
    protected val file = File(dir, "thyself.db")

    /** How often a store has opened the file. */
    @Volatile
    protected var opened = 0

    @AfterTest
    fun deleteDir() {
        dir.deleteRecursively()
    }

    internal fun source(secureDelete: Boolean = true, maxPages: Int? = null) = FileDatabaseSource(
        file,
        {
            opened++
            val properties = Properties().apply {
                setProperty("secure_delete", secureDelete.toString())
                maxPages?.let { setProperty("max_page_count", it.toString()) }
            }
            val driver = JdbcSqliteDriver("jdbc:sqlite:${file.path}", properties)
            val version = driver.executeQuery(null, "PRAGMA user_version", { c ->
                c.next()
                QueryResult.Value(c.getLong(0))
            }, 0).value
            if (version == 0L) {
                ThyselfDatabase.Schema.create(driver)
                driver.execute(null, "PRAGMA user_version = 1", 0)
            }
            driver
        },
        ::jdbcKind,
    )

    /** A new store each time: the same file, as after a restart. */
    @Suppress("InjectDispatcher") // The tests use real files, so the real one.
    protected fun store(secureDelete: Boolean = true, maxPages: Int? = null) =
        SessionStore(source(secureDelete, maxPages), Dispatchers.IO)

    protected fun storeOn(io: CoroutineDispatcher) = SessionStore(source(), io)

    /** A store whose every attempt to open runs out of memory. */
    @Suppress("InjectDispatcher") // The tests use real files, so the real one.
    protected fun storeWithoutMemory() =
        SessionStore(FileDatabaseSource(file, { throw OutOfMemoryError() }, ::jdbcKind), Dispatchers.IO)

    protected fun <T> run(block: suspend () -> T): T = runBlocking { block() }

    protected fun assertKind(kind: Kind, block: suspend () -> Any?) {
        assertEquals(kind, assertFailsWith<StorageException> { run(block) }.kind)
    }

    /** Straight to the file, around the store. */
    protected fun sql(statement: String, vararg args: Any?) {
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { c ->
            c.prepareStatement(statement).use { p ->
                args.forEachIndexed { i, a -> p.setObject(i + 1, a) }
                p.execute()
            }
        }
    }

    protected fun <T> rows(query: String, read: (java.sql.ResultSet) -> T): List<T> =
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { c ->
            c.createStatement().executeQuery(query).use { r ->
                generateSequence { if (r.next()) read(r) else null }.toList()
            }
        }

    @Suppress("MagicNumber") // Sizes, positions and offsets that only this uses.
    protected fun savedRow(id: String) = rows(
        "SELECT id, startedAtMillis, offsetSeconds, mode, finishedAtMillis, notes FROM session WHERE id = '$id'",
    ) { r ->
        (1..6).map { r.getObject(it) }
    }
}
