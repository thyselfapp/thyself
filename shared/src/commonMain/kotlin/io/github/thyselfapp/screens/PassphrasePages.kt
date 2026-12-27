package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.flow.BackupAt
import io.github.thyselfapp.flow.BackupFiles
import io.github.thyselfapp.flow.BackupFlow
import io.github.thyselfapp.flow.BackupState
import io.github.thyselfapp.flow.PassphraseProblem
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.backup_choose
import io.github.thyselfapp.shared.resources.backup_lost
import io.github.thyselfapp.shared.resources.backup_save
import io.github.thyselfapp.shared.resources.backup_words
import io.github.thyselfapp.shared.resources.cancel
import io.github.thyselfapp.shared.resources.left_out_ask_many
import io.github.thyselfapp.shared.resources.left_out_ask_one
import io.github.thyselfapp.shared.resources.left_out_yes
import io.github.thyselfapp.shared.resources.passphrase
import io.github.thyselfapp.shared.resources.passphrase_again
import io.github.thyselfapp.shared.resources.passphrase_hide
import io.github.thyselfapp.shared.resources.passphrase_show
import io.github.thyselfapp.shared.resources.restore_open
import io.github.thyselfapp.shared.resources.restore_start
import io.github.thyselfapp.shared.resources.try_again
import io.github.thyselfapp.ui.ActionButton
import io.github.thyselfapp.ui.ActionStyle
import io.github.thyselfapp.ui.AskBox
import io.github.thyselfapp.ui.MessageLine
import io.github.thyselfapp.ui.PassphraseField
import io.github.thyselfapp.ui.PassphraseText
import io.github.thyselfapp.ui.Thyself
import org.jetbrains.compose.resources.stringResource

/** The two fields for a new passphrase. */
private class NewPassphrase {
    val first = PassphraseText()
    val second = PassphraseText()
}

/** The passphrase for a new backup, typed twice, and the question about sessions that can't be read over it. */
@Composable
internal fun SavingPage(state: BackupState, at: BackupAt, flow: BackupFlow, files: BackupFiles) {
    // New and empty after the phone was turned, and each time the flow says so.
    val typed = remember(state.emptied) { NewPassphrase() }
    LaunchedEffect(typed) {
        flow.fieldsGone(at)
        var before = ""
        snapshotFlow { typed.first.text to typed.second.text }.collect { (first, second) ->
            if (first == before) flow.repeatTyped(at, first, second) else flow.passphraseTyped(at, first, second)
            before = first
        }
    }
    val save = { flow.save(at, typed.first.text, typed.second.text, files) }
    LeaveOutAsk(
        state.leaveOut,
        onYes = { flow.leaveOut(at, it, typed.first.text, typed.second.text, files) },
        onNo = { flow.back(at) },
    ) {
        BackupColumn(Res.string.backup_save, at, flow) {
            Words(stringResource(Res.string.backup_lost))
            Words(stringResource(Res.string.backup_words))
            var shown by remember { mutableStateOf(false) }
            val field = Modifier.padding(top = 20.dp)
            val enabled = state.underway == null
            PassphraseField(
                typed.first,
                stringResource(Res.string.passphrase),
                shown,
                field,
                enabled,
                ImeAction.Next,
            )
            PassphraseField(typed.second, stringResource(Res.string.passphrase_again), shown, field, enabled)
            ShowButton(shown, typeable = { typed.first.focused || typed.second.focused }) { shown = !shown }
            state.problem?.let { problem ->
                Problem(problem) { flow.checkAgain(at, typed.first.text, typed.second.text) }
            }
            BackupMessageLine(state, save)
            ActionButton(
                stringResource(Res.string.backup_choose),
                save,
                Modifier.padding(top = 24.dp),
                enabled = state.canSave,
            )
            Working(state)
        }
    }
}

@Composable
private fun LeaveOutAsk(count: Int?, onYes: (Int) -> Unit, onNo: () -> Unit, content: @Composable () -> Unit) {
    val (question, detail) = splitAsk(
        if (count == 1) {
            stringResource(Res.string.left_out_ask_one)
        } else {
            stringResource(Res.string.left_out_ask_many, count ?: 0)
        },
    )
    AskBox(
        open = count != null,
        question = question,
        detail = detail,
        yesText = stringResource(Res.string.left_out_yes),
        noText = stringResource(Res.string.cancel),
        onYes = { count?.let(onYes) },
        onNo = onNo,
        content = content,
    )
}

/** The passphrase of the file picked. */
@Composable
internal fun OpeningPage(state: BackupState, at: BackupAt, flow: BackupFlow) {
    val typed = remember(state.emptied) { PassphraseText() }
    var shown by remember { mutableStateOf(false) }
    val enabled = state.usable && typed.text.isNotEmpty()
    val open = { if (enabled) flow.open(at, typed.text) }
    BackupColumn(Res.string.restore_start, at, flow) {
        PassphraseField(
            typed,
            stringResource(Res.string.passphrase),
            shown,
            Modifier.padding(top = 20.dp),
            state.underway == null,
            ImeAction.Go,
            open,
        )
        ShowButton(shown, typeable = { typed.focused }) { shown = !shown }
        BackupMessageLine(state)
        ActionButton(stringResource(Res.string.restore_open), open, Modifier.padding(top = 24.dp), enabled = enabled)
        Working(state)
    }
}

/**
 * A field that's focused, which [typeable] says, opens the keyboard again when it's shown or hidden. So if that was
 * closed, the field lets go first.
 */
@Composable
private fun ShowButton(shown: Boolean, typeable: () -> Boolean, onClick: () -> Unit) {
    val words = if (shown) Res.string.passphrase_hide else Res.string.passphrase_show
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime
    val click = {
        if (typeable() && keyboard.getBottom(density) == 0) focus.clearFocus()
        onClick()
    }
    ActionButton(stringResource(words), click, Modifier.padding(top = 4.dp), ActionStyle.Quiet)
}

/** What's still wrong. That it's being checked isn't announced, or a screen reader would say so at every key. */
@Composable
private fun Problem(problem: PassphraseProblem, onTryAgain: () -> Unit) {
    val words = stringResource(problem.words)
    if (problem == PassphraseProblem.UNCHECKED) {
        MessageLine(words, Modifier.padding(top = 12.dp), stringResource(Res.string.try_again), onTryAgain)
        return
    }
    val live = problem != PassphraseProblem.CHECKING
    BasicText(
        words,
        style = Thyself.type.body.copy(color = Thyself.colors.ink),
        modifier = Modifier.padding(top = 12.dp).semantics { if (live) liveRegion = LiveRegionMode.Polite },
    )
}
