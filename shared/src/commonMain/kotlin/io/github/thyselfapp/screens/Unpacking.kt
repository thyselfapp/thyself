package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.flow.At
import io.github.thyselfapp.flow.FieldKey
import io.github.thyselfapp.flow.FlowState
import io.github.thyselfapp.flow.SessionFlow
import io.github.thyselfapp.flow.Writing
import io.github.thyselfapp.flow.fragmentsOn
import io.github.thyselfapp.session.Fragment
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.hasWriting
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.anxious_emotional
import io.github.thyselfapp.shared.resources.anxious_practical
import io.github.thyselfapp.shared.resources.anxious_worst_case
import io.github.thyselfapp.shared.resources.comes_to_anxious
import io.github.thyselfapp.shared.resources.comes_to_excited
import io.github.thyselfapp.shared.resources.comes_to_upset
import io.github.thyselfapp.shared.resources.fragment_has_writing
import io.github.thyselfapp.shared.resources.two_chosen
import io.github.thyselfapp.shared.resources.unpack_help
import io.github.thyselfapp.shared.resources.unpack_help_short
import io.github.thyselfapp.ui.Chip
import io.github.thyselfapp.ui.ChipKind
import io.github.thyselfapp.ui.Thyself
import io.github.thyselfapp.ui.WritingField
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val CHOSEN_AT_MOST = 2

/** Tall enough to begin writing in, short enough that a prompt's field doesn't fill the screen. */
private const val FIELD_LINES = 3

/** What the fields of the unpacking step need, so they aren't passed one by one. */
private class FieldsOf(val at: At, val flow: SessionFlow, val readOnly: Boolean, val newest: () -> FlowState)

/**
 * The unpacking step: the fragments to choose from, then, for each one chosen, its heading and a field under each
 * prompt, and what it comes to. The fields ask for the newest text as they draw, so nothing typed is lost.
 */
@Composable
internal fun Unpacking(state: FlowState, writing: Writing, flow: SessionFlow, newest: () -> FlowState) {
    val short = writing.session.mode == Mode.SHORT
    BasicText(
        stringResource(if (short) Res.string.unpack_help_short else Res.string.unpack_help),
        style = Thyself.type.body.copy(color = Thyself.colors.ink),
        modifier = Modifier.padding(top = 24.dp),
    )
    ChoiceChips(writing, flow)
    val fields = FieldsOf(writing.at, flow, readOnly = !state.idle, newest)
    for (notes in writing.session.notes) {
        for (fragment in notes.fragments) {
            if (fragment.chosen && writing.session.fragmentsOn(writing.step).any { it.id == fragment.id }) {
                // Its own key, so nothing is carried over from another fragment.
                key(fragment.id) { FragmentFields(fragment, notes.question, short, fields) }
            }
        }
    }
}

/** The fragments to choose from, in a short session grouped under the question they came from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceChips(writing: Writing, flow: SessionFlow) {
    val colors = Thyself.colors
    val short = writing.session.mode == Mode.SHORT
    val on = writing.session.fragmentsOn(writing.step)
    val two = !short && on.count { it.chosen } >= CHOSEN_AT_MOST
    val groups = writing.session.notes.map { it.text to it.fragments.filter { f -> on.any { o -> o.id == f.id } } }
        .filter { it.second.isNotEmpty() }
    // In a short session one is chosen out of all of them, whatever question they came from.
    Column(if (short) Modifier.selectableGroup() else Modifier) {
        for ((title, fragments) in groups) {
            if (short) {
                BasicText(
                    title,
                    style = Thyself.type.small.copy(color = colors.quiet),
                    modifier = Modifier.padding(top = 20.dp).semantics { heading() },
                )
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(top = if (short) 8.dp else 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (fragment in fragments) {
                    key(fragment.id) {
                        Chip(
                            fragment.text,
                            { flow.toggleChosen(writing.at, fragment.id) },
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

/** One chosen fragment: its text as a heading, a field for each prompt the mode shows, and what it comes to. */
@Composable
private fun FragmentFields(fragment: Fragment, question: Question, short: Boolean, fields: FieldsOf) {
    BasicText(
        fragment.text,
        style = Thyself.type.heading.copy(color = Thyself.colors.ink),
        modifier = Modifier.padding(top = 36.dp).semantics { heading() },
    )
    for (prompt in Prompt.entries.filter { it.question == question && (!short || it.inShortMode) }) {
        key(prompt) {
            // The anxious prompts have headings in a full session only.
            if (!short) anxiousHeading(prompt)?.let { GroupHeading(stringResource(it)) }
            // A prompt that has an answer shows the text stored with it, not today's.
            val shown = fragment.answers.firstOrNull { it.promptId == prompt.id }?.promptText
                ?: stringResource(promptResource(prompt))
            Field(fragment.id, prompt, shown, fields)
        }
    }
    key("comes_to") { Field(fragment.id, null, stringResource(comesToResource(question)), fields) }
}

@Composable
private fun GroupHeading(text: String) {
    BasicText(
        text,
        style = Thyself.type.label.copy(color = Thyself.colors.quiet),
        modifier = Modifier.padding(top = 28.dp).semantics { heading() },
    )
}

/** A field for [prompt] of a fragment, or for what it comes to when [prompt] is null. */
@Composable
private fun Field(fragmentId: String, prompt: Prompt?, label: String, fields: FieldsOf) {
    val at = fields.at
    val flow = fields.flow
    val key = FieldKey(fragmentId, prompt)
    WritingField(
        value = { fields.newest().writing?.takeIf { it.at == at }?.text(key).orEmpty() },
        onValueChange = { text ->
            if (prompt == null) flow.comesTo(at, fragmentId, text) else flow.answer(at, fragmentId, prompt, text)
        },
        label = label,
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
        readOnly = fields.readOnly,
        minLines = FIELD_LINES,
    )
}

private fun anxiousHeading(prompt: Prompt): StringResource? = when (prompt) {
    Prompt.ANXIOUS_STEPS -> Res.string.anxious_practical
    Prompt.ANXIOUS_FEELING -> Res.string.anxious_emotional
    Prompt.ANXIOUS_DANGERS -> Res.string.anxious_worst_case
    else -> null
}

private fun comesToResource(question: Question): StringResource = when (question) {
    Question.ANXIOUS -> Res.string.comes_to_anxious
    Question.UPSET -> Res.string.comes_to_upset
    Question.EXCITED -> Res.string.comes_to_excited
}
