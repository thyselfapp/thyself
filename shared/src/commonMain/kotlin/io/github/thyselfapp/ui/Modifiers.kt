package io.github.thyselfapp.ui

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The least size of anything that can be tapped. */
internal val TouchSize = 48.dp

internal fun Modifier.touchTarget(): Modifier = defaultMinSize(minWidth = TouchSize, minHeight = TouchSize)

/**
 * A line just inside the edge of [shape]. It's drawn, not laid out, so a thicker line for focus
 * doesn't move anything.
 */
internal fun Modifier.outline(shape: Shape, color: Color, width: Dp): Modifier = drawBehind {
    val line = width.toPx()
    inset(line / 2f) {
        drawOutline(shape.createOutline(size, layoutDirection, this), color, style = Stroke(line))
    }
}
