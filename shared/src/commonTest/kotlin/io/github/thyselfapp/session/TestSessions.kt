package io.github.thyselfapp.session

import kotlinx.datetime.UtcOffset
import kotlin.time.Instant

val texts = mapOf(
    Question.ANXIOUS to "Anxious question",
    Question.UPSET to "Upset question",
    Question.EXCITED to "Excited question",
)

val t0 = Instant.parse("2026-12-08T07:12:00Z")

fun newSession(mode: Mode = Mode.FULL) = startSession(texts, mode, t0, UtcOffset.ZERO)

fun Session.fragments(question: Question) = notes.first { it.question == question }.fragments

fun Session.withFragment(question: Question, text: String): Pair<Session, String> {
    val id = "f${notes.sumOf { it.fragments.size }}"
    return addFragment(question, text, id) to id
}

fun shown(prompt: Prompt) = ShownPrompt(prompt, "Shown ${prompt.id}")
