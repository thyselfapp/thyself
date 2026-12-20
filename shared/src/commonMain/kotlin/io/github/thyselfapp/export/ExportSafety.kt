package io.github.thyselfapp.export

// What's stored can't change the structure of an export: every stored string goes through one of these.

private val lineBreak = Regex("""\r\n|[\r\u0085\u2028\u2029]""")
private val htmlStart = Regex("""(\\*)<(?=[A-Za-z/!?])""")
private val headingStart = Regex("""^#{1,6}([ \t]|$)""")
private val fenceStart = Regex("""^(`{3,}|~{3,})""")
private val ruleLine = Regex("""^[-=*_ \t]+$""")

/** Line breaks as `\n`: `\r\n`, `\r`, U+0085, U+2028 and U+2029 all count. */
internal fun normalizeLineBreaks(text: String) = text.replace(lineBreak, "\n")

/** Backslashes already before the `<` are doubled, or they would cancel the one added. */
private fun escapeHtml(text: String) = htmlStart.replace(text) { it.groupValues[1].repeat(2) + "\\<" }

/** For a heading, a bold prompt or a `Fragments:` line: one line, with no `#` run left at the end to be swallowed. */
internal fun safeLine(text: String): String {
    val line = escapeHtml(normalizeLineBreaks(text).replace('\n', ' '))
    val end = line.trimEnd().length
    var start = end
    while (start > 0 && line[start - 1] == '#') start--
    return if (start < end) line.substring(0, start) + "\\" + line.substring(start) else line
}

/** A fragment on a `- ` line: one line, which then follows the line rules too. */
internal fun safeListItem(text: String) = safeBlockLine(safeLine(text))

/** For answers and what it comes to: blank lines at the start and end dropped, and each line made safe. */
internal fun safeBlock(text: String): String = normalizeLineBreaks(text).split('\n')
    .dropWhile { it.isBlank() }
    .dropLastWhile { it.isBlank() }
    .joinToString("\n") { safeBlockLine(escapeHtml(it)) }

/** A backslash before the first character that isn't a space or tab, if the line starts a heading, fence or rule. */
private fun safeBlockLine(line: String): String {
    val start = line.indexOfFirst { it != ' ' && it != '\t' }
    if (start < 0) return line
    val rest = line.substring(start)
    val risky = headingStart.containsMatchIn(rest) || fenceStart.containsMatchIn(rest) || ruleLine.matches(rest)
    return if (risky) line.substring(0, start) + "\\" + rest else line
}
