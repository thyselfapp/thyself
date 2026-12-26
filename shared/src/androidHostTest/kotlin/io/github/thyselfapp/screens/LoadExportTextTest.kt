package io.github.thyselfapp.screens

import io.github.thyselfapp.export.ExportText
import io.github.thyselfapp.export.exportText
import kotlinx.coroutines.runBlocking
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals

// The resources reader needs Android's Log on the JVM host, so loadExportText itself isn't run here: its
// mapping from keys to fields is, with the XML files read directly, against the words the other tests use.
class LoadExportTextTest {
    private fun strings(file: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/commonMain/composeResources/values/$file"))
        val all = doc.getElementsByTagName("string")
        return (0 until all.length).map { all.item(it) as Element }.associate {
            it.getAttribute("name") to
                it.textContent
        }
    }

    private fun fields(t: ExportText) = listOf(
        t.title, t.dateRange, t.startedFull, t.startedShort, t.notFinished, t.introFull, t.introShort,
        t.rangeIntro, t.fragments, t.nothingWritten, t.unpacked, t.comesTo, t.sessionsMany, t.sessionsOne,
        t.sessionsNone, t.credit,
    )

    @Test
    fun everyFieldIsReadFromItsOwnKey() {
        val values = strings("export.xml") + strings("practice.xml")
        val loaded = runBlocking { exportTextFrom { values.getValue(it) } }
        assertEquals(fields(exportText()), fields(loaded))
        assertEquals(fields(loaded).size, fields(loaded).toSet().size) // None is read from another's key.
    }
}
