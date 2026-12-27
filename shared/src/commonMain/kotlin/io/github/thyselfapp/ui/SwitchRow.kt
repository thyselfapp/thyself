package io.github.thyselfapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

private val RowShape = RoundedCornerShape(12.dp)
private val SideOutset = 8.dp
private const val PRESSED_ALPHA = 0.14f

/**
 * A setting that's on or off, as wide as the page. All of it is one switch, which a screen reader reads as [title],
 * [about] and [state], the word for on or off. A disabled one shows its state still.
 */
@Suppress("LongParameterList") // Texts and state come in as parameters.
@Composable
fun SwitchRow(
    title: String,
    about: String,
    state: String,
    on: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = Thyself.colors
    val look = switchLook(on, enabled)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .touchTarget()
            .then(if (focused) Modifier.focusRing(RowShape, colors[look.ring], sideOutset = SideOutset) else Modifier)
            .clip(RowShape)
            .then(if (pressed) Modifier.background(colors.ink.copy(alpha = PRESSED_ALPHA)) else Modifier)
            .focusAllowed()
            .toggleable(on, interaction, indication = null, enabled, Role.Switch, onChange)
            .semantics { stateDescription = state }
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            BasicText(title, style = Thyself.type.label.copy(color = colors.ink))
            BasicText(about, style = Thyself.type.small.copy(color = colors.quiet))
        }
        // The word is said already, as the state.
        Column(
            Modifier.clearAndSetSemantics {},
            Arrangement.spacedBy(4.dp),
            Alignment.CenterHorizontally,
        ) {
            Track(look, on)
            BasicText(state, style = Thyself.type.small.copy(color = colors[look.word]))
        }
    }
}

/** On is filled with its knob at the end, off only an outline with its knob at the start. */
@Composable
private fun Track(look: SwitchLook, on: Boolean) {
    val colors = Thyself.colors
    val fill = look.fill
    Box(
        Modifier
            .size(width = 44.dp, height = 24.dp)
            .then(if (fill != null) Modifier.background(colors[fill], CircleShape) else Modifier)
            .outline(CircleShape, colors[look.outline], 1.5.dp)
            .padding(5.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(14.dp).background(colors[look.knob], CircleShape))
    }
}
