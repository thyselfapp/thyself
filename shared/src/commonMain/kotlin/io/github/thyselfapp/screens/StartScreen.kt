package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.export.longDate
import io.github.thyselfapp.flow.FlowState
import io.github.thyselfapp.flow.Flows
import io.github.thyselfapp.flow.SessionFlow
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.app_name
import io.github.thyselfapp.shared.resources.backup_title
import io.github.thyselfapp.shared.resources.draft_continue
import io.github.thyselfapp.shared.resources.draft_delete
import io.github.thyselfapp.shared.resources.draft_export
import io.github.thyselfapp.shared.resources.draft_started
import io.github.thyselfapp.shared.resources.history_title
import io.github.thyselfapp.shared.resources.how_it_works_1
import io.github.thyselfapp.shared.resources.how_it_works_2
import io.github.thyselfapp.shared.resources.how_it_works_3
import io.github.thyselfapp.shared.resources.settings_title
import io.github.thyselfapp.shared.resources.start_full
import io.github.thyselfapp.shared.resources.start_full_time
import io.github.thyselfapp.shared.resources.start_short
import io.github.thyselfapp.shared.resources.start_short_time
import io.github.thyselfapp.ui.ActionButton
import io.github.thyselfapp.ui.ActionStyle
import io.github.thyselfapp.ui.MessageLine
import io.github.thyselfapp.ui.ScreenColumn
import io.github.thyselfapp.ui.Thyself
import org.jetbrains.compose.resources.stringResource

/**
 * The start screen. Nothing is offered until it's known whether a session is held. With one held, only to continue
 * it, to delete it or to share it; otherwise a full and a short session. Once there's a finished one, a way to those.
 * Last the ways to a backup and to the settings, which are there without a database too.
 */
@Composable
internal fun StartScreen(state: FlowState, flows: Flows, hasSessions: Boolean) {
    val flow = flows.session
    val history = flows.history
    val colors = Thyself.colors
    val held = state.writing?.session
    ScreenColumn {
        Spacer(Modifier.height(32.dp))
        BasicText(
            stringResource(Res.string.app_name),
            style = Thyself.type.title.copy(color = colors.ink),
            modifier = Modifier.semantics { heading() },
        )
        state.message?.let { message ->
            val shown = messageShown(state, message, flow)
            MessageLine(shown.text, Modifier.padding(top = 24.dp), shown.actionText, shown.action)
        }
        Spacer(Modifier.height(24.dp))
        when {
            held != null -> Column {
                ActionButton(stringResource(Res.string.draft_continue), { flow.continueDraft(held.id) })
                BasicText(
                    stringResource(Res.string.draft_started, longDate(held.date)),
                    style = Thyself.type.small.copy(color = colors.quiet),
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                )
                ActionButton(
                    stringResource(Res.string.draft_delete),
                    { flow.deleteDraft(held.id) },
                    style = ActionStyle.Quiet,
                )
                if (state.canShare) {
                    ActionButton(
                        stringResource(Res.string.draft_export),
                        { history.showUnfinished(held.id) },
                        style = ActionStyle.Quiet,
                    )
                }
            }

            state.canStart -> Modes(flow)
        }
        // Not while something is under way: what's above it goes then, and it would move to where that was tapped.
        if (hasSessions && state.underway == null) {
            ActionButton(
                stringResource(Res.string.history_title),
                history::showList,
                Modifier.padding(top = 16.dp),
                ActionStyle.Quiet,
            )
        }
        // With no sessions too, because that's when someone restores.
        if (state.canBackUp) {
            ActionButton(stringResource(Res.string.backup_title), flows.backup::show, style = ActionStyle.Quiet)
        }
        if (state.canSet) {
            ActionButton(stringResource(Res.string.settings_title), flows.settings::show, style = ActionStyle.Quiet)
        }
        if (held == null && state.canStart) HowItWorks()
    }
}

@Composable
private fun Modes(flow: SessionFlow) {
    val colors = Thyself.colors
    val quiet = Thyself.type.small.copy(color = colors.quiet)
    ActionButton(stringResource(Res.string.start_full), { flow.start(Mode.FULL) })
    BasicText(stringResource(Res.string.start_full_time), style = quiet, modifier = Modifier.padding(top = 8.dp))
    Spacer(Modifier.height(16.dp))
    ActionButton(stringResource(Res.string.start_short), { flow.start(Mode.SHORT) }, style = ActionStyle.Quiet)
    BasicText(stringResource(Res.string.start_short_time), style = quiet)
}

@Composable
private fun HowItWorks() {
    Spacer(Modifier.height(32.dp))
    for (line in listOf(Res.string.how_it_works_1, Res.string.how_it_works_2, Res.string.how_it_works_3)) {
        BasicText(
            stringResource(line),
            style = Thyself.type.body.copy(color = Thyself.colors.quiet),
            modifier = Modifier.padding(bottom = 12.dp),
        )
    }
}
