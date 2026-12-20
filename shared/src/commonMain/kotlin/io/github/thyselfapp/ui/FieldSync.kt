package io.github.thyselfapp.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Keeps a field that is driven by a String honest when the caller's text comes back late.
 *
 * The field's own [TextFieldValue] is what the keyboard is editing, so it is what's drawn, and the
 * caller's text only replaces it when the caller really changed it. To tell a late answer from a
 * change, the field remembers the texts it has reported and not yet seen come back ([pending], in
 * order):
 *  - the caller's text is one of them: it's the answer to that report, so the older ones are done
 *    with and the field keeps what it has, which may already be further on;
 *  - it is the same text as last time while reports are pending: no answer yet, keep what we have;
 *  - anything else: the caller changed it (cleared after Add, another fragment opened, or it
 *    tidied what was typed), so the caller wins and the cursor goes to the end.
 *
 * A report the caller refuses never comes back, so [giveUp] is called a moment after the last
 * keystroke and ends the waiting: from then on the caller's text is the field's text.
 *
 * What this doesn't cover: if the caller goes through a change and back to the text it had before
 * the pending reports within the wait (cleared, then set to the old text), it looks like "no answer
 * yet" and the field catches up only when the wait ends. A caller that answers later than the wait
 * is treated as having refused; the next text it sends is then a change, and wins.
 */
internal class FieldSync(initial: String) {
    private val pending = ArrayDeque<String>()
    private var lastCallerText = initial
    private var own = TextFieldValue(initial)

    /** Whether reports are waiting for an answer. */
    val waiting: Boolean get() = pending.isNotEmpty()

    /** How many times the text has been changed from the keyboard. */
    var edits = 0
        private set

    /** What to draw, given the text the caller has now. Safe to call again with the same text. */
    fun show(callerText: String): TextFieldValue {
        val answered = pending.indexOf(callerText)
        when {
            answered >= 0 -> repeat(answered + 1) { pending.removeFirst() }
            callerText == own.text -> pending.clear()
            callerText == lastCallerText && pending.isNotEmpty() -> Unit
            else -> adopt(callerText)
        }
        lastCallerText = callerText
        return own
    }

    /** The keyboard changed the field. Returns the text to report to the caller, or null if the text is the same. */
    fun edit(new: TextFieldValue): String? {
        val changed = new.text != own.text
        own = new
        if (changed) {
            pending.addLast(new.text)
            edits++
        }
        return if (changed) new.text else null
    }

    /**
     * Stops waiting for answers: the caller's text is the field's text. [afterEdits] is [edits] as it was
     * when the wait began: if there has been a keystroke since, its own wait is still running, and this
     * one must not cut it short.
     */
    fun giveUp(callerText: String, afterEdits: Int) {
        if (pending.isEmpty() || afterEdits != edits) return
        adopt(callerText)
        lastCallerText = callerText
    }

    private fun adopt(callerText: String) {
        pending.clear()
        if (callerText != own.text) own = TextFieldValue(callerText, TextRange(callerText.length))
    }
}
