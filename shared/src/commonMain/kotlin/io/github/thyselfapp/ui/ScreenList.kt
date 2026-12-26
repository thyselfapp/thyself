package io.github.thyselfapp.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * [ScreenColumn] for a page that can be thousands of rows long: it only makes what's in view. [state] is the caller's,
 * so that the place in the list can outlast the page. Make it with `remember`, not to be in Android's saved state.
 */
@Composable
fun ScreenList(state: LazyListState, content: LazyListScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        // The list is as wide as the window and its rows aren't, so a swipe beside them scrolls it too.
        val beside = maxOf((maxWidth - MaxWidth) / 2, 0.dp)
        LazyColumn(
            Modifier.fillMaxSize(),
            state,
            contentPadding = PaddingValues(horizontal = beside + PagePadding, vertical = PagePadding),
            content = content,
        )
    }
}
