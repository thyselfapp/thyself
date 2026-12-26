package io.github.thyselfapp.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * [ScreenColumn] for a page that can be thousands of rows long: it only makes what's in view. [state] is the caller's,
 * so that the place in the list can outlast the page. Make it with `remember`, not to be in Android's saved state.
 */
@Composable
fun ScreenList(state: LazyListState, content: LazyListScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            Modifier.widthIn(max = MaxWidth).fillMaxWidth(),
            state,
            contentPadding = PaddingValues(PagePadding),
            content = content,
        )
    }
}
