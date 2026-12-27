package io.github.thyselfapp.backup

import io.github.thyselfapp.session.Session
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

@Suppress("MagicNumber") // Sizes and positions that only this uses.
class BackupFileTest {
    private val cipher = RememberingCipher()

    private fun write(sessions: List<Session>, passphrase: String = PASSPHRASE) =
        assertNotNull(writeBackup(sessions, passphrase, cipher))

    private fun open(bytes: ByteArray, passphrase: String = PASSPHRASE) = locked(bytes).open(passphrase, cipher)

    @Test
    fun theFileKeptFromVersionOneOpens() {
        val opened = assertNotNull(open(versionOneFile()))
        assertEquals(versionOneSessions, opened.sessions)
        assertEquals(0, opened.bad)
    }

    @Test
    fun everythingComesBackEqualOldestFirst() {
        val file = write(versionOneSessions.reversed())
        File("build/backup-actual").apply { mkdirs() }.resolve("version1.json").writeBytes(file)
        assertEquals(versionOneSessions, assertNotNull(open(file)).sessions)
    }

    @Test
    fun noSessionsAndThreeThousandComeBack() {
        assertEquals(emptyList(), assertNotNull(open(write(emptyList()))).sessions)
        val first = versionOneSessions.first()
        val many = List(3_000) { first.copy(id = "s$it", startedAt = first.startedAt + it.minutes) }
        assertEquals(many, assertNotNull(open(write(many))).sessions)
    }

    @Test
    fun theFieldsAreAsTheSpecHasThem() {
        val text = write(versionOneSessions).decodeToString()
        val b64 = "[A-Za-z0-9+/]"
        val layout = """\{"format":"thyself-backup","version":1,"kdf":"PBKDF2-HMAC-SHA256","iterations":600000,""" +
            """"salt":"$b64{22}==","cipher":"AES-256-GCM","nonce":"$b64{16}","data":"$b64+={0,2}"\}"""
        assertTrue(Regex(layout).matches(text))
    }

    @Test
    fun everyFileHasItsOwnSaltAndNonce() {
        fun fields(file: ByteArray) = Regex(""""(?:salt|nonce)":"([^"]+)"""").findAll(file.decodeToString())
            .map { it.groupValues[1] }.toList()
        val values = fields(write(versionOneSessions)) + fields(write(versionOneSessions))
        assertEquals(4, values.distinct().size)
    }

    @Test
    fun bothFormsOfAnAccentAreOnePassphraseAndNothingElseIs() {
        val file = versionOneFile()
        assertNotNull(open(file, PASSPHRASE.replace("\u00E9", "e\u0301")))
        val others = listOf(
            PASSPHRASE.lowercase(),
            PASSPHRASE.replace("\u00E9", "e"),
            "$PASSPHRASE ",
            PASSPHRASE.replaceFirst(" ", "  "),
            PASSPHRASE.dropLast(1) + "s",
            "",
        )
        for (other in others) assertNull(open(file, other), other)
    }
}
