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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

private val FieldShape = RoundedCornerShape(12.dp)
private const val WRITING_LINES = 5

/**
 * One line of writing, with the keyboard's action key doing [onAction]. The text is [value]; the
 * field keeps the cursor and the keyboard's composing text itself, so they survive the caller
 * handing back the same text. With [readOnly] the text can still be selected and copied.
 */
@Suppress("LongParameterList") // Texts and state come in as parameters.
@Composable
fun WordField(
    value: String,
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
    value: String,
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
    value: String,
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
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()

    // The field's own value is what holds the cursor and the composing text. It is kept only while this
    // is on screen, never in Android's saved state. When the caller's text differs from it, the caller wins
    // and the cursor goes to the end; when it's the same, nothing is touched.
    var own by remember { mutableStateOf(TextFieldValue(value)) }
    val shown = if (own.text == value) own else TextFieldValue(value, TextRange(value.length))

    Column(modifier) {
        BasicText(label, style = type.small.copy(color = colors.quiet), modifier = Modifier.padding(bottom = 6.dp))
        BasicTextField(
            value = shown,
            onValueChange = {
                own = it
                if (it.text != value) onValueChange(it.text)
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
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
                        readOnly -> colors.disabledEdge
                        focused -> colors.accent
                        else -> colors.edge
                    }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = TouchSize)
                        .outline(FieldShape, edge, if (focused && !readOnly) 2.dp else 1.5.dp)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) { inner() }
            },
        )
    }
}
