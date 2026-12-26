package io.github.thyselfapp.screens

import androidx.compose.runtime.Composable
import io.github.thyselfapp.flow.HistoryAt
import io.github.thyselfapp.flow.HistoryFlow
import io.github.thyselfapp.flow.HistoryMessage
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.cache_full
import io.github.thyselfapp.shared.resources.cannot_copy
import io.github.thyselfapp.shared.resources.cannot_delete
import io.github.thyselfapp.shared.resources.cannot_open
import io.github.thyselfapp.shared.resources.cannot_share
import io.github.thyselfapp.shared.resources.copied_older
import io.github.thyselfapp.shared.resources.copy_too_long
import io.github.thyselfapp.shared.resources.damaged
import io.github.thyselfapp.shared.resources.newer
import io.github.thyselfapp.shared.resources.none_readable
import io.github.thyselfapp.shared.resources.reading_unreadable
import io.github.thyselfapp.shared.resources.session_delete
import io.github.thyselfapp.shared.resources.session_deleted
import io.github.thyselfapp.shared.resources.session_gone
import io.github.thyselfapp.shared.resources.try_again
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val HistoryMessage.words: StringResource
    get() = when (this) {
        HistoryMessage.DAMAGED -> Res.string.damaged
        HistoryMessage.NEWER -> Res.string.newer
        HistoryMessage.CANNOT_DELETE -> Res.string.cannot_delete
        HistoryMessage.CANNOT_OPEN -> Res.string.cannot_open
        HistoryMessage.READING_UNREADABLE -> Res.string.reading_unreadable
        HistoryMessage.SESSION_GONE -> Res.string.session_gone
        HistoryMessage.CACHE_FULL -> Res.string.cache_full
        HistoryMessage.CANNOT_SHARE -> Res.string.cannot_share
        HistoryMessage.CANNOT_COPY -> Res.string.cannot_copy
        HistoryMessage.COPY_TOO_LONG -> Res.string.copy_too_long
        HistoryMessage.NONE_READABLE -> Res.string.none_readable
        HistoryMessage.COPIED_OLDER -> Res.string.copied_older
        HistoryMessage.SESSION_DELETED -> Res.string.session_deleted
    }

/** The words and the button of [message] on a history page, as the table in the spec has them. */
@Composable
internal fun historyMessageShown(at: HistoryAt, message: HistoryMessage, flow: HistoryFlow): MessageShown {
    val words = stringResource(message.words)
    return when (message) {
        HistoryMessage.CANNOT_DELETE, HistoryMessage.CANNOT_OPEN ->
            MessageShown(words, stringResource(Res.string.try_again)) { flow.tryAgain(at, message) }

        HistoryMessage.READING_UNREADABLE ->
            MessageShown(words, stringResource(Res.string.session_delete)) { flow.delete(at) }

        else -> MessageShown(words, null) {}
    }
}
