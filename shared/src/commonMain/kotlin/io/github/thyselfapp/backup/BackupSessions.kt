package io.github.thyselfapp.backup

import io.github.thyselfapp.session.Answer
import io.github.thyselfapp.session.Fragment
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.QuestionNotes
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.decodeStart
import io.github.thyselfapp.storage.escapeLoneSurrogates
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

// The sessions inside a backup, version 1. This shape is for good: a file made today has to open in every later
// version, whatever the database's own shape becomes. No default values, so every field must be there, and no data
// classes, so toString can't hold what the user wrote. The words are fixed here, not taken from the enum names.

@Serializable
private class SavedSession(
    val id: String,
    @Serializable(with = StrictLong::class) val startedAtMillis: Long,
    @Serializable(with = StrictLong::class) val offsetSeconds: Long,
    val mode: String,
    @Serializable(with = StrictLong::class) val finishedAtMillis: Long?,
    val questions: List<SavedQuestion>,
)

@Serializable
private class SavedQuestion(val question: String, val text: String, val fragments: List<SavedFragment>)

@Serializable
private class SavedFragment(
    val id: String,
    val text: String,
    @Serializable(with = StrictBoolean::class) val chosen: Boolean,
    val answers: List<SavedAnswer>,
    val comesTo: String,
)

@Serializable
private class SavedAnswer(val prompt: String, val promptText: String, val text: String)

/** The library also takes numbers in quotes, and ones like 6e5. */
private object StrictLong : KSerializer<Long> {
    override val descriptor = PrimitiveSerialDescriptor("BackupLong", PrimitiveKind.LONG)

    override fun deserialize(decoder: Decoder): Long {
        val primitive = (decoder as JsonDecoder).decodeJsonElement() as JsonPrimitive
        require(!primitive.isString && wholeNumber.matches(primitive.content))
        return primitive.content.toLong()
    }

    override fun serialize(encoder: Encoder, value: Long) = encoder.encodeLong(value)

    private val wholeNumber = Regex("0|-?[1-9][0-9]*")
}

/** The library also takes true in quotes. */
private object StrictBoolean : KSerializer<Boolean> {
    override val descriptor = PrimitiveSerialDescriptor("BackupBoolean", PrimitiveKind.BOOLEAN)

    override fun deserialize(decoder: Decoder): Boolean {
        val primitive = (decoder as JsonDecoder).decodeJsonElement() as JsonPrimitive
        require(!primitive.isString)
        return primitive.content.toBooleanStrict()
    }

    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeBoolean(value)
}

private val questionWords =
    mapOf(Question.ANXIOUS to "anxious", Question.UPSET to "upset", Question.EXCITED to "excited")
private val modeWords = mapOf(Mode.FULL to "full", Mode.SHORT to "short")

private const val BEFORE = """{"sessions":["""
private const val AFTER = "]}"

/** What a backup held. [bad] is how many sessions in it can't be read, or come a second time. */
class OpenedBackup(val sessions: List<Session>, val bad: Int)

/**
 * The sessions as the bytes to encrypt, oldest first, or null as soon as there are more than [limit]. Each is read
 * back and compared at once, so that a backup nobody can restore isn't found out years later.
 */
internal fun encodeSessions(sessions: List<Session>, limit: Int): ByteArray? {
    require(sessions.distinctBy { it.id }.size == sessions.size) { "Two sessions with one ID" }
    require(sessions.count { it.finishedAt == null } <= 1) { "Two unfinished sessions" }
    val pieces = mutableListOf(BEFORE.encodeToByteArray())
    var size = BEFORE.length + AFTER.length
    for ((i, session) in sessions.sortedBy { it.startedAt }.withIndex()) {
        val text = escapeLoneSurrogates(Json.encodeToString(SavedSession.serializer(), session.toSaved()))
        check(readSession(Json.parseToJsonElement(text)) == session) { "A session doesn't read back the same" }
        val piece = (if (i == 0) text else ",$text").encodeToByteArray()
        size += piece.size
        if (size > limit) return null
        pieces += piece
    }
    pieces += AFTER.encodeToByteArray()
    return ByteArray(size).also { whole ->
        var at = 0
        for (piece in pieces) {
            piece.copyInto(whole, at)
            at += piece.size
        }
    }
}

