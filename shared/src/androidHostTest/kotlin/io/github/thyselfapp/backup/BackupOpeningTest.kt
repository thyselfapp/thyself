package io.github.thyselfapp.backup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** What a changed file gives with the right passphrase. */
@Suppress("MagicNumber") // Sizes and positions that only this uses.
class BackupOpeningTest : ChangedFile() {
    @Test
    fun aChangeInAnyFieldOpensNothing() {
        for (field in listOf("salt", "nonce", "data")) {
            val value = value(field)
            val first = if (value[1] == 'A') 'B' else 'A'
            assertOpensNothing(changed("\"$field\":\"${value[1]}", "\"$field\":\"$first"), field)
        }
        for (field in listOf("format", "kdf", "cipher")) {
            assertNotABackup(changed("\"$field\":\"", "\"$field\":\"x"), field)
        }
    }

    @Test
    fun dataThatCantBeEncryptedSessionsOpensNothing() {
        for (data in listOf("", "AAAA", "not base64!", value("data").trim('"').dropLast(4))) {
            assertOpensNothing(changed(value("data"), "\"$data\""), data.take(20))
        }
        assertEquals(
            0,
            RememberingCipher().also {
                locked(changed(value("data"), "\"\"").encodeToByteArray()).open("a", it)
            }.keysAskedFor,
        )
    }

    @Test
    fun aFieldMoreIsIgnoredAndOfTwoTheLastCounts() {
        assertNotNull(locked(changed("{", """{"note":[1,{"a":null}],""").encodeToByteArray()).open(PASSPHRASE, cipher))
        val salt = value("salt")
        val other = "\"${"A".repeat(22)}==\""
        assertNotNull(locked(changed("{", """{"salt":$other,""").encodeToByteArray()).open(PASSPHRASE, cipher))
        assertOpensNothing(changed("\"salt\":$salt", "\"salt\":$salt,\"salt\":$other"), "a second salt")
    }

    @Test
    fun whatJsonAllowsOutsideTheValuesChangesNothing() {
        val spaced = good.replace(",\"", ",\n  \"").replaceFirst("AES-256-GCM", "AES\\u002d256-GCM")
        assertNotNull(locked(spaced.encodeToByteArray()).open(PASSPHRASE, cipher))
    }
}
