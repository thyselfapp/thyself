package io.github.thyselfapp.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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

    /** A pair is covered when one with the same colours needs at least as much. */
    private fun covered(front: Shade, back: Shade, need: Need) =
        colorPairs.any { it.front == front && it.back == back && it.need.ratio >= need.ratio }

    private fun assertCovered(what: String, front: Shade, back: Shade, need: Need) =
        assertTrue(covered(front, back, need), "$what: $front on $back isn't a pair that needs ${need.ratio}")

    @Test
    fun everyColourAChipIsDrawnInIsInAPair() {
        for (enabled in listOf(true, false)) {
            for (chosen in listOf(true, false)) {
                val look = chipLook(enabled, chosen)
                val back = look.fill ?: Shade.Background
                val what = "chip enabled=$enabled chosen=$chosen"
                assertCovered("$what text", look.ink, back, Need.Text)
                assertCovered("$what mark", look.markInk, back, Need.Text)
                assertCovered("$what edge", look.edge, back, Need.Edge)
                assertCovered("$what ring", look.ring, Shade.Background, Need.Edge)
                look.tick?.let { assertCovered("$what tick", it, back, Need.Edge) }
            }
        }
    }

    @Test
    fun aDisabledChipHasNoFillAndAChosenOneKeepsItsTick() {
        assertNull(chipLook(enabled = false, chosen = true).fill)
        assertNull(chipLook(enabled = false, chosen = false).fill)
        assertTrue(chipLook(enabled = false, chosen = true).tick != null)
        assertTrue(chipLook(enabled = true, chosen = true).fill != null)
    }

    @Test
    fun everyColourAButtonIsDrawnInIsInAPair() {
        for (back in listOf(Shade.Background, Shade.Message, Shade.Surface)) {
            val quiet = buttonLook(filled = false, enabled = true)
            assertCovered("quiet button text", quiet.text, back, Need.Text)
            assertCovered("quiet button ring", quiet.ring, back, Need.Edge)
            assertCovered("filled button ring", buttonLook(filled = true, enabled = true).ring, back, Need.Edge)
        }
        val filled = buttonLook(filled = true, enabled = true)
        assertCovered("filled button text", filled.text, checkNotNull(filled.fill), Need.Text)
        // A disabled button sits on the page.
        for (filledToo in listOf(true, false)) {
            val off = buttonLook(filledToo, enabled = false)
            assertCovered("disabled button text", off.text, Shade.Background, Need.Text)
            off.outline?.let { assertCovered("disabled button outline", it, Shade.Background, Need.Edge) }
        }
    }

    @Test
    fun everyColourASwitchIsDrawnInIsInAPair() {
        for (enabled in listOf(true, false)) {
            for (on in listOf(true, false)) {
                val look = switchLook(on, enabled)
                val what = "switch enabled=$enabled on=$on"
                assertCovered("$what outline", look.outline, Shade.Background, Need.Edge)
                assertCovered("$what knob", look.knob, look.fill ?: Shade.Background, Need.Edge)
                assertCovered("$what word", look.word, Shade.Background, Need.Text)
                assertCovered("$what ring", look.ring, Shade.Background, Need.Edge)
            }
        }
        assertTrue(switchLook(on = true, enabled = true).fill != null)
        assertNull(switchLook(on = false, enabled = true).fill)
    }

    @Test
    fun theBarsPartsDifferByMoreThanColour() {
        val done = segmentLook(filled = true)
        val todo = segmentLook(filled = false)
        assertTrue(done.fill != null && todo.fill == null, "Only a part that's done has a fill")
        assertEquals(Shade.Edge, todo.outline)
        assertCovered("part done", checkNotNull(done.fill), Shade.Background, Need.Edge)
        assertCovered("part to do", checkNotNull(todo.outline), Shade.Background, Need.Edge)
    }

    @Test
    fun selectedTextCanStillBeRead() {
        for ((name, colors) in sets) {
            val behind = blend(colors.accent, colors.background, SELECTION_ALPHA)
            val r = ratio(colors.ink, behind)
            assertTrue(r >= Need.Text.ratio, "$name: ink on the selection is $r")
        }
    }

    private fun blend(top: Color, under: Color, alpha: Float) = Color(
        red = top.red * alpha + under.red * (1 - alpha),
        green = top.green * alpha + under.green * (1 - alpha),
        blue = top.blue * alpha + under.blue * (1 - alpha),
    )
}
