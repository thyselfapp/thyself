package io.github.thyselfapp.screens

import androidx.compose.runtime.Composable
import io.github.thyselfapp.flow.Ask
import io.github.thyselfapp.flow.FlowState
import io.github.thyselfapp.flow.Message
import io.github.thyselfapp.flow.SessionFlow
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.cannot_delete
import io.github.thyselfapp.shared.resources.cannot_finish
import io.github.thyselfapp.shared.resources.cannot_open
import io.github.thyselfapp.shared.resources.cannot_start
import io.github.thyselfapp.shared.resources.damaged
import io.github.thyselfapp.shared.resources.damaged_ask
import io.github.thyselfapp.shared.resources.damaged_ask_open
import io.github.thyselfapp.shared.resources.damaged_new
import io.github.thyselfapp.shared.resources.damaged_open
import io.github.thyselfapp.shared.resources.draft_delete
import io.github.thyselfapp.shared.resources.draft_delete_ask
import io.github.thyselfapp.shared.resources.draft_unreadable
import io.github.thyselfapp.shared.resources.finish
import io.github.thyselfapp.shared.resources.finish_ask
import io.github.thyselfapp.shared.resources.finished
import io.github.thyselfapp.shared.resources.fragment_remove
import io.github.thyselfapp.shared.resources.fragment_remove_ask
import io.github.thyselfapp.shared.resources.hints_anxious
import io.github.thyselfapp.shared.resources.hints_excited
import io.github.thyselfapp.shared.resources.hints_upset
import io.github.thyselfapp.shared.resources.newer
import io.github.thyselfapp.shared.resources.not_saved
import io.github.thyselfapp.shared.resources.not_saved_full
import io.github.thyselfapp.shared.resources.try_again
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** The one message to show, with the button it has (if any) and what the button does. */
internal class MessageShown(val text: String, val actionText: String?, val action: () -> Unit)

/** The words and the button of [message], as the table in the spec has them. */
@Composable
internal fun messageShown(state: FlowState, message: Message, flow: SessionFlow): MessageShown {
    val tryAgain = stringResource(Res.string.try_again)
    val newFile = stringResource(Res.string.damaged_new)
    val delete = stringResource(Res.string.draft_delete)
    val heldId = state.writing?.session?.id
    val again = { flow.tryAgain(message) }
    return when (message) {
        Message.DAMAGED_OPEN ->
            MessageShown(stringResource(Res.string.damaged_open), newFile) { flow.startNewFile(heldId) }

        Message.DAMAGED -> MessageShown(stringResource(Res.string.damaged), newFile) { flow.startNewFile(heldId) }

        Message.NEWER -> MessageShown(stringResource(Res.string.newer), null) {}

        Message.NOT_SAVED_FULL -> MessageShown(stringResource(Res.string.not_saved_full), tryAgain, again)

        Message.NOT_SAVED -> MessageShown(stringResource(Res.string.not_saved), tryAgain, again)

        Message.CANNOT_FINISH -> MessageShown(stringResource(Res.string.cannot_finish), tryAgain, again)

        Message.CANNOT_DELETE -> MessageShown(stringResource(Res.string.cannot_delete), tryAgain, again)

        Message.CANNOT_START -> MessageShown(stringResource(Res.string.cannot_start), tryAgain, again)

        Message.DRAFT_UNREADABLE ->
            MessageShown(stringResource(Res.string.draft_unreadable), delete) {
                state.unreadableDraft?.let { flow.deleteDraft(it) }
            }

        Message.CANNOT_OPEN -> MessageShown(stringResource(Res.string.cannot_open), tryAgain, again)

        Message.FINISHED -> MessageShown(stringResource(Res.string.finished), null) {}
    }
}

/** A question to answer: its first sentence, what follows it (if any), and the words of the yes button. */
internal class AskShown(val question: String, val detail: String?, val yesText: String)

/** The first sentence is the question, and the rest is said under it. The text itself is the spec's, unchanged. */
internal fun splitAsk(text: String): Pair<String, String?> {
    val end = Regex("""[.?!]\s""").find(text) ?: return text to null
    return text.substring(0, end.range.first + 1) to text.substring(end.range.last + 1).trim().ifEmpty { null }
}

@Composable
internal fun askShown(ask: Ask?): AskShown? {
    val (text, yes) = when (ask) {
        null -> return null

        is Ask.RemoveFragment ->
            stringResource(Res.string.fragment_remove_ask) to stringResource(Res.string.fragment_remove)

        is Ask.FinishSession -> stringResource(Res.string.finish_ask) to stringResource(Res.string.finish)

        is Ask.DeleteDraft -> stringResource(Res.string.draft_delete_ask) to stringResource(Res.string.draft_delete)

        is Ask.NewFile -> stringResource(
            if (ask.carries) Res.string.damaged_ask_open else Res.string.damaged_ask,
        ) to stringResource(Res.string.damaged_new)
    }
    val (question, detail) = splitAsk(text)
    return AskShown(question, detail, yes)
}

/** All the hints of a question, on one line. A dot stays with the hint before it when the line breaks. */
@Composable
internal fun hintsLine(question: Question): String {
    val hints = stringArrayResource(
        when (question) {
            Question.ANXIOUS -> Res.array.hints_anxious
            Question.UPSET -> Res.array.hints_upset
            Question.EXCITED -> Res.array.hints_excited
        },
    )
    return hints.joinToString("\u00A0\u00A0·  ")
}
