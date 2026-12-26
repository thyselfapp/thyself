package io.github.thyselfapp.export

import kotlinx.datetime.LocalDate

/**
 * Android's buffer for handing data to another app is about 1 MB for the whole process, a UTF-16 unit takes two
 * bytes, and the text can be in an intent more than once. This leaves room for four copies in 320 KB.
 */
private const val LIMIT = 40_000

/** Whether the text can go in an intent or on the clipboard, and not in a file. */
fun withinExportLimit(text: String) = text.length <= LIMIT

/** `thyself-2026-12-08.md`, with `-unfinished` for a session not finished, or the range as `from-to-to`. */
fun exportFileName(from: LocalDate, to: LocalDate = from, unfinished: Boolean = false): String {
    require(!unfinished || from == to)
    return buildString {
        append("thyself-").append(from)
        if (to != from) append("-to-").append(to)
        if (unfinished) append("-unfinished")
        append(".md")
    }
}
