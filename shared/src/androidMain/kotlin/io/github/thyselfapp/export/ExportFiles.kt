package io.github.thyselfapp.export

import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.uuid.Uuid

/**
 * The one export that's too long to share as text, as a file in [folder], which is only for this. Whatever was there
 * goes when the next is shared or copied, when the app starts, and after any session is deleted: it may hold it.
 * Writing and emptying take turns. Not for the main thread.
 */
class ExportFiles(private val folder: File, private val open: (File) -> OutputStream = { it.outputStream() }) {
    private val turns = Any()

    /** Empties the folder. What can't be deleted now goes the next time. */
    fun empty() = synchronized(turns) { emptyNow() }

    /**
     * Empties the folder and writes [text] as UTF-8. The file has its [name] only once it's whole. It's in a folder of
     * its own with a random name: an app that was given an address can go on reading it, and must not find the next
     * export there because that has the same dates.
     */
    fun write(name: String, text: String): File = synchronized(turns) {
        emptyNow()
        val own = File(folder, Uuid.random().toString())
        own.mkdirs()
        val part = File(own, "$name.part")
        val whole = File(own, name)
        var done = false
        try {
            open(part).use { it.write(text.encodeToByteArray()) }
            done = part.renameTo(whole)
        } finally {
            if (!done) own.deleteRecursively()
        }
        if (!done) throw IOException("The export couldn't be renamed")
        whole
    }

    private fun emptyNow() {
        folder.listFiles()?.forEach { it.deleteRecursively() }
    }
}
