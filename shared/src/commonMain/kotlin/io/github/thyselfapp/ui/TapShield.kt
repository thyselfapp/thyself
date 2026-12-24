package io.github.thyselfapp.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import kotlinx.coroutines.delay

/**
 * Laid over everything, it takes every touch for the double-tap time after [layout] changes. So the second tap of a
 * double tap never presses what the first one put under the finger. [layout] is what is there to be tapped, in any
 * form that can be compared.
 */
@Composable
fun TapShield(layout: Any?) {
    val doubleTap = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var before by remember { mutableStateOf(layout) }
    var up by remember { mutableStateOf(false) }
    // Set as it's drawn, not in an effect, so there's no frame without it.
    if (before != layout) {
        before = layout
        up = true
    }
    LaunchedEffect(layout) {
        delay(doubleTap)
        up = false
    }
    if (up) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } })
}
