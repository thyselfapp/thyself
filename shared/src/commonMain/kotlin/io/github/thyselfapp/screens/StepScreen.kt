package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.flow.At
import io.github.thyselfapp.flow.FlowState
import io.github.thyselfapp.flow.SessionFlow
import io.github.thyselfapp.flow.Step
import io.github.thyselfapp.flow.Writing
import io.github.thyselfapp.flow.fragmentsOn
import io.github.thyselfapp.session.Fragment
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.canAddFragment
import io.github.thyselfapp.session.hasWriting
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.add
import io.github.thyselfapp.shared.resources.back
import io.github.thyselfapp.shared.resources.cancel
import io.github.thyselfapp.shared.resources.finish
import io.github.thyselfapp.shared.resources.fragment_edit
import io.github.thyselfapp.shared.resources.fragment_field
import io.github.thyselfapp.shared.resources.fragment_has_writing
import io.github.thyselfapp.shared.resources.fragment_remove
import io.github.thyselfapp.shared.resources.fragments_help
import io.github.thyselfapp.shared.resources.fragments_help_upset
import io.github.thyselfapp.shared.resources.next
import io.github.thyselfapp.shared.resources.part_last
import io.github.thyselfapp.shared.resources.part_of
import io.github.thyselfapp.shared.resources.save
import io.github.thyselfapp.shared.resources.two_chosen
import io.github.thyselfapp.shared.resources.unpack_help
import io.github.thyselfapp.shared.resources.unpack_help_short
import io.github.thyselfapp.ui.ActionButton
import io.github.thyselfapp.ui.ActionStyle
import io.github.thyselfapp.ui.ActionStyle.Quiet
import io.github.thyselfapp.ui.Chip
import io.github.thyselfapp.ui.ChipKind
import io.github.thyselfapp.ui.MessageLine
import io.github.thyselfapp.ui.PartBar
import io.github.thyselfapp.ui.ScreenColumn
import io.github.thyselfapp.ui.Thyself
import io.github.thyselfapp.ui.WordField
import org.jetbrains.compose.resources.stringResource

private const val QUESTIONS = 3
private const val CHOSEN_AT_MOST = 2

/**
 * One step of a session. Each step has its own key, so a field, its cursor and the scroll position are never carried
 * over from the step before. [newest] gives the state as it is now, which the fields ask for when they draw.
 */
@Composable
internal fun StepScreen(state: FlowState, writing: Writing, flow: SessionFlow, newest: () -> FlowState) {
    key(writing.session.id, writing.step) {
        ScreenColumn {
            val question = writing.step.question
            val part = question?.let { it.ordinal + 1 } ?: QUESTIONS
            val label = if (question == null) {
                stringResource(Res.string.part_last)
            } else {
                stringResource(Res.string.part_of, part)
            }
            PartBar(part, QUESTIONS, label, Modifier.padding(top = 16.dp))
            state.message?.let { message ->
                val shown = messageShown(state, message, flow)
                MessageLine(shown.text, Modifier.padding(top = 16.dp), shown.actionText, shown.action)
            }
            val fieldShown = if (writing.step.kind == Step.Kind.LISTING) {
                Listing(state, writing, flow, newest)
            } else {
                Unpacking(writing, flow)
                false
            }
            Navigation(writing, flow, filled = !fieldShown)
        }
    }
}

/** One tap on a fragment. Not a data class: a second tap on the same one is another tap. */
private class ChipTap(val id: String)

