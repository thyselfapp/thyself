package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.addFragment
import io.github.thyselfapp.session.editFragment
import io.github.thyselfapp.session.removeFragment
import io.github.thyselfapp.session.tidy

internal fun writingOf(session: Session, step: Step = session.latestStep()) =
    Writing(session, step, session.reachableSteps(step), FieldTexts(), ListingField())

internal fun Writing.withSession(next: Session) = copy(session = next, steps = next.reachableSteps(step))

internal fun Writing.movedTo(next: Step) = copy(step = next, steps = session.reachableSteps(next))

/**
 * Puts what's in the listing field where it belongs: into the fragment being edited, or as a new one. A blank does
 * neither. If a new one isn't allowed, the text stays in the field rather than being lost.
 */
internal fun Writing.settled(): Writing {
    val question = step.question
    val (text, editing) = listing
    if (step.kind != Step.Kind.LISTING || question == null) return this
    val next = if (editing != null) session.editFragment(editing, text) else session.addFragment(question, text)
    val refused = editing == null && next === session && tidy(text).isNotEmpty()
    return if (refused) this else copy(listing = ListingField()).withSession(next)
}

internal fun Writing.withoutFragment(id: String) = copy(
    typed = typed.without(id),
    listing = ListingField(),
).withSession(session.removeFragment(id))
