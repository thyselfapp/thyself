package io.github.thyselfapp.export

/** What became of a text handed over. There's no text in it, and no error, which could quote one. */
enum class ExportOutcome { SENT, SENT_WITHOUT_MARK, OUT_OF_SPACE, FAILED }

/**
 * Where an export leaves the app. It's made by the activity on screen and handed over with the tap, and isn't kept.
 * Both are called off the main thread.
 */
interface ExportSink {
    /** [ExportOutcome.SENT_WITHOUT_MARK] if this version of Android can't mark the words as sensitive. */
    fun copy(text: String): ExportOutcome

    /** As text if it's within the limit, and otherwise as a file called [name]. */
    suspend fun share(text: String, name: String): ExportOutcome
}
