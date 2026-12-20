package io.github.thyselfapp.flow

import io.github.thyselfapp.flow.Step.Kind.LISTING
import io.github.thyselfapp.flow.Step.Kind.UNPACKING
import io.github.thyselfapp.session.Fragment
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.hasWriting

/** One screen of a session. [question] is null on a short session's one unpacking step, which spans all three. */
data class Step(val kind: Kind, val question: Question?) {
    enum class Kind { LISTING, UNPACKING }
}

/** Every step of a mode in order, whether it can be reached or not. */
fun stepsOf(mode: Mode): List<Step> = when (mode) {
    Mode.FULL -> Question.entries.flatMap { listOf(Step(LISTING, it), Step(UNPACKING, it)) }
    Mode.SHORT -> Question.entries.map { Step(LISTING, it) } + Step(UNPACKING, null)
}

/** The fragments a step shows: its question's, or all of them on the short unpacking step. */
fun Session.fragmentsOn(step: Step): List<Fragment> =
    notes.filter { step.question == null || it.question == step.question }.flatMap { it.fragments }

/** An unpacking step with nothing to choose from is passed over. The step the user is on always stays. */
internal fun Session.reachableSteps(current: Step) =
    stepsOf(mode).filter { it == current || it.kind == LISTING || fragmentsOn(it).isNotEmpty() }

/** The latest step with something in it, or the first. The step itself isn't stored. */
internal fun Session.latestStep(): Step {
    val steps = stepsOf(mode)
    return steps.lastOrNull { step ->
        val fragments = fragmentsOn(step)
        if (step.kind == LISTING) fragments.isNotEmpty() else fragments.any { it.chosen || it.hasWriting() }
    } ?: steps.first()
}
