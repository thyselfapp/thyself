package io.github.thyselfapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.thyselfapp.flow.Screen
import io.github.thyselfapp.flow.SessionFlow
import io.github.thyselfapp.flow.layout
import io.github.thyselfapp.screens.AskLayer
import io.github.thyselfapp.screens.StartScreen
import io.github.thyselfapp.screens.StepScreen
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.app_name
import io.github.thyselfapp.ui.TapShield
import io.github.thyselfapp.ui.ThyselfTheme
import io.github.thyselfapp.ui.latest
import org.jetbrains.compose.resources.stringResource

/** Handles the system's back gesture while [enabled]. On Android this is `androidx.activity.compose.BackHandler`. */
typealias BackHandler = @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit

/** The screens of a session, drawing what [flow] says and calling it. It holds nothing the user wrote itself. */
@Composable
fun App(flow: SessionFlow, backHandler: BackHandler) {
    val newest = flow.state.latest()
    val state = newest()
    LaunchedEffect(flow) { flow.load() }
    val writing = state.writing?.takeIf { state.screen == Screen.WRITING }
    // A question is answered no by Back wherever it's asked. Otherwise Back is the app's own only on a step.
    backHandler(writing != null || state.ask != null) {
        val now = newest()
        val w = now.writing
        val ask = now.ask
        when {
            ask != null -> flow.reply(ask, yes = false)
            now.screen != Screen.WRITING || w == null -> Unit
            w.listing.editing != null -> flow.cancelEdit(w.at)
            else -> flow.back(w.at)
        }
    }
    ThyselfTheme {
        Box {
            AskLayer(state.ask, flow) {
                when {
                    writing != null -> StepScreen(state, writing, flow, newest)
                    state.screen == Screen.START -> StartScreen(state, flow)
                }
            }
            TapShield(state.layout)
        }
    }
}

/** What the iOS app shows until it has a store to open. */
@Composable
fun AppPlaceholder() {
    ThyselfTheme {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            BasicText(stringResource(Res.string.app_name))
        }
    }
}