/** Draws a listing step, and says whether its field is there. */
@Composable
private fun Listing(state: FlowState, writing: Writing, flow: SessionFlow, newest: () -> FlowState): Boolean {
    val at = writing.at
    val question = checkNotNull(writing.step.question)
    val notes = writing.session.notes.first { it.question == question }
    val editing = writing.listing.editing
    // The same rule as SessionFlow's: a short session has one fragment for each question.
    val fieldShown = editing != null || writing.session.canAddFragment(question, "x")

    ListingHeader(question, notes.text, upsetStart = question == Question.UPSET && notes.fragments.isEmpty())
    // A tapped fragment's field can be out of sight above the fragments, with or without focus, also when it's being
    // changed already. Each tap brings it into view once. Nothing else does, such as turning the phone.
    val focus = remember { FocusRequester() }
    val view = remember { BringIntoViewRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var tap by remember { mutableStateOf<ChipTap?>(null) }
    LaunchedEffect(tap, editing) {
        if (editing != null && tap?.id == editing) {
            focus.requestFocus()
            keyboard?.show()
            view.bringIntoView()
        }
    }
    if (fieldShown) {
        WordField(
            value = { newest().writing?.takeIf { it.at == at }?.listing?.text.orEmpty() },
            onValueChange = { flow.listingTextChanged(at, it) },
            label = stringResource(Res.string.fragment_field),
            modifier = Modifier.fillMaxWidth().bringIntoViewRequester(view).focusRequester(focus),
            readOnly = !state.idle,
            onAction = { flow.addOrSave(at) },
        )
        FieldButtons(at, editing != null, flow)
    }
    FragmentChips(notes.fragments) {
        flow.editFragment(at, it)
        tap = ChipTap(it)
    }
    return fieldShown
}

@Composable
private fun ListingHeader(question: Question, title: String, upsetStart: Boolean) {
    val colors = Thyself.colors
    BasicText(
        title,
        style = Thyself.type.title.copy(color = colors.ink),
        modifier = Modifier.padding(top = 24.dp).semantics { heading() },
    )
    val help = if (upsetStart) Res.string.fragments_help_upset else Res.string.fragments_help
    BasicText(
        stringResource(help),
        style = Thyself.type.body.copy(color = colors.ink),
        modifier = Modifier.padding(top = 8.dp),
    )
    BasicText(
        hintsLine(question),
        style = Thyself.type.small.copy(color = colors.quiet),
        modifier = Modifier.padding(top = 8.dp),
    )
    Spacer(Modifier.height(20.dp))
}

/** Add, or while a fragment is being changed, Save, Remove and Cancel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldButtons(at: At, editing: Boolean, flow: SessionFlow) {
    FlowRow(
        Modifier.padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (editing) {
            ActionButton(stringResource(Res.string.save), { flow.addOrSave(at) })
            ActionButton(stringResource(Res.string.fragment_remove), { flow.removeEdited(at) }, style = Quiet)
            ActionButton(stringResource(Res.string.cancel), { flow.cancelEdit(at) }, style = Quiet)
        } else {
            ActionButton(stringResource(Res.string.add), { flow.addOrSave(at) })
        }
    }
}

/** The fragments so far, in the order they were added. Tapping one changes it in the field. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FragmentChips(fragments: List<Fragment>, onTap: (id: String) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (fragment in fragments) {
            key(fragment.id) {
                Chip(
                    fragment.text,
                    { onTap(fragment.id) },
                    label = stringResource(Res.string.fragment_edit, fragment.text),
                )
            }
        }
    }
}

/** A plain stand-in for the unpacking step: what's shown to pick from, and nothing to write yet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Unpacking(writing: Writing, flow: SessionFlow) {
    val colors = Thyself.colors
    val at = writing.at
    val short = writing.session.mode == Mode.SHORT
    val fragments = writing.session.fragmentsOn(writing.step)
    val two = !short && fragments.count { it.chosen } >= CHOSEN_AT_MOST
    BasicText(
        stringResource(if (short) Res.string.unpack_help_short else Res.string.unpack_help),
        style = Thyself.type.body.copy(color = colors.ink),
        modifier = Modifier.padding(top = 24.dp),
    )
    Spacer(Modifier.height(20.dp))
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (fragment in fragments) {
            key(fragment.id) {
                Chip(
                    fragment.text,
                    { flow.toggleChosen(at, fragment.id) },
                    kind = if (short) ChipKind.OneOf else ChipKind.Choice,
                    chosen = fragment.chosen,
                    enabled = !two || fragment.chosen,
                    mark = if (!fragment.chosen && fragment.hasWriting()) {
                        stringResource(Res.string.fragment_has_writing)
                    } else {
                        null
                    },
                )
            }
        }
    }
    if (two) {
        BasicText(
            stringResource(Res.string.two_chosen),
            style = Thyself.type.small.copy(color = colors.quiet),
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/** Back, and Next or Finish. [filled] makes the forward one the screen's main action. */
@Composable
private fun Navigation(writing: Writing, flow: SessionFlow, filled: Boolean) {
    val at = writing.at
    val style = if (filled) ActionStyle.Filled else ActionStyle.Quiet
    Row(
        Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionButton(stringResource(Res.string.back), { flow.back(at) }, style = ActionStyle.Quiet)
        if (writing.isLast) {
            ActionButton(stringResource(Res.string.finish), { flow.finish(at) }, style = style)
        } else {
            ActionButton(stringResource(Res.string.next), { flow.next(at) }, style = style)
        }
    }
}
