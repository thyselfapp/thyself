package io.github.thyselfapp.ui

import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * Asks the keyboard not to learn from what's typed in any field in [content]. It's a request: what the keyboard does
 * is up to it.
 */
@OptIn(ExperimentalComposeUiApi::class) // Compose has no option for this flag, and no other way to add it.
@Composable
fun AskKeyboardNotToLearn(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, next ->
            next.startInputMethod(
                PlatformTextInputMethodRequest { field ->
                    request.createInputConnection(field).also {
                        field.imeOptions = field.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    }
                },
            )
        },
        content = content,
    )
}
