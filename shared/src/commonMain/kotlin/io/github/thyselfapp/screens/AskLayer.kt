package io.github.thyselfapp.screens

import androidx.compose.runtime.Composable
import io.github.thyselfapp.flow.Ask
import io.github.thyselfapp.flow.SessionFlow
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.cancel
import io.github.thyselfapp.ui.AskBox
import org.jetbrains.compose.resources.stringResource

/** Draws [content] and, while there's a question, the question over it. */
@Composable
internal fun AskLayer(ask: Ask?, flow: SessionFlow, content: @Composable () -> Unit) {
    val shown = askShown(ask)
    AskBox(
        open = ask != null,
        question = shown?.question.orEmpty(),
        detail = shown?.detail,
        yesText = shown?.yesText.orEmpty(),
        noText = stringResource(Res.string.cancel),
        onYes = { ask?.let { flow.reply(it, yes = true) } },
        onNo = { ask?.let { flow.reply(it, yes = false) } },
        content = content,
    )
}
