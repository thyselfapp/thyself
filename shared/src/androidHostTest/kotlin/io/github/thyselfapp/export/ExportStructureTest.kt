package io.github.thyselfapp.export

import io.github.thyselfapp.session.Answer
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.Session
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val TAIL_LINES = 3

/** Text chosen to break the document's structure, in every field that holds stored text. */
class ExportStructureTest {
    private val text = exportText()

    private val nasty = listOf(
        "# h1", "## h2 ##", "   ### h3", "\t# tab", "#", "####### seven", "```", "~~~~", "    ```", "- - -", "***",
        "___", "===", "---", "<!-- hidden", "<script>alert(1)</script>", "</div>", "<?php", "\\<!-- slash",
        "a < b", "<3", "#hashtag", "crlf\r\n# a", "cr\r# b", "nel\u0085# c", "ls\u2028## d", "ps\u2029### e", "end ##",
    ).joinToString("\n")

    /** Fragments, prompts and questions with the same text, which ends in a run of `#`. */
    private val nastyLine = nasty.replace("\r\n", "\n").replace("\n", "\r\n") + " ##"

    /** What [nastyLine] becomes on one line. */
    private val onOneLine = "# h1 ## h2 ##    ### h3 \t# tab # ####### seven ``` ~~~~     ``` - - - *** ___ === --- " +
        "\\<!-- hidden \\<script>alert(1)\\</script> \\</div> \\<?php \\\\\\<!-- slash " +
        "a < b <3 #hashtag crlf # a cr # b nel # c ls ## d ps ### e end ## \\##"

    private fun nastySession(mode: Mode, id: String, date: String): Session {
        fun fragment(n: String, question: Question) = frag(
            "$id$n",
            nastyLine,
            chosen = true,
            answers = listOf(
                Answer("anxious_steps", nastyLine, nasty),
                Answer("${question.name.lowercase()}_unknown", nastyLine, nasty),
            ),
            comesTo = nasty,
        )
        val s = session(
            id,
            "${date}T07:12:00Z",
            mode = mode,
            anxious = listOf(fragment("1", Question.ANXIOUS), frag("c", "one, two ##")),
            upset = listOf(fragment("2", Question.UPSET)),
            excited = listOf(fragment("3", Question.EXCITED)),
        )
        return s.copy(notes = s.notes.map { it.copy(text = nastyLine) })
    }

    private val atxHeading = Regex("^ {0,3}#{1,6}([ \t]|$)")
    private val ruleLine = Regex("^ {0,3}[-=*_ \t]+$")
    private val fenceLine = Regex("^ {0,3}(`{3,}|~{3,})")
    private val rawHtml = Regex("""(?<!\\)(\\\\)*<[A-Za-z/!?]""")
    private val oddBreaks = Regex("[\r\u0085\u2028\u2029]")

    private fun assertSafe(output: String, headings: List<String>) {
        val lines = output.split("\n")
        assertEquals(headings, lines.filter { atxHeading.containsMatchIn(it) })
        assertEquals(listOf("---"), lines.filter { ruleLine.matches(it) && it.isNotBlank() })
        assertEquals(emptyList(), lines.filter { fenceLine.containsMatchIn(it) })
        assertFalse(rawHtml.containsMatchIn(output), "raw HTML")
        assertFalse(oddBreaks.containsMatchIn(output), "a line break other than \\n")
        assertEquals(listOf("---", CREDIT, ""), lines.takeLast(TAIL_LINES))
    }

    private fun sessionHeadings(title: String, hashes: String) = listOf(
        "$hashes Philosophical meditation: $title",
        "$hashes# 1. $onOneLine",
        "$hashes## Unpacked: $onOneLine",
        "$hashes# 2. $onOneLine",
        "$hashes## Unpacked: $onOneLine",
        "$hashes# 3. $onOneLine",
        "$hashes## Unpacked: $onOneLine",
    )

    @Test
    fun aPromptTextWithNoWordsIsLeftOutAndItsAnswerKept() {
        for (prompt in listOf("", " ", "*", "* *", "\t")) {
            val answers = listOf(Answer("anxious_steps", prompt, "kept"))
            val f = frag("a", "one", chosen = true, answers = answers, comesTo = "")
            val out = renderSession(session("s", "2026-12-08T07:12:00Z", anxious = listOf(f)), text)
            assertTrue("### Unpacked: one\n\nkept\n\n## 2." in out, out)
        }
    }

    @Test
    fun oneFullSession() {
        val output = renderSession(nastySession(Mode.FULL, "f", "2026-12-08"), text)
        assertSafe(output, sessionHeadings("Tuesday 8 December 2026", "#"))
        assertTrue(output.contains("\n- \\# h1 ## h2 ##"), "the list line of a fragment is escaped too")
        assertTrue(output.contains("\n\\# h1\n\\## h2 ##\n"), "an answer is escaped line by line")
    }

    @Test
    fun oneShortSession() {
        assertSafe(
            renderSession(nastySession(Mode.SHORT, "s", "2026-12-08"), text),
            sessionHeadings("Tuesday 8 December 2026", "#"),
        )
    }

    @Test
    fun aRange() {
        val sessions = listOf(nastySession(Mode.SHORT, "s", "2026-12-03"), nastySession(Mode.FULL, "f", "2026-12-02"))
        val output = renderRange(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-09"), sessions, text)
        assertSafe(
            output,
            listOf("# Philosophical meditation: 1 December 2026 to 9 December 2026") +
                sessionHeadings("Wednesday 2 December 2026", "##") + sessionHeadings("Thursday 3 December 2026", "##"),
        )
    }
}
