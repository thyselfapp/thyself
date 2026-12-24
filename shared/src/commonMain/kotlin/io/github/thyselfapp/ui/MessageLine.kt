package io.github.thyselfapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private val MessageShape = RoundedCornerShape(12.dp)

/**
 * A short message and, if it has [actionText], a quiet button that does [onAction]. A screen reader
 * announces the text when it appears or changes, without cutting off what it's saying.
 */
@Composable
fun MessageLine(
    text: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: () -> Unit = {},
    actionLabel: String? = null,
) {
    val colors = Thyself.colors
    val padding =
        PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            // A button brings its own space below.
            bottom = if (actionText == null) 12.dp else 0.dp,
        )
    Column(modifier.fillMaxWidth().background(colors.message, MessageShape).padding(padding)) {
        BasicText(
            text,
            style = Thyself.type.body.copy(color = colors.ink),
            modifier = Modifier.padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (actionText != null) {
            ActionButton(actionText, onAction, style = ActionStyle.Quiet, label = actionLabel)
        }
    }
}
