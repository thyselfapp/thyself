package io.github.thyselfapp.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

private val FieldShape = RoundedCornerShape(12.dp)
private const val WRITING_LINES = 5

/**
 * One line of writing, with the keyboard's action key doing [onAction]. The text is [value],
 * which must always give the newest text, also right after [onValueChange] (see [latest]). The field
 * keeps the cursor and the keyboard's composing text itself. With [readOnly] the text can still be selected and copied.
 */
@Suppress("LongParameterList") // Texts and state come in as parameters.
@Composable
fun WordField(
    value: () -> String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onAction: () -> Unit = {},
) {
    TextEntry(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        readOnly = readOnly,
        singleLine = true,
        minLines = 1,
        imeAction = imeAction,
        onAction = onAction,
    )
}

/**
 * Several lines of writing: [minLines] tall to begin with, growing as it's written. The same as
 * [WordField] otherwise.
 */
@Suppress("LongParameterList") // Texts and state come in as parameters.
@Composable
fun WritingField(
    value: () -> String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    minLines: Int = WRITING_LINES,
) {
    TextEntry(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier,
        readOnly = readOnly,
        singleLine = false,
        minLines = minLines,
        imeAction = ImeAction.Default,
        onAction = {},
    )
}

@Suppress("LongParameterList") // what WordField and WritingField share, passed on as they are.
@Composable
private fun TextEntry(
    value: () -> String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier,
    readOnly: Boolean,
    singleLine: Boolean,
    minLines: Int,
    imeAction: ImeAction,
    onAction: () -> Unit,
) {
    val colors = Thyself.colors
    val type = Thyself.type
    val focusManager = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()

    // Kept in memory only, never in Android's saved state.
    // A field drawn again with text already in it, as after turning the phone, starts with the cursor at the end.
    var own by remember { mutableStateOf(fieldValue(TextFieldValue(), value())) }
    val shown = fieldValue(own, value())
    // What the caller overruled is forgotten, with its cursor and its composing text. Otherwise it would come
    // back with the same text later, and the same refused key typed twice wouldn't be drawn again.
    SideEffect { own = shown }

    // The label is drawn inside the field's own decoration, so it is part of the field's node for a screen reader: one
    // stop, with the label as a child of it, and the text typed is still the node's text. A content description on the
    // field would sit on a node of its own beside it, and Android advises against one on an editable field, where it
    // can stand in for what was typed.
    BasicTextField(
        value = shown,
        onValueChange = {
            val edit = fieldEdit(own, it, value())
            own = edit.own
            edit.report?.let(onValueChange)
        },
        // Autofill services are offered nothing, so the text menu doesn't offer them either: asked for from there,
        // Android gives a service the field, whatever the window says.
        modifier = modifier.fillMaxWidth().filterTextContextMenuComponents {
            it.key != TextContextMenuKeys.AutofillKey
        }.focusAllowed().onPreviewKeyEvent { event ->
            // A field of several lines would take Tab as a tab character, and a keyboard could never leave it.
            val tab = !singleLine && event.key == Key.Tab && !event.isCtrlPressed && !event.isAltPressed &&
                !event.isMetaPressed
            if (tab && event.type == KeyEventType.KeyDown) {
                focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
            }
            tab
        },
        readOnly = readOnly,
        textStyle = type.body.copy(color = colors.ink),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onAction() }),
        singleLine = singleLine,
        minLines = minLines,
        interactionSource = interaction,
        cursorBrush = SolidColor(colors.accent),
        decorationBox = { inner ->
            val edge =
                when {
                    focused -> colors.accent
                    readOnly -> colors.disabledEdge
                    else -> colors.edge
                }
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
    )
}
