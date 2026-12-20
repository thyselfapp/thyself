package io.github.thyselfapp.export

/**
 * The export's fixed words, loaded from `export.xml` and `practice.xml` by the caller, so the renderer
 * does no loading. A `%1$s` or `%1$d` in a template is filled by [fill]. Holds nothing the user wrote.
 */
@Suppress("LongParameterList") // A bag of words, one per fixed phrase.
class ExportText(
    val title: String,
    val dateRange: String,
    val startedFull: String,
    val startedShort: String,
    val notFinished: String,
    val introFull: String,
    val introShort: String,
    val rangeIntro: String,
    val fragments: String,
    val nothingWritten: String,
    val unpacked: String,
    val comesTo: String,
    val sessionsMany: String,
    val sessionsOne: String,
    val sessionsNone: String,
    val credit: String,
)

private val placeholder = Regex("""%(\d)\$[sd]""")

/** One pass, so a `%2$s` inside an argument is never filled in. */
internal fun fill(template: String, vararg args: Any): String =
    placeholder.replace(template) { args[it.groupValues[1].toInt() - 1].toString() }
