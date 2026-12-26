package io.github.thyselfapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

private val RowShape = RoundedCornerShape(12.dp)
private const val PRESSED_ALPHA = 0.14f

/** A row of a list, as wide as the page: one button, which a screen reader reads as [title] and then any [detail]. */
@Composable
fun ListRow(title: String, detail: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Thyself.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier
            .fillMaxWidth()
            .touchTarget()
            .then(if (focused) Modifier.focusRing(RowShape, colors.ink, sideOutset = SideOutset) else Modifier)
            .clip(RowShape)
            .then(if (pressed) Modifier.background(colors.ink.copy(alpha = PRESSED_ALPHA)) else Modifier)
            .focusAllowed()
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        BasicText(title, style = Thyself.type.body.copy(color = colors.ink))
        if (detail != null) BasicText(detail, style = Thyself.type.small.copy(color = colors.quiet))
    }
}

private val SideOutset = 8.dp
