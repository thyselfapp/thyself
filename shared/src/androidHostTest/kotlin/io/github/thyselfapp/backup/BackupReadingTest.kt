package io.github.thyselfapp.backup

import kotlin.test.Test
import kotlin.test.assertIs

/** What a file that isn't quite a backup gives, before any passphrase. */
@Suppress("MagicNumber") // Sizes and positions that only this uses.
class BackupReadingTest : ChangedFile() {
    @Test
    fun otherFilesAreNotBackups() {
        val others = listOf("", " ", "{}", "[]", "null", "1", "\"thyself-backup\"", "[$good]", "$good$good", "# Notes")
        for (text in others) assertNotABackup(text, text.take(20))
        assertIs<BackupFile.NotABackup>(readBackup(byteArrayOf(0x7B, 0x22, -1, 0x22, 0x7D)))
        assertIs<BackupFile.NotABackup>(readBackup(good.encodeToByteArray().copyOf(good.length / 2)))
        assertIs<BackupFile.NotABackup>(readBackup(good.encodeToByteArray().copyOf(good.length - 1)))
    }

    @Test
    fun everyFieldHasToBeThere() {
        for (field in fields) assertNotABackup(changed("\"$field\":", "\"x\":"), field)
    }

    @Test
    fun everyFieldHasToBeOfItsType() {
        for (field in fields) {
            val value = value(field)
            val other = if (value.startsWith("\"")) "1" else "\"$value\""
            for (wrong in listOf(other, "null", "[$value]", "{}")) {
                assertNotABackup(changed("\"$field\":$value", "\"$field\":$wrong"), "$field $wrong")
            }
        }
    }

    @Test
    fun aHigherVersionIsNewerWhateverElseItHas() {
        for (version in listOf("2", "10", "99999999999999999999")) {
            assertIs<BackupFile.Newer>(read(changed("\"version\":1", "\"version\":$version")))
            assertIs<BackupFile.Newer>(read("""{"format":"thyself-backup","version":$version}"""))
        }
        for (version in listOf("0", "-1", "1.0", "1e0", "01", "true")) {
            assertNotABackup(changed("\"version\":1", "\"version\":$version"), version)
        }
        assertNotABackup("""{"format":"another","version":2}""", "another format")
    }

    @Test
    fun theRoundsHaveLimits() {
        for (rounds in listOf("599999", "5000001", "0", "-600000", "6e5", "600000.0", "99999999999999999999")) {
            assertNotABackup(changed("600000", rounds), rounds)
        }
        for (rounds in listOf("600001", "5000000")) {
            assertIs<BackupFile.Locked>(read(changed("600000", rounds)), rounds)
        }
        assertOpensNothing(changed("600000", "600001"), "one round more")
    }

    @Test
    fun saltAndNonceHaveTheirLength() {
        for (field in listOf("salt", "nonce")) {
            val value = value(field)
            for (wrong in listOf("", "AAAA", "****", "A".repeat(64))) {
                assertNotABackup(changed("\"$field\":$value", "\"$field\":\"$wrong\""), "$field $wrong")
            }
        }
    }
}
