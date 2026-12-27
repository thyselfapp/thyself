package io.github.thyselfapp.backup

import io.github.thyselfapp.export.frag
import io.github.thyselfapp.export.session
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.MARKER
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What isn't written, and what never shows. */
@Suppress("MagicNumber") // Sizes and positions that only this uses.
class BackupRefusedTest {
    private val cipher = RememberingCipher()

    private fun write(sessions: List<Session>, passphrase: String = PASSPHRASE) =
        assertNotNull(writeBackup(sessions, passphrase, cipher))

    private fun open(bytes: ByteArray, passphrase: String = PASSPHRASE) = locked(bytes).open(passphrase, cipher)

    @Test
    fun oneThatDoesntFitIsNotWritten() {
        fun sized(characters: Int) = listOf(
            session("big", "2026-12-08T07:12:00Z", anxious = listOf(frag("a1", "x".repeat(characters)))),
        )
        val overhead = assertNotNull(encodeSessions(sized(1), Int.MAX_VALUE)).size - 1
        val header = write(sized(1)).decodeToString().substringBefore("\"data\":\"").length + "\"data\":\"\"}".length
        val most = (BACKUP_LIMIT_BYTES - header) / 4 * 3 - 16 - overhead
        val file = write(sized(most))
        assertTrue(file.size in BACKUP_LIMIT_BYTES - 3..BACKUP_LIMIT_BYTES, "${file.size}")
        assertNotNull(open(file))
        val asked = cipher.keysAskedFor
        assertNull(writeBackup(sized(most + 1), PASSPHRASE, cipher))
        assertEquals(asked, cipher.keysAskedFor)
    }

    @Test
    fun twoWithOneIdOrTwoUnfinishedAreNotWritten() {
        val (full, _, unfinished) = versionOneSessions
        assertFailsWith<IllegalArgumentException> { writeBackup(listOf(full, full), PASSPHRASE, cipher) }
        val two = listOf(unfinished, unfinished.copy(id = "other"))
        assertFailsWith<IllegalArgumentException> { writeBackup(two, PASSPHRASE, cipher) }
    }

    @Test
    fun anEmptyPassphraseIsNeverMadeIntoAKey() {
        assertFailsWith<IllegalArgumentException> { writeBackup(versionOneSessions, "", cipher) }
        assertNull(open(versionOneFile(), ""))
        assertEquals(0, cipher.keysAskedFor)
    }

    @Test
    fun aCipherWhoseWorkDoesntOpenIsFoundOutAtOnce() {
        val broken = object : BackupCipher by cipher {
            override fun encrypt(key: ByteArray, nonce: ByteArray, alsoChecked: ByteArray, plain: ByteArray) =
                cipher.encrypt(key, nonce, alsoChecked, plain).also { it[0] = (it[0] + 1).toByte() }
        }
        assertFailsWith<IllegalStateException> { writeBackup(versionOneSessions, PASSPHRASE, broken) }
    }

    @Test
    fun theWordsAndThePassphraseAreInNothingReadable() {
        val sessions = listOf(session(MARKER, "2026-12-08T07:12:00Z", anxious = listOf(frag("a1", MARKER))))
        val file = write(sessions, passphrase = "$MARKER $MARKER")
        assertFalse(file.decodeToString().contains(MARKER))
        val opened = assertNotNull(open(file, "$MARKER $MARKER"))
        assertFalse("$opened ${locked(file)}".contains(MARKER))
        val twice = assertFailsWith<IllegalArgumentException> { writeBackup(sessions + sessions, MARKER, cipher) }
        assertFalse(twice.stackTraceToString().contains(MARKER))
        assertIs<BackupFile.NotABackup>(readBackup("""{"format":"$MARKER""".encodeToByteArray()))
    }
}
