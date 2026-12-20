package io.github.thyselfapp.export

import kotlin.test.Test
import kotlin.test.assertEquals

class ExportSafetyTest {
    @Test
    fun allLineBreaksBecomeOneSpaceOnOneLine() {
        assertEquals("a b c d e f g", safeLine("a\r\nb\rc\nd\u0085e\u2028f\u2029g"))
    }

    @Test
    fun aTrailingRunOfHashesGetsOneBackslashBeforeIt() {
        assertEquals("fear \\##", safeLine("fear ##"))
        assertEquals("fear \\#", safeLine("fear #"))
        assertEquals("\\##", safeLine("##"))
    }

    @Test
    fun aRunOfHashesBeforeTrailingWhiteSpaceOrALineBreakCountsAsAtTheEnd() {
        assertEquals("fear \\## ", safeLine("fear ##\n"))
        assertEquals("fear \\##  ", safeLine("fear ##\u2028 "))
    }

    @Test
    fun backslashesBeforeATagCantCancelTheEscape() {
        assertEquals("\\\\\\<!-- x", safeBlock("\\<!-- x"))
        assertEquals("\\\\\\\\\\<b>", safeLine("\\\\<b>"))
        assertEquals("C:\\dir and \\< 3", safeBlock("C:\\dir and \\< 3"))
    }

    @Test
    fun hashesInTheMiddleOfALineAreLeftAlone() {
        assertEquals("a ## b #hashtag", safeLine("a ## b #hashtag"))
    }

    @Test
    fun aFragmentEndingInHashesIsSafeOnAListLineToo() {
        assertEquals("one \\##", safeListItem("one ##"))
    }

    @Test
    fun aFragmentOnAListLineFollowsTheLineRules() {
        assertEquals("\\# one", safeListItem("# one"))
        assertEquals("\\- - -", safeListItem("- - -"))
        assertEquals("\\```", safeListItem("```"))
    }

    @Test
    fun headingsGetABackslashBeforeTheirFirstHash() {
        for (n in 1..6) assertEquals("\\" + "#".repeat(n) + " x", safeBlock("#".repeat(n) + " x"))
        assertEquals("\\#\tx", safeBlock("#\tx"))
        assertEquals("\\#", safeBlock("#"))
        assertEquals("\\######", safeBlock("######"))
    }

    @Test
    fun notHeadingsAreLeftAlone() {
        assertEquals("#hashtag", safeBlock("#hashtag"))
        assertEquals("####### seven", safeBlock("####### seven"))
        assertEquals("a # b", safeBlock("a # b"))
    }

    @Test
    fun indentedLinesAreEscapedAfterTheirIndent() {
        assertEquals("   \\## x", safeBlock("   ## x"))
        assertEquals("\t\\# x", safeBlock("\t# x"))
        assertEquals(" \t \\---", safeBlock(" \t ---"))
        assertEquals("    \\```", safeBlock("    ```"))
    }

    @Test
    fun fencesGetABackslash() {
        assertEquals("\\```", safeBlock("```"))
        assertEquals("\\````kotlin", safeBlock("````kotlin"))
        assertEquals("\\~~~", safeBlock("~~~"))
        assertEquals("``two``", safeBlock("``two``"))
        assertEquals("a ```", safeBlock("a ```"))
    }

    @Test
    fun rulesAndSetextLinesGetABackslash() {
        for (line in listOf("---", "===", "***", "___", "- - -", "* * *", "_ _ _", "-", "=", "--- ", "-=*_")) {
            assertEquals("\\" + line, safeBlock(line), "line: $line")
        }
        assertEquals("--- x", safeBlock("--- x"))
        assertEquals("- item", safeBlock("- item"))
        assertEquals("* item", safeBlock("* item"))
    }

    @Test
    fun everyLineBreakStartsANewLineInABlock() {
        assertEquals("a\n\\---\n\\# b\n\\===\n\\```\nc", safeBlock("a\r\n---\r# b\u2028===\u2029```\u0085c"))
    }

    @Test
    fun blankLinesAtTheStartAndEndAreDroppedButNotInTheMiddle() {
        assertEquals("a\n\nb", safeBlock(" \n\t\n\na\n\nb\n \n\n"))
        assertEquals("", safeBlock(" \n \n"))
        assertEquals("  keep indent", safeBlock("\n  keep indent"))
    }

    @Test
    fun anAngleBracketBeforeALetterSlashBangOrQuestionMarkGetsABackslash() {
        assertEquals("\\<!-- hidden", safeLine("<!-- hidden"))
        assertEquals("\\<script>x\\</script>", safeLine("<script>x</script>"))
        assertEquals("\\<?php", safeLine("<?php"))
        assertEquals("a\n\\<b>\nc \\<i", safeBlock("a\n<b>\nc <i"))
    }

    @Test
    fun otherAngleBracketsAreLeftAlone() {
        assertEquals("<3 a < b a<3 <", safeLine("<3 a < b a<3 <"))
        assertEquals("<3\na < b", safeBlock("<3\na < b"))
    }

    @Test
    fun everythingElseIsLeftAsTyped() {
        val text = "1. one\n* two\n> quote\n*emph* **bold** `code`\n[l](u)\n|t|\n  indented"
        assertEquals(text, safeBlock(text))
    }
}
