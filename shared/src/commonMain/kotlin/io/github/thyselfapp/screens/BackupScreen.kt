package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.flow.BackupAt
import io.github.thyselfapp.flow.BackupFiles
import io.github.thyselfapp.flow.BackupFlow
import io.github.thyselfapp.flow.BackupPage
import io.github.thyselfapp.flow.BackupState
import io.github.thyselfapp.flow.BackupUnderway
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.back
import io.github.thyselfapp.shared.resources.backup_about
import io.github.thyselfapp.shared.resources.backup_save
import io.github.thyselfapp.shared.resources.backup_title
import io.github.thyselfapp.shared.resources.backup_working
import io.github.thyselfapp.shared.resources.restore_add
import io.github.thyselfapp.shared.resources.restore_start
import io.github.thyselfapp.shared.resources.try_again
import io.github.thyselfapp.ui.ActionButton
import io.github.thyselfapp.ui.ActionStyle
import io.github.thyselfapp.ui.MessageLine
import io.github.thyselfapp.ui.ScreenColumn
import io.github.thyselfapp.ui.Thyself
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The backup page that [state] is on. [hasSomething] is whether there can be a session to save. */
@Composable
internal fun BackupScreen(state: BackupState, flow: BackupFlow, files: BackupFiles, hasSomething: Boolean) {
    val at = state.at ?: return
    key(at) {
        when (at.page) {
            BackupPage.BACKUP -> FirstPage(state, at, flow, files, hasSomething)
            BackupPage.SAVING -> SavingPage(state, at, flow, files)
            BackupPage.OPENING -> OpeningPage(state, at, flow)
            BackupPage.RESTORING -> RestoringPage(state, at, flow)
        }
    }
}

@Composable
private fun FirstPage(state: BackupState, at: BackupAt, flow: BackupFlow, files: BackupFiles, hasSomething: Boolean) {
    BackupColumn(Res.string.backup_title, at, flow) {
        BackupMessageLine(state)
        Words(stringResource(Res.string.backup_about))
        ActionButton(
            stringResource(Res.string.backup_save),
            { flow.showSaving(at) },
            Modifier.padding(top = 24.dp),
            enabled = hasSomething && state.usable,
        )
        ActionButton(
            stringResource(Res.string.restore_start),
            { flow.restore(at, files) },
            Modifier.padding(top = 8.dp),
            ActionStyle.Quiet,
            enabled = state.usable,
        )
    }
}

@Composable
private fun RestoringPage(state: BackupState, at: BackupAt, flow: BackupFlow) {
    BackupColumn(Res.string.restore_start, at, flow) {
        state.numbers?.let { numbers ->
            val live = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            Column(live) { for (line in numbers.lines) Words(line.text()) }
        }
        BackupMessageLine(state) { state.message?.let { flow.tryAgain(at, it) } }
        if ((state.numbers?.fresh ?: 0) > 0) {
            ActionButton(
                stringResource(Res.string.restore_add),
                { flow.add(at) },
                Modifier.padding(top = 24.dp),
                enabled = state.canAdd,
            )
        }
    }
}

@Composable
internal fun BackupColumn(title: StringResource, at: BackupAt, flow: BackupFlow, content: @Composable () -> Unit) {
    ScreenColumn {
        ActionButton(stringResource(Res.string.back), { flow.back(at) }, style = ActionStyle.Quiet)
        PageTitle(stringResource(title))
        content()
    }
}

@Composable
internal fun Words(text: String, modifier: Modifier = Modifier) {
    BasicText(text, modifier.padding(top = 16.dp), Thyself.type.body.copy(color = Thyself.colors.ink))
}

/** The page's message, which brings itself into view. [onTryAgain] is for those that have that button. */
@Composable
internal fun BackupMessageLine(state: BackupState, onTryAgain: () -> Unit = {}) {
    val view = remember { BringIntoViewRequester() }
    val again = stringResource(Res.string.try_again).takeIf { state.message?.canTryAgain == true }
    val lines = state.messageLines.map { it.text() }
    if (lines.isNotEmpty()) {
        MessageLine(
            lines.joinToString(" "),
            Modifier.bringIntoViewRequester(view).padding(top = 16.dp),
            again,
            onTryAgain,
        )
    }
    LaunchedEffect(state.message) { if (state.message != null) view.bringIntoView() }
}

/** Under the button that began it, so that the button stays where it is. */
@Composable
internal fun Working(state: BackupState) {
    if (state.underway == BackupUnderway.ENCRYPTING || state.underway == BackupUnderway.DECRYPTING) {
        Words(
            stringResource(Res.string.backup_working),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}
