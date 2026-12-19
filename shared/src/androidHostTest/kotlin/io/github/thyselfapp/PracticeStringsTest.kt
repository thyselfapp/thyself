package io.github.thyselfapp

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Reads practice.xml from the module directory: on the JVM host the resources reader needs Android's Log.
// It holds its own copy of every quoted string, so changing one in the file fails it.
@Suppress("MagicNumber") // Test data: the counts of sections and prompts in the spec.
class PracticeStringsTest {
    private class Section(val comment: String, val strings: Map<String, String>, val arrays: Map<String, List<String>>)

    private val sections: List<Section> = readSections()

    private fun readSections(): List<Section> {
        val file = File("src/commonMain/composeResources/values/practice.xml")
        val factory = DocumentBuilderFactory.newInstance()
        factory.isIgnoringComments = false
        val root = factory.newDocumentBuilder().parse(file).documentElement
        assertEquals("resources", root.tagName)

        val result = mutableListOf<Section>()
        var comment: String? = null
        val strings = linkedMapOf<String, String>()
        val arrays = linkedMapOf<String, List<String>>()
        val seen = mutableSetOf<String>()

        fun close() {
            comment?.let { result += Section(it, strings.toMap(), arrays.toMap()) }
            strings.clear()
            arrays.clear()
        }

        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            when (node.nodeType) {
                Node.COMMENT_NODE -> {
                    close()
                    comment = node.textContent.trim()
                }

                Node.TEXT_NODE -> assertTrue(node.textContent.isBlank(), "Stray text in the file")

                Node.ELEMENT_NODE -> {
                    val element = node as Element
                    assertTrue(comment != null, "An entry sits outside the three sections")
                    val name = element.getAttribute("name")
                    assertTrue(seen.add(name), "Duplicate key $name")
                    when (element.tagName) {
                        "string" -> strings[name] = element.textContent

                        "string-array" -> {
                            val items = element.getElementsByTagName("item")
                            arrays[name] = (0 until items.length).map { items.item(it).textContent }
                        }

                        else -> error("Unexpected element ${element.tagName}")
                    }
                }

                else -> error("Unexpected node type ${node.nodeType}")
            }
        }
        close()
        return result
    }

    private val quotedStrings = linkedMapOf(
        "question_anxious" to "What am I presently anxious about?",
        "question_upset" to "What am I presently upset about?",
        "question_excited" to "What am I presently excited about?",
        "anxious_steps" to "What steps do you need to take?",
        "anxious_others" to "What do others need to do?",
        "anxious_when" to "What needs to happen when?",
        "anxious_feeling" to "Describe the feeling in more detail.",
        "anxious_points_to" to "What do you feel it points to?",
        "anxious_dangers" to "What are the real dangers?",
        "anxious_ok" to "How might I still be OK, even if it all fell apart?",
        "upset_bothers" to "What is it about these things that bothers you? Go into as much detail as possible.",
        "upset_friend" to "If this had happened to a friend, how would you advise them? What might you say?",
        "excited_describe" to "Describe your excitement as if to a sympathetic, interested friend.",
        "excited_missing" to
            "This exciting thing holds a clue to what is missing in your life; what might be missing?",
        "excited_talk" to "If this thing could talk, what might it tell me?",
        "excited_change" to "If this thing could try to change my life, what changes might it advise?",
        "excited_like_this" to "If other parts of my life were more like this, what might they be like?",
        "anxious_practical" to "Practical",
        "anxious_emotional" to "Emotional",
    )

    private val quotedArrays = linkedMapOf(
        "hints_anxious" to
            listOf("Work", "Relationships", "Children/Parents", "Health", "Money", "Things I have to do"),
        "hints_upset" to
            listOf("How have others hurt you?", "What are you sad, distressed, nostalgic, wounded about?"),
        "hints_excited" to listOf("Moments of envy.", "Day dreams.", "How nice someone or something was."),
    )

    private val credit = "Questions and prompts quoted, with small changes, from \"Philosophical Meditation\" " +
        "by The School of Life, https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/"

    private val ours = linkedMapOf(
        "anxious_worst_case" to "The worst case",
        "fragments_help" to "Just list them. A word or a name is enough, and nothing needs solving yet.",
        "fragments_help_upset" to
            "Assume something did upset you, even if nothing comes to mind. Small things count.",
        "unpack_help" to "Pick the one or two that matter most. Skip any prompt that doesn't help.",
        "unpack_help_short" to "Pick the one that matters most, from any of the three questions.",
        "comes_to_anxious" to "What it comes to: a few steps, or a fear that's now a known size.",
        "comes_to_upset" to "What it comes to: what actually hurt.",
        "comes_to_excited" to "What it comes to: something you'd like more of.",
        "how_it_works_1" to "Three questions, in order: what you're anxious, upset and excited about.",
        "how_it_works_2" to "For each one, first write down whatever comes up, in a word or two. " +
            "Then pick one or two of those and work through a few prompts.",
        "how_it_works_3" to
            "Expect it to be messy. You can skip prompts, stop whenever you like and finish later.",
    )

    private val promptKeys = listOf(
        "anxious_steps", "anxious_others", "anxious_when", "anxious_feeling", "anxious_points_to",
        "anxious_dangers", "anxious_ok", "upset_bothers", "upset_friend", "excited_describe",
        "excited_missing", "excited_talk", "excited_change", "excited_like_this",
    )

    @Test
    fun theFileHasThreeSectionsEachUnderAComment() {
        assertEquals(3, sections.size)
        assertTrue(sections[0].comment.startsWith("Quoted from The School of Life"), sections[0].comment)
        assertTrue(sections[1].comment.startsWith("The credit"), sections[1].comment)
        assertTrue(sections[2].comment.startsWith("Written for this project"), sections[2].comment)
    }

    @Test
    fun theQuotedSectionHoldsExactlyTheQuotedText() {
        val quoted = sections[0]
        assertEquals(quotedStrings, quoted.strings)
        assertEquals(quotedArrays, quoted.arrays)
        assertEquals(quotedStrings.keys.toList(), quoted.strings.keys.toList(), "Order of the strings")
    }

    @Test
    fun thePromptsAreExactlyTheFourteenInTheSpec() {
        val notPrompts =
            setOf("question_anxious", "question_upset", "question_excited", "anxious_practical", "anxious_emotional")
        val prompts = sections[0].strings.keys.filter { it !in notPrompts }
        assertEquals(promptKeys, prompts)
        assertEquals(14, prompts.size)
    }

    @Test
    fun theCreditSectionHoldsOnlyTheCredit() {
        assertEquals(mapOf("credit" to credit), sections[1].strings)
        assertTrue(sections[1].arrays.isEmpty())
    }

    @Test
    fun ourSectionHoldsOnlyOurOwnWords() {
        assertEquals(ours, sections[2].strings)
        assertTrue(sections[2].arrays.isEmpty())
    }

    @Test
    fun nothingNeedsEscapingForComposeResources() {
        // Its reader unescapes only \n, \t, \uXXXX and \\, so any backslash here would change the text shown.
        val all = sections.flatMap { it.strings.values + it.arrays.values.flatten() }
        all.forEach {
            assertTrue('\\' !in it, "Backslash in: $it")
            assertEquals(it.trim(), it, "Edge white space in: $it")
        }
    }
}
