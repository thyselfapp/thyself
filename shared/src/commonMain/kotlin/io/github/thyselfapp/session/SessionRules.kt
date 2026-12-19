package io.github.thyselfapp.session

import kotlin.uuid.Uuid

// A call that isn't allowed returns the same session.

private val lineBreaks = Regex("\r\n|[\r\n\u0085\u2028\u2029]")

internal fun tidy(text: String) = text.replace(lineBreaks, " ").trim()

internal fun Session.fragment(id: String): Fragment? = notes.flatMap { it.fragments }.firstOrNull { it.id == id }

internal fun Session.notesOf(fragmentId: String): QuestionNotes? =
    notes.firstOrNull { it.fragments.any { fragment -> fragment.id == fragmentId } }

internal fun Session.mapFragments(transform: (Fragment) -> Fragment?): Session =
    copy(notes = notes.map { n -> n.copy(fragments = n.fragments.mapNotNull(transform)) })

internal fun Session.mapFragment(id: String, transform: (Fragment) -> Fragment) =
    mapFragments { if (it.id == id) transform(it) else it }

fun Fragment.hasWriting() = answers.any { it.text.isNotBlank() } || comesTo.isNotBlank()

fun Session.isEmpty() = notes.all { it.fragments.isEmpty() }

fun Session.canAddFragment(question: Question, text: String): Boolean {
    if (finishedAt != null || tidy(text).isEmpty()) return false
    return mode == Mode.FULL || notes.first { it.question == question }.fragments.isEmpty()
}

fun Session.addFragment(question: Question, text: String, id: String = Uuid.random().toString()): Session {
    if (!canAddFragment(question, text) || fragment(id) != null) return this
    val fragment = Fragment(id, tidy(text), chosen = false, answers = emptyList(), comesTo = "")
    return copy(notes = notes.map { if (it.question == question) it.copy(fragments = it.fragments + fragment) else it })
}

fun Session.editFragment(id: String, text: String): Session {
    if (finishedAt != null || fragment(id) == null || tidy(text).isEmpty()) return this
    return mapFragment(id) { it.copy(text = tidy(text)) }
}
