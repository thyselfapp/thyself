package io.github.thyselfapp.screens

import org.w3c.dom.Element
import java.io.File
import java.security.MessageDigest
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the about and licences pages say that isn't in `strings.xml`. */
class AboutTest {
    /** Each text's words, whatever is between them, by checksum. The three are as published, the MIT one twice. */
    private val published = mapOf(
        "licence_gpl" to "972a178adadacfbdddec346b16d45fd4ed9937ec5e4a5bb46d8685ba4e73a0b1",
        "licence_apache" to "0ffddef9e48f8a09aed5caf2d44f7ba1c1be2d9b8e0a6f693b1635b2d5566645",
        "licence_mit_nbvcxz" to "3daed04742c3eab3d8dc6cd57f63e50152ed67d519e6a7bebf58594070db89ec",
        "licence_mit_zxcvbn" to "01ccff4311e6286113ac8700b83ff3821cea37b44f31a29b6eb0b0f32bd38c2c",
    )

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }

    private fun words(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    private fun checksum(text: String) = MessageDigest.getInstance("SHA-256")
        .digest(words(text).toByteArray()).toHexString()

    private fun licences(): Map<String, List<String>> {
        val file = File(root, "shared/src/commonMain/composeResources/values/licences.xml")
        val arrays = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            .getElementsByTagName("string-array")
        return (0 until arrays.length).map { arrays.item(it) as Element }.associate { array ->
            val items = array.getElementsByTagName("item")
            array.getAttribute("name") to (0 until items.length).map { items.item(it).textContent }
        }
    }

    @Test
    fun theLicencesAreWordForWord() {
        assertEquals(published, licences().mapValues { checksum(it.value.joinToString(" ")) })
        assertEquals(published["licence_gpl"], checksum(File(root, "LICENSE").readText()), "The repository's own")
    }

    @Test
    fun noParagraphNeedsEscaping() {
        for (paragraph in licences().values.flatten()) {
            assertTrue('\\' !in paragraph && '\n' !in paragraph && paragraph == paragraph.trim(), paragraph)
        }
    }

    @Test
    fun theLinksAreTheseThree() {
        assertEquals(
            listOf(
                "https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/",
                "https://web.archive.org/web/20190818152857/" +
                    "https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/",
                "https://github.com/thyselfapp/thyself",
            ),
            Link.entries.map { it.address },
        )
    }

    @Test
    fun everyCreditIsThere() {
        val apache = listOf("AndroidX", "Compose Multiplatform", "Kotlin", "SQLDelight", "Guava", "JSpecify")
        val others = listOf("nbvcxz", "zxcvbn", "EFF")
        val whats = credits.map { it.what }
        assertEquals(emptyList(), whats.zip(apache + others).filterNot { (what, name) -> what.startsWith(name) })
        assertEquals((apache + others).size, whats.size)
        assertEquals(whats.take(apache.size), credits.filter { it.licence == "Apache License 2.0" }.map { it.what })
        // The MIT licence asks for its copyright lines to go with it.
        for (credit in credits.filter { it.licence == "MIT License" }) {
            assertTrue(licences().values.any { it.first() == credit.whose }, credit.whose)
        }
    }
}
