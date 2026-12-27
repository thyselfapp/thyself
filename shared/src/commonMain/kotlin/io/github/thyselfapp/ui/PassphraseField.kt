package io.github.thyselfapp.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

private val FieldShape = RoundedCornerShape(12.dp)

/** What's typed in one [PassphraseField], and the only place it's kept. Never in saved state: `remember` it. */
@Stable
class PassphraseText {
    internal val state = TextFieldState()

    /** Whether its field has the focus. */
    internal var focused = false

    val text get() = state.text.toString()

    override fun toString() = "PassphraseText"
}

/**
 * One line for a passphrase, with the keyboard Android has for them. Compose's own field for secrets refuses to cut,
 * copy or drag out what's in it, [shown] or not, and the menu here has only what brings something in.
 */
@Suppress("LongParameterList") // Texts and state come in as parameters.
@Composable
fun PassphraseField(
    value: PassphraseText,
    label: String,
    shown: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
    onAction: (() -> Unit)? = null,
) {
    val colors = Thyself.colors
    val type = Thyself.type
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    SideEffect { value.focused = focused }
    val edge = when {
        focused -> colors.accent
        enabled -> colors.edge
        else -> colors.disabledEdge
    }
    BasicSecureTextField(
        state = value.state,
        modifier = modifier.fillMaxWidth().filterTextContextMenuComponents {
            it.key == TextContextMenuKeys.PasteKey || it.key == TextContextMenuKeys.SelectAllKey
        }.focusAllowed(),
        enabled = enabled,
        textStyle = type.body.copy(color = colors.ink),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = imeAction,
        ),
        onKeyboardAction = { default -> onAction?.invoke() ?: default() },
        interactionSource = interaction,
        cursorBrush = SolidColor(colors.accent),
        decorator = { inner ->
            Column {
                BasicText(
                    label,
                    style = type.small.copy(color = colors.quiet),
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = TouchSize)
                        .outline(FieldShape, edge, if (focused) 2.5.dp else 1.5.dp)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) { inner() }
            }
        },
        // Hidden, whether the last character shows for a moment is the phone's own setting.
        textObfuscationMode = if (shown) TextObfuscationMode.Visible else TextObfuscationMode.System,
    )
}
