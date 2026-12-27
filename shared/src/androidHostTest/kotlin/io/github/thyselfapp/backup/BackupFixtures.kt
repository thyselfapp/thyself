package io.github.thyselfapp.backup

import io.github.thyselfapp.export.answer
import io.github.thyselfapp.export.dangers
import io.github.thyselfapp.export.frag
import io.github.thyselfapp.export.missing
import io.github.thyselfapp.export.session
import io.github.thyselfapp.export.steps
import io.github.thyselfapp.session.Answer
import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Session
import kotlinx.datetime.UtcOffset
import kotlin.test.assertIs

/** The passphrase of version1.json. The é is one character here. */
const val PASSPHRASE = "Invented caf\u00E9 words for a test"

/**
 * What's in version1.json, which has to open in every later version. So neither this list nor that file ever
 * changes. Invented, and made to read as invented.
 */
val versionOneSessions: List<Session> = listOf(
    session(
        id = "v1-full",
        startedAt = "2026-12-08T07:12:00.123Z",
        offset = UtcOffset(hours = 13),
        anxious = listOf(
            frag(
                "a1",
                "the leaking tap \uD83D\uDE00",
                chosen = true,
                answers = listOf(
                    answer(dangers, "A \"bigger\" stain,\nthen \\ a plumber."),
                    Answer("retired_prompt", "A question from another version?", "Kept."),
                ),
                comesTo = "one phone call.",
            ),
            frag("a2", "half an emoji \uD83D and \u0000 end", answers = listOf(answer(steps, "Not chosen, but kept."))),
        ),
        excited = listOf(frag("e1", "line\u2028break <b>tags</b> $1 %s", chosen = true)),
    ),
    session("v1-empty", "2026-12-09T23:59:59.999Z", Mode.SHORT, UtcOffset(hours = -3, minutes = -30)),
    session(
        id = "v1-unfinished",
        startedAt = "2026-12-10T06:00:00Z",
        finished = false,
        excited = listOf(frag("e1", "the lake", chosen = true, answers = listOf(answer(missing, "Days outdoors.")))),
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
