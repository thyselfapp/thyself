package io.github.thyselfapp.backup

import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Version one's file, and ways to change it. */
open class ChangedFile {
    protected val cipher = RememberingCipher()
    protected val good = versionOneFile().decodeToString()

    protected fun read(text: String) = readBackup(text.encodeToByteArray())

    protected fun changed(from: String, to: String): String {
        check(from in good) { from }
        return good.replaceFirst(from, to)
    }

    protected fun assertNotABackup(text: String, why: String) = assertIs<BackupFile.NotABackup>(read(text), why)

    protected fun assertOpensNothing(text: String, why: String) =
        assertNull(locked(text.encodeToByteArray()).open(PASSPHRASE, cipher), why)

    protected fun value(field: String) = assertNotNull(Regex(""""$field":("[^"]*"|\d+)""").find(good)).groupValues[1]

    protected val fields = listOf("format", "version", "kdf", "iterations", "salt", "cipher", "nonce", "data")
}
