package io.github.thyselfapp.backup

import io.github.thyselfapp.flow.FileRead
import io.github.thyselfapp.flow.FileSaved
import io.github.thyselfapp.flow.PickedFile
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.CoroutineContext

/**
 * The file the user picked, as whatever keeps it gives it: each call of [input] and [output] opens it again, and
 * null means that it can't. [output] empties the file, so it's asked for only once the file was read as empty.
 */
class PickedStreams(
    private val io: CoroutineContext,
    private val input: () -> InputStream?,
    private val output: () -> OutputStream?,
) : PickedFile {
    override suspend fun save(bytes: ByteArray): FileSaved = withContext(io) {
        when {
            !opened(input).use { it.read() == END } -> FileSaved.NOT_EMPTY

            else -> {
                // Some keep what's written until it's closed, and only then say that it failed.
                opened(output).use { it.write(bytes) }
                if (opened(input).use { it.holds(bytes) }) FileSaved.SAVED else FileSaved.FAILED
            }
        }
    }

    override suspend fun read(): FileRead = withContext(io) {
        opened(input).use { it.upTo(BACKUP_LIMIT_BYTES) }?.let { FileRead.Whole(it) } ?: FileRead.TooBig
    }

    private fun <T : Any> opened(open: () -> T?): T = open() ?: throw IOException("It can't be opened")

    private companion object {
        const val END = -1
        const val PIECE = 64 * 1024

        /** Null if there's more than [limit]. What a provider says of a file's size isn't believed. */
        fun InputStream.upTo(limit: Int): ByteArray? {
            var held = ByteArray(PIECE)
            var size = 0
            while (true) {
                if (size == held.size) held = held.copyOf(minOf(size * 2, limit + 1))
                val more = read(held, size, held.size - size)
                if (more == END) return held.copyOf(size)
                size += more
                if (size > limit) return null
            }
        }

        fun InputStream.holds(bytes: ByteArray): Boolean {
            val piece = ByteArray(PIECE)
            var at = 0
            while (true) {
                val more = read(piece)
                if (more == END) return at == bytes.size
                if (more > bytes.size - at || (0 until more).any { piece[it] != bytes[at + it] }) return false
                at += more
            }
        }
    }
}
