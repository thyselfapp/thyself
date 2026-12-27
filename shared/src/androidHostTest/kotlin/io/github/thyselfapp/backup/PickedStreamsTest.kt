package io.github.thyselfapp.backup

import io.github.thyselfapp.flow.FileRead
import io.github.thyselfapp.flow.FileSaved
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.io.path.createTempFile
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** The rules for the one file the user picks. */
class PickedStreamsTest {
    private val file: File = createTempFile("picked").toFile()
    private val bytes = Random(1).nextBytes(200_000)
    private var writes = 0

    private fun picked(
        input: () -> InputStream? = { file.inputStream() },
        output: () -> OutputStream? = { file.outputStream() },
    ) = PickedStreams(EmptyCoroutineContext, input) {
        writes++
        output()
    }

    private fun PickedStreams.saved() = runBlocking { save(bytes) }

    @AfterTest
    fun delete() {
        file.delete()
    }

    @Test
    fun anEmptyFileIsWrittenAndReadBack() {
        assertEquals(FileSaved.SAVED, picked().saved())
        assertContentEquals(bytes, file.readBytes())
        assertContentEquals(bytes, assertIs<FileRead.Whole>(runBlocking { picked().read() }).bytes)
    }

    @Test
    fun oneWithASingleByteInItIsNeverOpenedForWriting() {
        for (byte in listOf(Byte.MIN_VALUE, 0, -1)) {
            file.writeBytes(byteArrayOf(byte))
            assertEquals(FileSaved.NOT_EMPTY, picked().saved())
            assertContentEquals(byteArrayOf(byte), file.readBytes())
        }
        assertEquals(0, writes)
    }

    @Test
    fun oneThatCantBeReadIsNeverOpenedForWriting() {
        assertFailsWith<IOException> { picked(input = { null }).saved() }
        assertFailsWith<IOException> { picked(input = { throw IOException() }).saved() }
        assertFailsWith<IOException> {
            picked(input = {
                object : InputStream() {
                    override fun read(): Int = throw IOException()
                }
            }).saved()
        }
        assertEquals(0, writes)
    }

    @Test
    fun itsSavedOnlyIfItReadsBackTheSame() {
        val changes = listOf<(ByteArray) -> ByteArray>(
            { it.copyOf(it.size - 1) },
            { it + 0 },
            { it.copyOf().also { copy -> copy[copy.size - 1]++ } },
            { ByteArray(0) },
        )
        for (change in changes) {
            file.writeBytes(ByteArray(0))
            val output = {
                object : ByteArrayOutputStream() {
                    override fun close() = file.writeBytes(change(toByteArray()))
                }
            }
            assertEquals(FileSaved.FAILED, picked(output = output).saved())
        }
    }

    @Test
    fun failingOnlyWhenItsClosedIsAFailure() {
        val output = {
            object : FilterOutputStream(file.outputStream()) {
                override fun close() {
                    super.close()
                    throw IOException()
                }
            }
        }
        assertFailsWith<IOException> { picked(output = output).saved() }
        assertFailsWith<IOException> {
            file.writeBytes(ByteArray(0))
            picked(output = { null }).saved()
        }
    }

    @Test
    fun theLimitItselfIsReadAndAByteMoreIsNot() {
        file.writeBytes(ByteArray(BACKUP_LIMIT_BYTES))
        assertEquals(BACKUP_LIMIT_BYTES, assertIs<FileRead.Whole>(runBlocking { picked().read() }).bytes.size)
        file.appendBytes(byteArrayOf(1))
        assertIs<FileRead.TooBig>(runBlocking { picked().read() })
    }

    @Test
    fun oneThatNeverEndsIsGivenUpAtTheLimit() {
        var given = 0L
        val endless = object : InputStream() {
            override fun read() = 1

            override fun read(b: ByteArray, off: Int, len: Int): Int = minOf(len, 1000).also { given += it }
        }
        assertIs<FileRead.TooBig>(runBlocking { picked(input = { endless }).read() })
        assertEquals(BACKUP_LIMIT_BYTES + 1L, given)
    }
}
