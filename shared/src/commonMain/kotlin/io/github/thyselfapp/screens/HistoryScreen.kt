package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.export.ExportSink
import io.github.thyselfapp.export.clock
import io.github.thyselfapp.export.longDate
import io.github.thyselfapp.export.monthOf
import io.github.thyselfapp.flow.HistoryAt
import io.github.thyselfapp.flow.HistoryFlow
import io.github.thyselfapp.flow.HistoryMessage
import io.github.thyselfapp.flow.HistoryPage
import io.github.thyselfapp.flow.HistoryState
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.back
import io.github.thyselfapp.shared.resources.cancel
import io.github.thyselfapp.shared.resources.draft_delete_ask
import io.github.thyselfapp.shared.resources.history_title
import io.github.thyselfapp.shared.resources.left_out_ask_many
import io.github.thyselfapp.shared.resources.left_out_ask_one
import io.github.thyselfapp.shared.resources.left_out_yes
import io.github.thyselfapp.shared.resources.range_title
import io.github.thyselfapp.shared.resources.session_delete
import io.github.thyselfapp.shared.resources.start_full
import io.github.thyselfapp.shared.resources.start_short
import io.github.thyselfapp.shared.resources.unreadable_mark
import io.github.thyselfapp.storage.HistoryEntry
import io.github.thyselfapp.ui.ActionButton
import io.github.thyselfapp.ui.ActionStyle
import io.github.thyselfapp.ui.AskBox
import io.github.thyselfapp.ui.ListRow
import io.github.thyselfapp.ui.MessageLine
import io.github.thyselfapp.ui.ScreenList
import io.github.thyselfapp.ui.Thyself
import org.jetbrains.compose.resources.stringResource

/**
 * The history page that [state] is on, and its question over it. [sink] goes along with a tap on Share or Copy. [held]
 * is the unfinished session, as SessionFlow has it.
 */
@Composable
internal fun HistoryScreen(state: HistoryState, flow: HistoryFlow, sink: ExportSink, held: Session?) {
    val at = state.at ?: return
    // Kept while a session is read, so that Back leads to the same place in the list.
    val place = remember { Place() }
    HistoryAsk(state, at, flow, sink) {
        when (at.page) {
            HistoryPage.LIST -> SessionList(state, at, flow, place)
            HistoryPage.READING -> key(at.sessionId) { ReadingPage(state, at, flow, sink, state.session) }
            HistoryPage.SEVERAL -> SeveralPage(state, at, flow, sink)
            HistoryPage.UNFINISHED -> ReadingPage(state, at, flow, sink, held?.takeIf { it.id == at.sessionId })
        }
    }
}

@Composable
private fun HistoryAsk(
    state: HistoryState,
    at: HistoryAt,
    flow: HistoryFlow,
    sink: ExportSink,
    content: @Composable () -> Unit,
) {
    val leaveOut = state.leaveOut
    val (question, detail) = splitAsk(
        when (leaveOut?.count) {
            null -> stringResource(Res.string.draft_delete_ask)
            1 -> stringResource(Res.string.left_out_ask_one)
            else -> stringResource(Res.string.left_out_ask_many, leaveOut.count)
        },
    )
    val reply = { yes: Boolean ->
        if (leaveOut == null) flow.reply(at, yes) else flow.leaveOut(at, leaveOut, yes, sink)
    }
    AskBox(
        open = state.askDelete || leaveOut != null,
        question = question,
        detail = detail,
        yesText = stringResource(if (leaveOut == null) Res.string.session_delete else Res.string.left_out_yes),
        noText = stringResource(Res.string.cancel),
        onYes = { reply(true) },
        onNo = { reply(false) },
        content = content,
    )
}

/** Back, at the top: the way on from these pages is down, and they can be long. */
@Composable
internal fun BackButton(at: HistoryAt, flow: HistoryFlow) {
    ActionButton(stringResource(Res.string.back), { flow.back(at) }, style = ActionStyle.Quiet)
}

@Composable
internal fun PageTitle(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text,
        style = Thyself.type.title.copy(color = Thyself.colors.ink),
        modifier = modifier.padding(top = 16.dp).semantics { heading() },
    )
}

@Composable
internal fun HistoryMessageLine(state: HistoryState, at: HistoryAt, flow: HistoryFlow, modifier: Modifier = Modifier) {
    state.message?.let { message ->
        val shown = historyMessageShown(at, message, flow)
        MessageLine(
            shown.text,
            modifier.padding(top = 16.dp),
            shown.actionText,
            shown.action,
        )
    }
}

/** The message of a page with buttons below it. It can be above what's in view, so it brings itself there. */
@Composable
internal fun MessageByButtons(state: HistoryState, at: HistoryAt, flow: HistoryFlow) {
    val view = remember { BringIntoViewRequester() }
    HistoryMessageLine(state, at, flow, Modifier.bringIntoViewRequester(view))
    LaunchedEffect(state.message) { if (state.message != null) view.bringIntoView() }
}

/** Where the list is, and the message it was last taken to its top for. */
private class Place {
    val list = LazyListState()
    var told: HistoryMessage? = null
}

@Composable
private fun SessionList(state: HistoryState, at: HistoryAt, flow: HistoryFlow, place: Place) {
    // Its message is at the top, and says what happened to a session that can have been far down. One that stays, as
    // for a damaged file, takes the list there once, and not each time Back leads here.
    LaunchedEffect(state.message, state.notice) {
        val message = state.message
        val new = message != null && (message != place.told || state.notice != null)
        place.told = message
        if (new) place.list.scrollToItem(0)
    }
    ScreenList(place.list) {
        item("top") {
            BackButton(at, flow)
            PageTitle(stringResource(Res.string.history_title))
            HistoryMessageLine(state, at, flow)
            if (state.hasSessions) {
                ActionButton(
                    stringResource(Res.string.range_title),
                    { flow.showSeveral(at) },
                    Modifier.padding(top = 8.dp),
                    ActionStyle.Quiet,
                )
            }
        }
        for (month in state.months.orEmpty()) {
            item("${month.year}-${month.month}") {
                BasicText(
                    monthOf(month.year, month.month),
                    style = Thyself.type.heading.copy(color = Thyself.colors.ink),
                    modifier = Modifier.padding(top = 28.dp, bottom = 4.dp).semantics { heading() },
                )
            }
            items(month.rows.size, key = { month.rows[it].id }) { i ->
                val entry = month.rows[i]
                ListRow(longDate(entry.date), detailOf(entry), { flow.open(at, entry.id) })
            }
        }
    }
}

@Composable
private fun detailOf(entry: HistoryEntry) = when (entry) {
    is HistoryEntry.Unreadable -> stringResource(Res.string.unreadable_mark)

    is HistoryEntry.Finished -> {
        val mode = if (entry.mode == Mode.FULL) Res.string.start_full else Res.string.start_short
        "${entry.time.clock()}  ·  ${stringResource(mode)}"
    }
}
