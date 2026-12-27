package io.github.thyselfapp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties

/*
 * Which shade each part of a component is drawn in, apart from the drawing. The tests look every
 * one of them up in `colorPairs`, so a part can't be drawn in a colour that isn't checked.
 * `back` is what it's drawn on: the shade of its own fill, or else the page or whatever it sits on.
 */

/**
 * What a chip is drawn with. [fill] is null when it has no fill. [tick] is null when it has no tick. The [ring] shows
 * keyboard focus, drawn just outside it, on the page.
 */
internal class ChipLook(
    val edge: Shade,
    val ink: Shade,
    val markInk: Shade,
    val tick: Shade?,
    val fill: Shade?,
    val ring: Shade,
)

internal fun chipLook(enabled: Boolean, chosen: Boolean): ChipLook = when {
    // No fill when disabled, as with a disabled button: the tick stays.
    !enabled ->
        ChipLook(
            Shade.DisabledEdge,
            Shade.DisabledInk,
            Shade.DisabledInk,
            Shade.DisabledInk.takeIf {
                chosen
            },
            null,
            Shade.Ink,
        )

    chosen -> ChipLook(Shade.Accent, Shade.OnChipFill, Shade.OnChipFill, Shade.Accent, Shade.ChipFill, Shade.Ink)

    else -> ChipLook(Shade.Edge, Shade.Ink, Shade.Quiet, null, null, Shade.Ink)
}

/** What a button is drawn with. The [ring] shows keyboard focus, drawn just outside it, on whatever it sits on. */
internal class ButtonLook(val text: Shade, val fill: Shade?, val outline: Shade?, val ring: Shade)

internal fun buttonLook(filled: Boolean, enabled: Boolean): ButtonLook = when {
    filled && enabled -> ButtonLook(Shade.OnAccent, Shade.Accent, null, Shade.Ink)
    filled -> ButtonLook(Shade.DisabledInk, null, Shade.DisabledEdge, Shade.Ink)
    enabled -> ButtonLook(Shade.Accent, null, null, Shade.Ink)
    else -> ButtonLook(Shade.DisabledInk, null, null, Shade.Ink)
}

/**
 * What a switch is drawn with, on the page. [fill] is null when it's off, so that isn't told by colour alone. The
 * [knob] is drawn on the fill, or else on the page.
 */
internal class SwitchLook(val fill: Shade?, val outline: Shade, val knob: Shade, val word: Shade, val ring: Shade)

internal fun switchLook(on: Boolean, enabled: Boolean): SwitchLook = when {
    // No fill when disabled, as with a chip: the knob's place and the word stay.
    !enabled -> SwitchLook(null, Shade.DisabledEdge, Shade.DisabledEdge, Shade.DisabledInk, Shade.Ink)

    on -> SwitchLook(Shade.Accent, Shade.Accent, Shade.OnAccent, Shade.Ink, Shade.Ink)

    else -> SwitchLook(null, Shade.Edge, Shade.Edge, Shade.Ink, Shade.Ink)
}

/** What one part of the bar is drawn with: a fill, or only an outline, so it isn't told by colour alone. */
internal class SegmentLook(val fill: Shade?, val outline: Shade?)

internal fun segmentLook(filled: Boolean): SegmentLook =
    if (filled) SegmentLook(Shade.Accent, null) else SegmentLook(null, Shade.Edge)

/** True while an [AskBox] is open over what's being drawn: nothing in it takes keyboard focus. */
internal val LocalFocusBlocked = compositionLocalOf { false }

/** Takes this out of the keyboard's focus order while a question is open. */
@Composable
internal fun Modifier.focusAllowed(): Modifier = if (LocalFocusBlocked.current) {
    focusProperties {
        canFocus = false
    }
} else {
    this
}

/** Gives [content] a focus that's blocked or not. */
@Composable
internal fun BlockFocus(blocked: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFocusBlocked provides blocked) { content() }
}
