package io.github.thyselfapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.thyselfapp.export.ExportSink
import io.github.thyselfapp.flow.BackupFiles
import io.github.thyselfapp.flow.BackupState
import io.github.thyselfapp.flow.FlowState
import io.github.thyselfapp.flow.Flows
import io.github.thyselfapp.flow.HistoryState
import io.github.thyselfapp.flow.Screen
import io.github.thyselfapp.flow.SettingsState
import io.github.thyselfapp.flow.layout
import io.github.thyselfapp.screens.AskLayer
import io.github.thyselfapp.screens.BackupScreen
import io.github.thyselfapp.screens.HistoryScreen
import io.github.thyselfapp.screens.SettingsScreen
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

/**
 * The screens, drawing what [flows] say and calling them. It holds nothing the user wrote itself. [sink] belongs to the
 * activity, and goes along with a tap that sends something, as [files] does with one that needs a file.
 */
@Composable
fun App(flows: Flows, sink: ExportSink, files: BackupFiles, backHandler: BackHandler) {
    val flow = flows.session
    val history = flows.history
    val newest = flow.state.latest()
    val state = newest()
    val newestPast = history.state.latest()
    val past = newestPast()
    val newestBackup = flows.backup.state.latest()
    val backup = newestBackup()
    val newestSettings = flows.settings.state.latest()
    val settings = newestSettings()
    LaunchedEffect(flow) { flow.load() }
    val writing = state.writing?.takeIf { state.screen == Screen.WRITING }
    // A question is answered no by Back wherever it's asked. Otherwise Back is the app's own on a step and on
    // the pages of the history, the backup and the settings.
    val open = past.page != null || backup.page != null || settings.page != null
    backHandler(writing != null || state.ask != null || open) {
        val now = newest()
        val w = now.writing
        val ask = now.ask
        when {
            ask != null -> flow.reply(ask, yes = false)

            now.screen != Screen.WRITING || w == null ->
                newestPast().at?.let(history::back)
                    ?: newestBackup().at?.let(flows.backup::back)
                    ?: newestSettings().at?.let(flows.settings::back)

            w.listing.editing != null -> flow.cancelEdit(w.at)

            else -> flow.back(w.at)
        }
    }
    ThyselfTheme {
        Box {
            AskLayer(state.ask, flow) {
                if (writing != null) {
                    StepScreen(state, writing, flow, newest)
                } else {
                    Pages(flows, state, past, backup, settings, sink, files)
                }
            }
            TapShield(listOf(state.layout, past.layout, backup.layout, settings.layout))
        }
    }
}

/** The start screen, or the page that was opened from it. */
@Suppress("LongParameterList") // Texts and state come in as parameters.
@Composable
private fun Pages(
    flows: Flows,
    state: FlowState,
    past: HistoryState,
    backup: BackupState,
    settings: SettingsState,
    sink: ExportSink,
    files: BackupFiles,
) {
    when {
        past.page != null -> HistoryScreen(past, flows.history, sink, state.writing?.session)
        backup.page != null -> BackupScreen(backup, flows.backup, files, state.hasUnfinished || !past.hasNone)
        settings.page != null -> SettingsScreen(settings, flows.settings)
        state.screen == Screen.START -> StartScreen(state, flows, past.hasSessions)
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
