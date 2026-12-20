package io.github.thyselfapp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ChipShape = RoundedCornerShape(24.dp)
private val TickSize = 18.sp

private const val TICK_START_X = 0.14f
private const val TICK_START_Y = 0.54f
private const val TICK_MID_X = 0.4f
private const val TICK_MID_Y = 0.78f
private const val TICK_END_X = 0.86f
private const val TICK_END_Y = 0.24f

/**
 * A word or short phrase that can be tapped. A chosen one is shown by a tick and a fill as well as by
 * colour, and by [stateText] to a screen reader ("Chosen"). [mark] is a note in words under the text
 * ("Has writing"). [label] replaces what a screen reader says when [text] isn't enough.
 */
@Suppress("LongParameterList") // Texts and state come in as parameters.
@Composable
fun Chip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ChipKind = ChipKind.Action,
    chosen: Boolean = false,
    enabled: Boolean = true,
    mark: String? = null,
    stateText: String? = null,
    label: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val showChosen = chosen && kind != ChipKind.Action
    val look = chipLook(Thyself.colors, enabled, showChosen)
    Row(
        modifier =
        modifier
            .touchTarget()
            .clip(ChipShape)
            .then(if (showChosen) Modifier.background(Thyself.colors.chipFill) else Modifier)
            .outline(ChipShape, look.edge, if (showChosen || focused) 2.dp else 1.5.dp)
            .chipPress(kind, chosen, interaction, enabled, onClick)
            .semantics {
                if (label != null) contentDescription = label
                if (stateText != null) stateDescription = stateText
            }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showChosen) {
            Tick(look.tick)
            Spacer(Modifier.width(8.dp))
        }
        Column {
            BasicText(text, style = Thyself.type.body.copy(color = look.ink))
            if (mark != null) {
                BasicText(
                    mark,
                    style = Thyself.type.small.copy(color = look.markInk),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

private class ChipLook(val edge: Color, val ink: Color, val markInk: Color, val tick: Color)

private fun chipLook(colors: ThyselfColors, enabled: Boolean, chosen: Boolean): ChipLook = when {
    !enabled -> ChipLook(colors.disabledEdge, colors.disabledInk, colors.disabledInk, colors.disabledInk)
    chosen -> ChipLook(colors.accent, colors.onChipFill, colors.onChipFill, colors.accent)
    else -> ChipLook(colors.edge, colors.ink, colors.quiet, colors.accent)
}

private fun Modifier.chipPress(
    kind: ChipKind,
    chosen: Boolean,
    interaction: MutableInteractionSource,
    enabled: Boolean,
    onClick: () -> Unit,
): Modifier = when (kind) {
    ChipKind.Action -> clickable(interaction, null, enabled, role = Role.Button, onClick = onClick)
    ChipKind.Choice -> toggleable(chosen, interaction, null, enabled, Role.Checkbox) { onClick() }
    ChipKind.OneOf -> selectable(chosen, interaction, null, enabled, Role.RadioButton, onClick)
}

@Composable
private fun Tick(color: Color) {
    Canvas(Modifier.size(with(LocalDensity.current) { TickSize.toDp() })) {
        val path =
            Path().apply {
                moveTo(size.width * TICK_START_X, size.height * TICK_START_Y)
                lineTo(size.width * TICK_MID_X, size.height * TICK_MID_Y)
                lineTo(size.width * TICK_END_X, size.height * TICK_END_Y)
            }
        drawPath(path, color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
