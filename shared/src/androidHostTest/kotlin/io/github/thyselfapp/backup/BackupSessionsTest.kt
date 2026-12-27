package io.github.thyselfapp.backup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** What's inside the encrypted part, and what's made of a session that isn't right. */
@Suppress("MagicNumber") // Sizes and positions that only this uses.
class BackupSessionsTest {
    private fun encoded(vararg ids: String): String {
        val sessions = versionOneSessions.filter { it.id in ids }
        return assertNotNull(encodeSessions(sessions, Int.MAX_VALUE)).decodeToString()
    }

    private val full = encoded("v1-full")

    private fun decode(text: String) = assertNotNull(decodeSessions(text.encodeToByteArray()))

    private fun session(json: String) = json.removePrefix("""{"sessions":[""").removeSuffix("]}")

    private fun list(vararg sessions: String) = """{"sessions":[${sessions.joinToString(",")}]}"""

    @Test
    fun theFieldsAreAsTheSpecHasThem() {
        val text = """{"sessions":[{"id":"v1-unfinished","startedAtMillis":1796882400000,"offsetSeconds":0,""" +
            """"mode":"full","finishedAtMillis":null,"questions":[""" +
            """{"question":"anxious","text":"What am I presently anxious about?","fragments":[]},""" +
            """{"question":"upset","text":"What am I presently upset about?","fragments":[]},""" +
            """{"question":"excited","text":"What am I presently excited about?","fragments":[""" +
            """{"id":"e1","text":"the lake","chosen":true,"answers":[{"prompt":"excited_missing","promptText":""" +
            """"This exciting thing holds a clue to what is missing in your life; what might be missing?",""" +
            """"text":"Days outdoors."}],"comesTo":""}]}]}]}"""
        assertEquals(text, encoded("v1-unfinished"))
        assertEquals(true, "half an emoji \\ud83d and" in full)
    }

    @Test
    fun aSessionThatIsntRightIsCountedAndTheOthersGoOn() {
        val good = session(encoded("v1-empty"))
        val changes = mapOf(
            "a missing field" to ("\"mode\":\"full\"," to ""),
            "a field more" to ("\"mode\":" to "\"mood\":\"fine\",\"mode\":"),
            "another mode" to ("\"mode\":\"full\"" to "\"mode\":\"long\""),
            "another question" to ("\"question\":\"upset\"" to "\"question\":\"bored\""),
            "a question twice" to ("\"question\":\"upset\"" to "\"question\":\"anxious\""),
            "a number in quotes" to ("\"offsetSeconds\":46800" to "\"offsetSeconds\":\"46800\""),
            "a number with an exponent" to ("\"offsetSeconds\":46800" to "\"offsetSeconds\":468e2"),
            "an impossible offset" to ("\"offsetSeconds\":46800" to "\"offsetSeconds\":468000"),
            "an offset past an int" to ("\"offsetSeconds\":46800" to "\"offsetSeconds\":4294967296"),
            "a start past a long" to ("\"startedAtMillis\":" to "\"startedAtMillis\":9999999"),
            "a boolean in quotes" to ("\"chosen\":true" to "\"chosen\":\"true\""),
            "a text that's a number" to ("\"comesTo\":\"\"" to "\"comesTo\":1"),
            "a text that's null" to ("\"comesTo\":\"\"" to "\"comesTo\":null"),
            "a fragment ID twice" to ("\"id\":\"a2\"" to "\"id\":\"a1\""),
        )
        for ((what, change) in changes) {
            val (from, to) = change
            assertEquals(true, from in full, what)
            val opened = decode(list(session(full).replaceFirst(from, to), good))
            assertEquals(1, opened.bad, what)
            assertEquals(listOf("v1-empty"), opened.sessions.map { it.id }, what)
        }
        for (other in listOf("null", "1", "[]", "\"text\"")) assertEquals(1, decode(list(other, good)).bad, other)
    }

    @Test
    fun anIdOrAnUnfinishedOneASecondTimeIsCounted() {
        val one = session(full)
        assertEquals(1, decode(list(one, one)).bad)
        assertEquals(1, decode(list(one, one)).sessions.size)
        val unfinished = session(encoded("v1-unfinished"))
        val opened = decode(list(unfinished, unfinished.replace("v1-unfinished", "another"), one))
        assertEquals(1, opened.bad)
        assertEquals(listOf("v1-unfinished", "v1-full"), opened.sessions.map { it.id })
        assertEquals(2, decode(list(one.replace("\"full\"", "\"long\""), one)).bad)
    }

    @Test
    fun withoutAListOfSessionsThereIsNothing() {
        for (text in listOf("", "[]", "{}", """{"sessions":{}}""", """{"sessions":null}""", """{"sessions":[""")) {
            assertNull(decodeSessions(text.encodeToByteArray()), text)
        }
        assertNull(decodeSessions(byteArrayOf(0x7B, -1, 0x7D)))
    }

    @Test
    fun moreThanTheLimitIsNull() {
        val size = full.encodeToByteArray().size
        val sessions = versionOneSessions.filter { it.id == "v1-full" }
        assertEquals(size, encodeSessions(sessions, size)?.size)
        assertNull(encodeSessions(sessions, size - 1))
    }
}
