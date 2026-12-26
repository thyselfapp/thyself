package io.github.thyselfapp.export

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val NAME = "thyself-2026-12-08.md"
private const val PATIENCE = 5L
private const val A_WHILE = 200L

class ExportFilesTest {
    private val cache = createTempDirectory("exports-test").toFile()
    private val folder = File(cache, "exports")
    private val files = ExportFiles(folder)

    private fun names() = folder.walk().filter { it.isFile }.map { it.name }.toList()

    @AfterTest
    fun cleanUp() {
        cache.deleteRecursively()
    }

    @Test
    fun theFileHasTheExactBytesUnderItsName() {
        val text = "# Zoë\r\n\nan invented worry \uD83D\uDE00\n"
        val file = files.write(NAME, text)
        assertEquals(NAME, file.name)
        assertEquals(folder, file.parentFile.parentFile)
        assertContentEquals(text.toByteArray(Charsets.UTF_8), file.readBytes())
        assertEquals(listOf(NAME), names())
    }

    @Test
    fun theOneBeforeGoesWhenAnotherIsWritten() {
        files.write(NAME, "an invented worry")
        files.write("thyself-2026-12-09.md", "another")
        assertEquals(listOf("thyself-2026-12-09.md"), names())
    }

    @Test
    fun anotherWithTheSameNameIsNotWhereTheFirstWas() {
        val first = files.write(NAME, "an invented worry")
        val second = files.write(NAME, "another")
        assertNotEquals(first, second)
        assertFalse(first.exists())
        assertEquals("another", second.readText())
        assertEquals(1, folder.list()?.size)
    }

    @Test
    fun onlyItsOwnFolderIsEmptied() {
        val other = File(cache, "other.txt").apply { writeText("kept") }
        files.write(NAME, "an invented worry")
        files.empty()
        assertEquals(emptyList(), names())
        assertTrue(other.exists())
    }

    @Test
    fun emptyingAFolderThatIsntThereIsNothing() {
        files.empty()
        assertFalse(folder.exists())
    }

    @Test
    fun aFullDiskIsToldAndLeavesNothingHalfWritten() {
        val full = ExportFiles(folder) { file ->
            val out = file.outputStream()
            object : OutputStream() {
                override fun write(b: Int) = throw IOException("No space left on device")

                override fun write(b: ByteArray, off: Int, len: Int) {
                    out.write(b, off, len / 2)
                    throw IOException("No space left on device")
                }

                override fun close() = out.close()
            }
        }
        val error = assertFailsWith<IOException> { full.write(NAME, "an invented worry") }
        assertFalse("worry" in error.toString())
        assertEquals(emptyList(), names())
    }

    @Test
    fun emptyingWaitsForAFileBeingWrittenWhichHasNoNameUntilItIsWhole() {
        val writing = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        val slow = ExportFiles(folder) { file ->
            val out = file.outputStream()
            writing.countDown()
            goOn.await(PATIENCE, TimeUnit.SECONDS)
            out
        }
        var wasWhole = false
        val writer = thread { wasWhole = slow.write(NAME, "an invented worry").name == NAME }
        assertTrue(writing.await(PATIENCE, TimeUnit.SECONDS))
        assertEquals(1, names().size)
        assertFalse(NAME in names())
        val emptier = thread { slow.empty() }
        emptier.join(A_WHILE)
        assertTrue(emptier.isAlive)
        goOn.countDown()
        writer.join()
        emptier.join()
        assertTrue(wasWhole)
        assertEquals(emptyList(), names())
    }
}
