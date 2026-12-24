package io.github.thyselfapp.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private val PanelShape = RoundedCornerShape(20.dp)
private val PanelLine = 1.5.dp
private val InnerShape = RoundedCornerShape(20.dp - PanelLine)
private val ScrimColor = Color(0x99000000)

/**
 * Draws [content] and, while [open], a question over it in the same window (no dialog window, so
 * what's on screen never goes to another one). Tapping outside the box answers no, with [onNo].
 * While it's open the keyboard is closed, focus leaves what's behind, and what's behind has its
 * semantics cleared, so a screen reader and a keyboard can only reach the question.
 * The system's back gesture is the screen's to send to [onNo], and counts at once. A tap on either button or outside
 * counts only after the double-tap time, so the second tap of a double tap on what asked can't answer. For as long
 * after it closes, taps are dropped, so the second tap of a double tap on an answer can't reach what was behind.
 * [noText] is the main button.
 */
@Suppress("LongParameterList") // Texts and state come in as parameters.
@Composable
fun AskBox(
    open: Boolean,
    question: String,
    yesText: String,
    noText: String,
    onYes: () -> Unit,
    onNo: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    content: @Composable () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val doubleTap = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var guarded by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) {
            guarded = true
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        } else if (guarded) {
            delay(doubleTap)
            guarded = false
        }
    }
    Box(modifier.fillMaxSize()) {
        val behind = if (open) Modifier.focusProperties { canFocus = false }.clearAndSetSemantics {} else Modifier
        BlockFocus(open) { Box(behind) { content() } }
        if (open) {
            Overlay(question, detail, yesText, noText, onYes, onNo)
        } else if (guarded) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } })
        }
    }
}

@Suppress("LongParameterList") // the parts of AskBox that are drawn over the screen, passed on as they are.
@Composable
private fun Overlay(
    question: String,
    detail: String?,
    yesText: String,
    noText: String,
    onYes: () -> Unit,
    onNo: () -> Unit,
) {
    val colors = Thyself.colors
    val scroll = remember { ScrollState(0) }
    val no by rememberUpdatedState(onNo)
    val yes by rememberUpdatedState(onYes)
    // The second tap of a double tap on the button that asked isn't an answer, wherever it lands.
    val doubleTap = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(doubleTap)
        ready = true
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(ScrimColor)
            .pointerInput(Unit) {
                detectTapGestures { if (ready) no() }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                // The edge is the box's own fill and the surface is laid inside it. Clipping the surface and drawing a
                // line over it left a light fringe of the surface outside the line, at the corners.
                .background(colors.edge, PanelShape)
                .padding(PanelLine)
                .background(colors.surface, InnerShape)
                .pointerInput(Unit) { detectTapGestures { } }
                .semantics {
                    paneTitle = question
                    isTraversalGroup = true
                }.verticalScroll(scroll)
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp),
        ) {
            BasicText(question, style = Thyself.type.heading.copy(color = colors.ink))
            if (detail != null) {
                BasicText(
                    detail,
                    style = Thyself.type.body.copy(color = colors.quiet),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            ActionButton(noText, { if (ready) no() }, modifier = Modifier.fillMaxWidth().padding(top = 20.dp))
            ActionButton(
                yesText,
                { if (ready) yes() },
                modifier = Modifier.fillMaxWidth(),
                style = ActionStyle.Quiet,
                centred = true,
            )
        }
    }
}