@Serializable
private class SavedSessions(@Serializable(with = OneAtATime::class) val sessions: OpenedBackup)

/**
 * Reads the list a session at a time. Thousands of sessions as JSON elements, all at once, need several times the
 * memory of the sessions themselves, and a small phone doesn't have it.
 */
private object OneAtATime : KSerializer<OpenedBackup> {
    private val list = ListSerializer(JsonElement.serializer())
    override val descriptor = list.descriptor

    override fun deserialize(decoder: Decoder): OpenedBackup = decoder.decodeStructure(descriptor) {
        val sessions = mutableListOf<Session>()
        val ids = mutableSetOf<String>()
        var count = 0
        while (true) {
            val index = decodeElementIndex(descriptor)
            if (index == CompositeDecoder.DECODE_DONE) break
            count++
            val element = decodeSerializableElement(descriptor, index, JsonElement.serializer())
            val id = (element as? JsonObject)?.get("id").string()
            val again = id != null && !ids.add(id)
            readSession(element)?.takeUnless { again || it.secondUnfinishedIn(sessions) }?.let { sessions += it }
        }
        OpenedBackup(sessions, bad = count - sessions.size)
    }

    private fun Session.secondUnfinishedIn(sessions: List<Session>) =
        finishedAt == null && sessions.any { it.finishedAt == null }

    override fun serialize(encoder: Encoder, value: OpenedBackup) = error("Only for reading")
}

private val outer = Json { ignoreUnknownKeys = true }

/** Null if it isn't an object with a list of sessions. One that can't be read is counted, and the others go on. */
internal fun decodeSessions(bytes: ByteArray): OpenedBackup? = try {
    outer.decodeFromString(SavedSessions.serializer(), bytes.decodeToString(throwOnInvalidSequence = true)).sessions
} catch (_: Exception) {
    // As in parseOrNull.
    null
}

/** Null if it isn't JSON in UTF-8. The library's message quotes what it was reading, so it isn't passed on. */
internal fun parseOrNull(bytes: ByteArray): JsonElement? = try {
    Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true))
} catch (_: Exception) {
    // Not an Error: running out of memory says nothing about the file.
    null
}

private fun readSession(element: JsonElement): Session? = try {
    Json.decodeFromJsonElement(SavedSession.serializer(), element).toSession()
} catch (_: Exception) {
    null
}

private fun Session.toSaved() = SavedSession(
    id = id,
    startedAtMillis = startedAt.toEpochMilliseconds(),
    offsetSeconds = offset.totalSeconds.toLong(),
    mode = modeWords.getValue(mode),
    finishedAtMillis = finishedAt?.toEpochMilliseconds(),
    questions = notes.map { n ->
        SavedQuestion(questionWords.getValue(n.question), n.text, n.fragments.map { it.toSaved() })
    },
)

private fun Fragment.toSaved() =
    SavedFragment(id, text, chosen, answers.map { SavedAnswer(it.promptId, it.promptText, it.text) }, comesTo)

private fun SavedSession.toSession(): Session {
    val (start, offset) = decodeStart(startedAtMillis, offsetSeconds)
    return Session(
        id = id,
        startedAt = start,
        offset = offset,
        mode = modeWords.entries.first { it.value == mode }.key,
        finishedAt = finishedAtMillis?.let(Instant::fromEpochMilliseconds),
        notes = questions.map { q ->
            QuestionNotes(
                questionWords.entries.first { it.value == q.question }.key,
                q.text,
                q.fragments.map { it.toFragment() },
            )
        },
    )
}

private fun SavedFragment.toFragment() =
    Fragment(id, text, chosen, answers.map { Answer(it.prompt, it.promptText, it.text) }, comesTo)
