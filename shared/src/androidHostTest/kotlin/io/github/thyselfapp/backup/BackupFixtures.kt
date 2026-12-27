package io.github.thyselfapp.backup

import io.github.thyselfapp.session.Answer
import io.github.thyselfapp.session.Fragment
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.QuestionNotes
import io.github.thyselfapp.session.Session
import kotlinx.datetime.UtcOffset
import kotlin.test.assertIs
import kotlin.time.Instant

/** The passphrase of version1.json. The é is one character here. */
const val PASSPHRASE = "Invented caf\u00E9 words for a test"

private val whatIsMissing = Answer(
    "excited_missing",
    "This exciting thing holds a clue to what is missing in your life; what might be missing?",
    "Days outdoors.",
)

private fun threeQuestions(anxious: List<Fragment> = emptyList(), excited: List<Fragment> = emptyList()) = listOf(
    QuestionNotes(Question.ANXIOUS, "What am I presently anxious about?", anxious),
    QuestionNotes(Question.UPSET, "What am I presently upset about?", emptyList()),
    QuestionNotes(Question.EXCITED, "What am I presently excited about?", excited),
)

/**
 * What's in version1.json, which has to open in every later version. So neither this list nor that file ever
 * changes, and it takes nothing from other tests. Invented, and made to read as invented.
 */
val versionOneSessions: List<Session> = listOf(
    Session(
        id = "v1-full",
        startedAt = Instant.parse("2026-12-08T07:12:00.123Z"),
        offset = UtcOffset(hours = 13),
        mode = Mode.FULL,
        finishedAt = Instant.parse("2026-12-08T07:32:00.123Z"),
        notes = threeQuestions(
            anxious = listOf(
                Fragment(
                    id = "a1",
                    text = "the leaking tap \uD83D\uDE00",
                    chosen = true,
                    answers = listOf(
                        Answer(
                            "anxious_dangers",
                            "What are the real dangers?",
                            "A \"bigger\" stain,\nthen \\ a plumber.",
                        ),
                        Answer("retired_prompt", "A question from another version?", "Kept."),
                    ),
                    comesTo = "one phone call.",
                ),
                Fragment(
                    id = "a2",
                    text = "half an emoji \uD83D and \u0000 end",
                    chosen = false,
                    answers = listOf(
                        Answer("anxious_steps", "What steps do you need to take?", "Not chosen, but kept."),
                    ),
                    comesTo = "",
                ),
            ),
            excited = listOf(Fragment("e1", "line\u2028break <b>tags</b> $1 %s", true, emptyList(), "")),
        ),
    ),
    Session(
        id = "v1-empty",
        startedAt = Instant.parse("2026-12-09T23:59:59.999Z"),
        offset = UtcOffset(hours = -3, minutes = -30),
        mode = Mode.SHORT,
        finishedAt = Instant.parse("2026-12-10T00:19:59.999Z"),
        notes = threeQuestions(),
    ),
    Session(
        id = "v1-unfinished",
        startedAt = Instant.parse("2026-12-10T06:00:00Z"),
        offset = UtcOffset.ZERO,
        mode = Mode.FULL,
        finishedAt = null,
        notes = threeQuestions(
            excited = listOf(Fragment("e1", "the lake", true, listOf(whatIsMissing), "")),
        ),
    ),
)

/** Android's cipher, which remembers the keys it has made: each takes a while, and a test opens many files. */
class RememberingCipher(private val real: BackupCipher = AndroidBackupCipher()) : BackupCipher by real {
    var keysAskedFor = 0
        private set

    override fun key(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        keysAskedFor++
        val asked = Triple(password.concatToString(), salt.toList(), iterations)
        return made.getOrPut(asked) { real.key(password, salt, iterations) }.copyOf()
    }

    private companion object {
        val made = java.util.concurrent.ConcurrentHashMap<Triple<String, List<Byte>, Int>, ByteArray>()
    }
}

fun locked(bytes: ByteArray) = assertIs<BackupFile.Locked>(readBackup(bytes))

fun versionOneFile(): ByteArray =
    checkNotNull(RememberingCipher::class.java.getResourceAsStream("/testdata/backup/version1.json")) {
        "No version1.json"
    }.readBytes()
