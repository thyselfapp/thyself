package io.github.thyselfapp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.flow.StateFlow

/**
 * What a field shows. [own] is what the keyboard last made of it, with the cursor and the text being
 * composed, and it's kept for as long as it says the same as [callerText]. Otherwise the caller wins:
 * it cleared the field, put another text in it, or refused what was typed.
 *
 * This is only right if [callerText] is never out of date, so fields ask for it when they're drawn
 * instead of being handed it. See [latest].
 */
internal fun fieldValue(own: TextFieldValue, callerText: String): TextFieldValue =
    if (own.text == callerText) own else TextFieldValue(callerText, TextRange(callerText.length))

/**
 * Gives the value of this flow at the moment it's called, and draws whoever calls it again when the
 * value changes. `collectAsState` alone can be a frame or more behind what was just typed, and a field
 * drawn with the older text would lose letters.
 */
@Composable
fun <T> StateFlow<T>.latest(): () -> T {
    val seen = collectAsState()
    return {
        seen.value // Read so that a change draws the caller again. What it says may be old.
        value
    }
}
