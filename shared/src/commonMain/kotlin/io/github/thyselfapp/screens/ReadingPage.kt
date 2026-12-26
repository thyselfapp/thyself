package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.export.ExportSink
import io.github.thyselfapp.export.clock
import io.github.thyselfapp.export.longDate
import io.github.thyselfapp.export.orderedAnswers
import io.github.thyselfapp.flow.HistoryAt
import io.github.thyselfapp.flow.HistoryFlow
import io.github.thyselfapp.flow.HistoryPage
import io.github.thyselfapp.flow.HistoryState
import io.github.thyselfapp.session.Fragment
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.hasWriting
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.copy
import io.github.thyselfapp.shared.resources.export_comes_to
import io.github.thyselfapp.shared.resources.export_not_finished
import io.github.thyselfapp.shared.resources.export_started_full
import io.github.thyselfapp.shared.resources.export_started_short
import io.github.thyselfapp.shared.resources.left_out
import io.github.thyselfapp.shared.resources.session_delete
import io.github.thyselfapp.shared.resources.share
import io.github.thyselfapp.ui.ActionButton
import io.github.thyselfapp.ui.ActionStyle
import io.github.thyselfapp.ui.ScreenColumn
import io.github.thyselfapp.ui.Thyself
import org.jetbrains.compose.resources.stringResource

/**
 * One [session] to read, share, copy or delete. Its date is there before it's been read. The unfinished one has no
 * Delete, because the start screen does.
 */
@Composable
internal fun ReadingPage(state: HistoryState, at: HistoryAt, flow: HistoryFlow, sink: ExportSink, session: Session?) {
    ScreenColumn {
        BackButton(at, flow)
        val date = session?.date ?: state.entries.firstOrNull { it.id == at.sessionId }?.date
        date?.let { PageTitle(longDate(it)) }
        session?.let { SessionText(it) }
        // By the buttons, where a tap on one of them can be seen to have failed.
        MessageByButtons(state, at, flow)
        if (session != null) {
            ActionButton(stringResource(Res.string.share), { flow.share(at, sink) }, Modifier.padding(top = 32.dp))
            ActionButton(
                stringResource(Res.string.copy),
                { flow.copy(at, sink) },
                Modifier.padding(top = 8.dp),
                ActionStyle.Quiet,
            )
            if (at.page == HistoryPage.READING) {
                ActionButton(
                    stringResource(Res.string.session_delete),
                    { flow.delete(at) },
                    style = ActionStyle.Quiet,
                )
            }
        }
    }
}

/** What was written, as it's stored: the questions and prompts too, whatever this version of the app says now. */
@Composable
internal fun SessionText(session: Session) {
    val type = Thyself.type
    val started = if (session.mode == Mode.FULL) Res.string.export_started_full else Res.string.export_started_short
    Words(stringResource(started, session.time.clock()), type.small, top = 8.dp, quiet = true)
    if (session.finishedAt == null) {
        Words(stringResource(Res.string.export_not_finished), type.small, top = 4.dp, quiet = true)
    }
    for (notes in session.notes.sortedBy { it.question }) {
        Words(notes.text, type.heading, top = 32.dp, heading = true)
        for (fragment in notes.fragments) FragmentText(fragment)
    }
}

@Composable
private fun FragmentText(fragment: Fragment) {
    val type = Thyself.type
    Words(fragment.text, type.label, top = 16.dp, heading = true)
    if (!fragment.hasWriting()) return
    if (!fragment.chosen) Words(stringResource(Res.string.left_out), type.small, top = 4.dp, quiet = true)
    for (answer in orderedAnswers(fragment)) {
        Words(answer.promptText, type.small, top = 12.dp, quiet = true)
        Words(answer.text, type.body, top = 2.dp)
    }
    if (fragment.comesTo.isNotBlank()) {
        Words(stringResource(Res.string.export_comes_to), type.small, top = 12.dp, quiet = true)
        Words(fragment.comesTo, type.body, top = 2.dp)
    }
}

@Composable
private fun Words(text: String, style: TextStyle, top: Dp, quiet: Boolean = false, heading: Boolean = false) {
    val colors = Thyself.colors
    BasicText(
        text,
        style = style.copy(color = if (quiet) colors.quiet else colors.ink),
        modifier = Modifier.padding(top = top).then(if (heading) Modifier.semantics { heading() } else Modifier),
    )
}
