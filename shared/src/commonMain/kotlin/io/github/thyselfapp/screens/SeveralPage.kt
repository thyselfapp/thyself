package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.export.Days
import io.github.thyselfapp.export.ExportSink
import io.github.thyselfapp.export.longDate
import io.github.thyselfapp.flow.DaysChoice
import io.github.thyselfapp.flow.HistoryAt
import io.github.thyselfapp.flow.HistoryFlow
import io.github.thyselfapp.flow.HistoryState
import io.github.thyselfapp.flow.RangeEnd
import io.github.thyselfapp.flow.Span
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.copy
import io.github.thyselfapp.shared.resources.export_sessions_many
import io.github.thyselfapp.shared.resources.export_sessions_none
import io.github.thyselfapp.shared.resources.export_sessions_one
import io.github.thyselfapp.shared.resources.range_all
import io.github.thyselfapp.shared.resources.range_between
import io.github.thyselfapp.shared.resources.range_from
import io.github.thyselfapp.shared.resources.range_last30
import io.github.thyselfapp.shared.resources.range_last7
import io.github.thyselfapp.shared.resources.range_title
import io.github.thyselfapp.shared.resources.range_to
import io.github.thyselfapp.shared.resources.share
import io.github.thyselfapp.ui.ActionButton
import io.github.thyselfapp.ui.ActionStyle
import io.github.thyselfapp.ui.Chip
import io.github.thyselfapp.ui.ChipKind
import io.github.thyselfapp.ui.ListRow
import io.github.thyselfapp.ui.ScreenColumn
import io.github.thyselfapp.ui.ScreenList
import io.github.thyselfapp.ui.Thyself
import org.jetbrains.compose.resources.stringResource

private val Span.words
    get() = when (this) {
        Span.LAST_7 -> Res.string.range_last7
        Span.LAST_30 -> Res.string.range_last30
        Span.ALL -> Res.string.range_all
        Span.BETWEEN -> Res.string.range_between
    }

private val RangeEnd.words get() = if (this == RangeEnd.FROM) Res.string.range_from else Res.string.range_to

/** Choosing the days whose sessions to share or copy, or the dates to pick one end of them from. */
@Composable
internal fun SeveralPage(state: HistoryState, at: HistoryAt, flow: HistoryFlow, sink: ExportSink) {
    val choice = at.choice ?: return
    choice.picking?.let { end ->
        key(end) { DatesToPick(state, at, flow, end) }
        return
    }
    ScreenColumn {
        BackButton(at, flow)
        PageTitle(stringResource(Res.string.range_title))
        Spans(choice, at, flow)
        if (choice.span == Span.BETWEEN) Ends(choice, at, flow)
        BasicText(
            countOf(at.days),
            style = Thyself.type.body.copy(color = Thyself.colors.ink),
            modifier = Modifier.padding(top = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        MessageByButtons(state, at, flow)
        val some = at.days != null
        ActionButton(
            stringResource(Res.string.share),
            { flow.share(at, sink) },
            Modifier.padding(top = 24.dp),
            enabled = some,
        )
        ActionButton(
            stringResource(Res.string.copy),
            { flow.copy(at, sink) },
            Modifier.padding(top = 8.dp),
            ActionStyle.Quiet,
            enabled = some,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Spans(choice: DaysChoice, at: HistoryAt, flow: HistoryFlow) {
    FlowRow(
        Modifier.padding(top = 20.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (span in Span.entries) {
            Chip(
                stringResource(span.words),
                { flow.choose(at, span) },
                kind = ChipKind.OneOf,
                chosen = span == choice.span,
            )
        }
    }
}

@Composable
private fun Ends(choice: DaysChoice, at: HistoryAt, flow: HistoryFlow) {
    Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (end in RangeEnd.entries) {
            val date = if (end == RangeEnd.FROM) choice.from else choice.to
            Chip(stringResource(end.words), { flow.pick(at, end) }, mark = longDate(date))
        }
    }
}

/** How many sessions that is, those that can't be read too. */
@Composable
private fun countOf(days: Days?): String = when (val count = days?.let { it.readable + it.unreadable } ?: 0) {
    0 -> stringResource(Res.string.export_sessions_none)
    1 -> stringResource(Res.string.export_sessions_one)
    else -> stringResource(Res.string.export_sessions_many, count)
}

@Composable
private fun DatesToPick(state: HistoryState, at: HistoryAt, flow: HistoryFlow, end: RangeEnd) {
    val dates = remember(state.months) { state.dates }
    ScreenList(remember { LazyListState() }) {
        item("top") {
            BackButton(at, flow)
            PageTitle(stringResource(end.words), Modifier.padding(bottom = 12.dp))
        }
        items(dates.size, key = { dates[it].toString() }) { i ->
            ListRow(longDate(dates[i]), null, { flow.picked(at, dates[i]) })
        }
    }
}
