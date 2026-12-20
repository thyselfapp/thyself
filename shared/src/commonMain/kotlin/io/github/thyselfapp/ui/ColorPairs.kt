package io.github.thyselfapp.ui

private const val TEXT_RATIO = 4.5
private const val EDGE_RATIO = 3.0

/** How much contrast a pair needs: [Text] 4.5:1 (WCAG AA), [Edge] 3:1 (lines and marks). */
enum class Need(val ratio: Double) {
    Text(TEXT_RATIO),
    Edge(EDGE_RATIO),
}

/** [front] is drawn on [back]. [where] says what for. */
data class ColorPair(val front: Shade, val back: Shade, val need: Need, val where: String)

/**
 * Every colour drawn on another, in one list. A component that puts a colour on a new one adds
 * the pair here, and the tests work out the ratios of both colour sets from it and check that
 * every [Shade] is in a pair.
 */
val colorPairs: List<ColorPair> =
    listOf(
        ColorPair(Shade.Ink, Shade.Background, Need.Text, "body text, what is typed in a field"),
        ColorPair(Shade.Quiet, Shade.Background, Need.Text, "labels, hints, a chip's mark, the bar's words"),
        ColorPair(Shade.Accent, Shade.Background, Need.Text, "a quiet button"),
        ColorPair(Shade.OnAccent, Shade.Accent, Need.Text, "a filled button"),
        ColorPair(Shade.OnChipFill, Shade.ChipFill, Need.Text, "a chosen chip and its mark"),
        ColorPair(Shade.Ink, Shade.Message, Need.Text, "a message"),
        ColorPair(Shade.Accent, Shade.Message, Need.Text, "a message's button"),
        ColorPair(Shade.Ink, Shade.Surface, Need.Text, "a question"),
        ColorPair(Shade.Quiet, Shade.Surface, Need.Text, "a question's detail"),
        ColorPair(Shade.Accent, Shade.Surface, Need.Text, "a quiet button in a question"),
        ColorPair(Shade.DisabledInk, Shade.Background, Need.Text, "a disabled button, chip or field"),
        ColorPair(Shade.Edge, Shade.Background, Need.Edge, "edge of a field or a chip, the bar's unfilled part"),
        ColorPair(Shade.Accent, Shade.Background, Need.Edge, "edge of a chosen chip, focus, the bar's filled part"),
        ColorPair(Shade.Accent, Shade.ChipFill, Need.Edge, "edge and tick of a chosen chip"),
        ColorPair(Shade.Edge, Shade.Surface, Need.Edge, "edge of a question"),
        ColorPair(Shade.Ink, Shade.Background, Need.Edge, "focus ring of a button, edge of a focused chip"),
        ColorPair(Shade.Ink, Shade.Message, Need.Edge, "focus ring of a button in a message"),
        ColorPair(Shade.Ink, Shade.Surface, Need.Edge, "focus ring of a button in a question"),
        ColorPair(Shade.Ink, Shade.ChipFill, Need.Edge, "edge of a focused, chosen chip"),
        ColorPair(Shade.DisabledEdge, Shade.Background, Need.Edge, "edge of a disabled button, chip or field"),
    )
