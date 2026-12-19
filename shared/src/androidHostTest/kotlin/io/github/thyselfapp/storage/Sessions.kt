@file:Suppress("MagicNumber")

package io.github.thyselfapp.storage

import io.github.thyselfapp.session.Answer
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.session.answer
import io.github.thyselfapp.session.choose
import io.github.thyselfapp.session.finish
import io.github.thyselfapp.session.fragments
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.setComesTo
import io.github.thyselfapp.session.shown
import io.github.thyselfapp.session.unchoose
import io.github.thyselfapp.session.withFragment
import kotlinx.datetime.UtcOffset
import kotlin.time.Instant

const val HALF_EMOJI = "\uD83D"
const val MARKER = "marker-word-zq7"

/** Chosen and unchosen fragments with writing, an unknown prompt ID, and awkward characters. */
fun rich(mode: Mode = Mode.FULL, offset: UtcOffset = UtcOffset(hours = 13)): Session {
    val (first, a) = newSession(mode).copy(offset = offset).withFragment(Question.ANXIOUS, "the boiler \uD83D\uDE00")
    var s = first
    s =
        s.choose(
            a,
        ).answer(a, shown(Prompt.ANXIOUS_STEPS), "Ring \"the\" plumber\nthen \\ rest, half $HALF_EMOJI and \u0000 end")
    s = s.setComesTo(a, "One phone call.")
    val (s2, b) = s.withFragment(Question.EXCITED, "line\u2028break and <b>tags</b>")
    s = s2.choose(b).answer(b, shown(Prompt.EXCITED_MISSING), "Nothing").unchoose(b)
    if (mode == Mode.FULL) {
        val (s3, c) = s.withFragment(Question.ANXIOUS, "second")
        s = s3.choose(c).answer(c, shown(Prompt.ANXIOUS_OK), "ok")
    }
    return s.copy(
        notes = s.notes.map { n ->
            n.copy(
                fragments = n.fragments.map { f ->
                    if (f.id == a) f.copy(answers = f.answers + Answer("retired_prompt", "Old words?", "Kept")) else f
                },
            )
        },
    )
}

fun Session.finished(): Session = finish(Instant.parse("2026-12-08T08:00:00.5Z"))

fun Session.withId(id: String) = copy(id = id)

fun Session.firstFragmentId() = fragments(Question.ANXIOUS).first().id
