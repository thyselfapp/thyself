package io.github.thyselfapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private val ButtonShape = RoundedCornerShape(24.dp)
private const val PRESSED_ALPHA = 0.14f

/**
 * A button. At least 48 dp high and wide. [label] is what a screen reader says when [text] isn't
 * enough ("Remove this word", not "Remove"). A quiet button's text lines up with the edge of what's
 * above it unless it is [centred].
 */
@Suppress("LongParameterList") // Texts and state come in as parameters.
@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ActionStyle = ActionStyle.Filled,
    enabled: Boolean = true,
    label: String? = null,
    centred: Boolean = false,
) {
    val colors = Thyself.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val filled = style == ActionStyle.Filled
    val textColor =
        when {
            !enabled -> colors.disabledInk
            filled -> colors.onAccent
            else -> colors.accent
        }
    val shaded = if (pressed) colors.ink.copy(alpha = PRESSED_ALPHA) else Color.Transparent
    Box(
        modifier =
        modifier
            .touchTarget()
            .clip(ButtonShape)
            .then(if (filled && enabled) Modifier.background(colors.accent) else Modifier)
            .then(if (filled && !enabled) Modifier.outline(ButtonShape, colors.disabledEdge, 1.5.dp) else Modifier)
            .drawWithContent {
                drawContent()
                drawRect(shaded)
            }.then(if (focused) Modifier.outline(ButtonShape, colors.ink, 2.dp) else Modifier)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ).then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
            .padding(horizontal = if (filled) 20.dp else 0.dp, vertical = 10.dp),
        contentAlignment = if (filled || centred) Alignment.Center else Alignment.CenterStart,
    ) {
        BasicText(text, style = Thyself.type.label.copy(color = textColor, textAlign = TextAlign.Center))
    }
}
