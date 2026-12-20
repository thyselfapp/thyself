package io.github.thyselfapp.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Checks the colours the way WCAG 2.x does, from the colours themselves. */
class ColorPairsTest {
    private val sets = mapOf("light" to LightColors, "dark" to DarkColors)

    private fun channel(c: Float): Double {
        val v = c.toDouble()
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(c: Color) = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)

    private fun ratio(a: Color, b: Color): Double {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun everyPairHasEnoughContrastInBothSets() {
        for ((name, colors) in sets) {
            for (pair in colorPairs) {
                val r = ratio(colors[pair.front], colors[pair.back])
                assertTrue(
                    r >= pair.need.ratio,
                    "$name: ${pair.front} on ${pair.back} (${pair.where}) is $r, needs ${pair.need.ratio}",
                )
            }
        }
    }

    @Test
    fun everyColourIsInAPair() {
        val used = colorPairs.flatMap { listOf(it.front, it.back) }.toSet()
        assertEquals(emptyList(), Shade.entries.filter { it !in used }, "Shades in no pair")
    }

    @Test
    fun theGivenColoursAreTheOnesAsked() {
        assertEquals(Color(0xFFF6F7F4), LightColors.background)
        assertEquals(Color(0xFF1F2622), LightColors.ink)
        assertEquals(Color(0xFF2F5D50), LightColors.accent)
        assertEquals(Color(0xFF151A18), DarkColors.background)
        assertEquals(Color(0xFFE6EAE6), DarkColors.ink)
        assertEquals(Color(0xFF9CCBB9), DarkColors.accent)
    }

    @Test
    fun theRatioWorksOutAsWcagDoes() {
        assertEquals(21.0, ratio(Color.Black, Color.White), 1e-9)
        assertEquals(1.0, ratio(Color.White, Color.White), 1e-9)
    }
}
