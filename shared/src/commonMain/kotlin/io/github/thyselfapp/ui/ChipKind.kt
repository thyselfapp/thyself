package io.github.thyselfapp.ui

/** What tapping a [Chip] means. */
enum class ChipKind {
    /** Tapping it does something; it isn't chosen or not. */
    Action,

    /** One of several that can each be chosen or not (a checkbox). */
    Choice,

    /** One of several of which one is chosen (a radio button). */
    OneOf,
}
