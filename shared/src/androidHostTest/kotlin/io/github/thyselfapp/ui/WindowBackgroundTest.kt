package io.github.thyselfapp.ui

import androidx.compose.ui.graphics.toArgb
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals

private const val HEX_RADIX = 16
private const val HEX_DIGITS = 6

/** The window's background before the first frame is the page colour of [LightColors] and [DarkColors]. */
class WindowBackgroundTest {
    private fun windowBackground(folder: String): String {
        val file = File("../androidApp/src/main/res/$folder/themes.xml")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val items = root.getElementsByTagName("item")
        val found = (0 until items.length).map { items.item(it) as Element }
        // Nothing else in the theme: the one attribute, and the style has no other parts.
        assertEquals(listOf("android:windowBackground"), found.map { it.getAttribute("name") }, folder)
        return found.single().textContent.trim()
    }

    private fun hex(argb: Int) =
        "#" + argb.toUInt().toString(HEX_RADIX).padStart(HEX_DIGITS, '0').takeLast(HEX_DIGITS).uppercase()

    @Test
    fun lightThemeHasTheLightPage() {
        assertEquals(hex(LightColors.background.toArgb()), windowBackground("values"))
    }

    @Test
    fun darkThemeHasTheDarkPage() {
        assertEquals(hex(DarkColors.background.toArgb()), windowBackground("values-night"))
    }
}
