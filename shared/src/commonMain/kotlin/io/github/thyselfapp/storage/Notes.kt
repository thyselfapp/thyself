package io.github.thyselfapp.storage

import io.github.thyselfapp.db.SelectRow
import io.github.thyselfapp.session.Answer
import io.github.thyselfapp.session.Fragment
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.QuestionNotes
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.time.Instant

// The stored shape of `notes`. No default values, so every field must be there, and no data classes, so
// toString can't hold what the user wrote. The words are fixed here, not taken from the enum names.

@Serializable
private class StoredQuestion(val question: String, val text: String, val fragments: List<StoredFragment>)

@Serializable
private class StoredFragment(
    val id: String,
    val text: String,
    @Serializable(with = StrictBoolean::class) val chosen: Boolean,
    val answers: List<StoredAnswer>,
    val comesTo: String,
)

@Serializable
private class StoredAnswer(val prompt: String, val promptText: String, val text: String)

/** The library accepts "true" in quotes. A stored session never has one. */
private object StrictBoolean : KSerializer<Boolean> {
    override val descriptor = PrimitiveSerialDescriptor("StrictBoolean", PrimitiveKind.BOOLEAN)

    override fun deserialize(decoder: Decoder): Boolean {
        val primitive = (decoder as JsonDecoder).decodeJsonElement() as JsonPrimitive
        require(!primitive.isString)
        return primitive.booleanOrNull ?: error("Not a boolean")
    }

    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeBoolean(value)
}

private const val HEX = 16
private const val UNICODE_ESCAPE_DIGITS = 4

private val json = Json
private val serializer = ListSerializer(StoredQuestion.serializer())

private val questionWords = mapOf(
    Question.ANXIOUS to "anxious",
    Question.UPSET to "upset",
    Question.EXCITED to "excited",
)
private val modeWords = mapOf(Mode.FULL to "full", Mode.SHORT to "short")

internal fun Mode.word() = modeWords.getValue(this)

internal fun encodeNotes(notes: List<QuestionNotes>): String {
    val stored = notes.map { n ->
        StoredQuestion(
            questionWords.getValue(n.question),
            n.text,
            n.fragments.map { f ->
                StoredFragment(
                    f.id,
                    f.text,
                    f.chosen,
                    f.answers.map {
                        StoredAnswer(it.promptId, it.promptText, it.text)
                    },
                    f.comesTo,
                )
            },
        )
    }
    return escapeLoneSurrogates(json.encodeToString(serializer, stored))
}

/** A half emoji can't be saved as text, so it's written as an escape, which only ever sits inside a string. */
internal fun escapeLoneSurrogates(text: String): String = buildString {
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate() -> {
                append(c).append(text[i + 1])
                i++
            }

            c.isSurrogate() -> append("\\u").append(c.code.toString(HEX).padStart(UNICODE_ESCAPE_DIGITS, '0'))

            else -> append(c)
        }
        i++
    }
}

internal fun decodeMode(word: String): Mode? = modeWords.entries.firstOrNull { it.value == word }?.key

/** An offset that can't be one, or a start that has no date with it, makes the session unreadable. */
internal fun decodeStart(millis: Long, offsetSeconds: Long): Pair<Instant, UtcOffset> {
    require(offsetSeconds.toInt().toLong() == offsetSeconds)
    val start = Instant.fromEpochMilliseconds(millis)
    val offset = UtcOffset(seconds = offsetSeconds.toInt())
    start.toLocalDateTime(offset.asTimeZone())
    return start to offset
}

/** Anything thrown while turning the columns and text into a session means the session is unreadable. */
internal fun toSession(row: SelectRow, notesText: String): Session = try {
    val (start, offset) = decodeStart(row.startedAtMillis, row.offsetSeconds)
    val notes = json.decodeFromString(serializer, notesText).map { q ->
        QuestionNotes(
            questionWords.entries.first { it.value == q.question }.key,
            q.text,
            q.fragments.map { f ->
                Fragment(f.id, f.text, f.chosen, f.answers.map { Answer(it.prompt, it.promptText, it.text) }, f.comesTo)
            },
        )
    }
    Session(
        row.id,
        start,
        offset,
        decodeMode(row.mode) ?: error("Unknown mode"),
        row.finishedAtMillis?.let(Instant::fromEpochMilliseconds),
        notes,
    )
} catch (_: Exception) {
    // Not an Error: running out of memory says nothing about the session.
    throw StorageException(Kind.UNREADABLE)
}
