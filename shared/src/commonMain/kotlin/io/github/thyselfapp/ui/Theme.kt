package io.github.thyselfapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Every colour the app draws with. Which of them sit on which is in [colorPairs], the one place
 * the contrast is checked from.
 */
enum class Shade {
    /** The page. */
    Background,

    /** Text and lines that matter. */
    Ink,

    /** Labels and hints. */
    Quiet,

    /** Buttons, the chosen chip's edge, the filled part of the bar, the cursor. */
    Accent,

    /** Text on a filled [Accent]. */
    OnAccent,

    /** The edge of a field, a chip or the unfilled part of the bar. */
    Edge,

    /** The inside of a chosen chip. */
    ChipFill,

    /** Text on [ChipFill]. */
    OnChipFill,

    /** The background of a message. */
    Message,

    /** The box a question is asked in. */
    Surface,

    /** Text of something disabled: dimmer, still readable. */
    DisabledInk,

    /** The edge of something disabled. */
    DisabledEdge,
}

/** One set of colours, a colour for each [Shade]. */
@Immutable
class ThyselfColors(private val values: Map<Shade, Color>) {
    init {
        require(values.keys.containsAll(Shade.entries)) { "A colour is missing" }
    }

    operator fun get(shade: Shade): Color = values.getValue(shade)

    val background get() = this[Shade.Background]
    val ink get() = this[Shade.Ink]
    val quiet get() = this[Shade.Quiet]
    val accent get() = this[Shade.Accent]
    val onAccent get() = this[Shade.OnAccent]
    val edge get() = this[Shade.Edge]
    val chipFill get() = this[Shade.ChipFill]
    val onChipFill get() = this[Shade.OnChipFill]
    val message get() = this[Shade.Message]
    val surface get() = this[Shade.Surface]
    val disabledInk get() = this[Shade.DisabledInk]
    val disabledEdge get() = this[Shade.DisabledEdge]
}

/** Paper in daylight. */
val LightColors =
    ThyselfColors(
        mapOf(
            Shade.Background to Color(0xFFF6F7F4),
            Shade.Ink to Color(0xFF1F2622),
            Shade.Quiet to Color(0xFF56605A),
            Shade.Accent to Color(0xFF2F5D50),
            Shade.OnAccent to Color(0xFFF6F7F4),
            Shade.Edge to Color(0xFF6F7A73),
            Shade.ChipFill to Color(0xFFDCE8E1),
            Shade.OnChipFill to Color(0xFF1F2622),
            Shade.Message to Color(0xFFE7EBE3),
            Shade.Surface to Color(0xFFFCFCFA),
            Shade.DisabledInk to Color(0xFF69726C),
            Shade.DisabledEdge to Color(0xFF7F8A83),
        ),
    )

/** The same, by lamplight. */
val DarkColors =
    ThyselfColors(
        mapOf(
            Shade.Background to Color(0xFF151A18),
            Shade.Ink to Color(0xFFE6EAE6),
            Shade.Quiet to Color(0xFFA3ADA7),
            Shade.Accent to Color(0xFF9CCBB9),
            Shade.OnAccent to Color(0xFF151A18),
            Shade.Edge to Color(0xFF7C8780),
            Shade.ChipFill to Color(0xFF26382F),
            Shade.OnChipFill to Color(0xFFE6EAE6),
            Shade.Message to Color(0xFF222B27),
            Shade.Surface to Color(0xFF1E2522),
            Shade.DisabledInk to Color(0xFF8E9892),
            Shade.DisabledEdge to Color(0xFF66706A),
        ),
    )

/** The type scale. The system font, in `sp`, so it follows the phone's font size. */
@Immutable
class ThyselfType(
    val title: TextStyle,
    val heading: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    val small: TextStyle,
) {
    companion object {
        val Default =
            ThyselfType(
                title = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium),
                heading = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
                body = TextStyle(fontSize = 17.sp, lineHeight = 26.sp),
                label = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
                small = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
            )
    }
}

private val LocalColors = staticCompositionLocalOf { LightColors }
private val LocalType = staticCompositionLocalOf { ThyselfType.Default }

/** Where the components find the current colours and type. */
object Thyself {
    val colors: ThyselfColors
        @Composable @ReadOnlyComposable
        get() = LocalColors.current

    val type: ThyselfType
        @Composable @ReadOnlyComposable
        get() = LocalType.current
}

internal const val SELECTION_ALPHA = 0.35f

/** Colours that follow the phone's dark setting, and a page that fills the window behind the bars. */
@Composable
fun ThyselfTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) DarkColors else LightColors
    CompositionLocalProvider(
        LocalColors provides colors,
        LocalType provides ThyselfType.Default,
        LocalTextSelectionColors provides
            TextSelectionColors(
                handleColor = colors.accent,
                backgroundColor = colors.accent.copy(alpha = SELECTION_ALPHA),
            ),
    ) {
        Box(Modifier.fillMaxSize().background(colors.background)) { content() }
    }
}
