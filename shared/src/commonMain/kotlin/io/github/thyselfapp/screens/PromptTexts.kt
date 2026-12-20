package io.github.thyselfapp.screens

import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.anxious_dangers
import io.github.thyselfapp.shared.resources.anxious_feeling
import io.github.thyselfapp.shared.resources.anxious_ok
import io.github.thyselfapp.shared.resources.anxious_others
import io.github.thyselfapp.shared.resources.anxious_points_to
import io.github.thyselfapp.shared.resources.anxious_steps
import io.github.thyselfapp.shared.resources.anxious_when
import io.github.thyselfapp.shared.resources.excited_change
import io.github.thyselfapp.shared.resources.excited_describe
import io.github.thyselfapp.shared.resources.excited_like_this
import io.github.thyselfapp.shared.resources.excited_missing
import io.github.thyselfapp.shared.resources.excited_talk
import io.github.thyselfapp.shared.resources.upset_bothers
import io.github.thyselfapp.shared.resources.upset_friend
import org.jetbrains.compose.resources.StringResource

/** The text of a prompt as it's shown today. The compiler checks that each one has its string. */
internal fun promptResource(prompt: Prompt): StringResource = when (prompt) {
    Prompt.ANXIOUS_STEPS,
    Prompt.ANXIOUS_OTHERS,
    Prompt.ANXIOUS_WHEN,
    Prompt.ANXIOUS_FEELING,
    Prompt.ANXIOUS_POINTS_TO,
    Prompt.ANXIOUS_DANGERS,
    Prompt.ANXIOUS_OK,
    -> anxiousResource(prompt)

    Prompt.UPSET_BOTHERS, Prompt.UPSET_FRIEND -> upsetResource(prompt)

    Prompt.EXCITED_DESCRIBE,
    Prompt.EXCITED_MISSING,
    Prompt.EXCITED_TALK,
    Prompt.EXCITED_CHANGE,
    Prompt.EXCITED_LIKE_THIS,
    -> excitedResource(prompt)
}

private fun anxiousResource(prompt: Prompt): StringResource = when (prompt) {
    Prompt.ANXIOUS_STEPS -> Res.string.anxious_steps
    Prompt.ANXIOUS_OTHERS -> Res.string.anxious_others
    Prompt.ANXIOUS_WHEN -> Res.string.anxious_when
    Prompt.ANXIOUS_FEELING -> Res.string.anxious_feeling
    Prompt.ANXIOUS_POINTS_TO -> Res.string.anxious_points_to
    Prompt.ANXIOUS_DANGERS -> Res.string.anxious_dangers
    Prompt.ANXIOUS_OK -> Res.string.anxious_ok
    else -> error("Not an anxious prompt: $prompt")
}

private fun upsetResource(prompt: Prompt): StringResource = when (prompt) {
    Prompt.UPSET_BOTHERS -> Res.string.upset_bothers
    Prompt.UPSET_FRIEND -> Res.string.upset_friend
    else -> error("Not an upset prompt: $prompt")
}

private fun excitedResource(prompt: Prompt): StringResource = when (prompt) {
    Prompt.EXCITED_DESCRIBE -> Res.string.excited_describe
    Prompt.EXCITED_MISSING -> Res.string.excited_missing
    Prompt.EXCITED_TALK -> Res.string.excited_talk
    Prompt.EXCITED_CHANGE -> Res.string.excited_change
    Prompt.EXCITED_LIKE_THIS -> Res.string.excited_like_this
    else -> error("Not an excited prompt: $prompt")
}
