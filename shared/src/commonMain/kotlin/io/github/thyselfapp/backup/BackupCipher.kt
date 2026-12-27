package io.github.thyselfapp.backup

/**
 * The cryptography a backup needs, which each platform has its own of. The file's layout isn't its concern. Only
 * [normalise] is quick enough for the main thread.
 */
interface BackupCipher {
    /** [text] in Unicode's NFC, so that one word typed on two keyboards is one passphrase. */
    fun normalise(text: String): String

    /** [size] bytes nobody can predict. */
    fun randomBytes(size: Int): ByteArray

    /** 32 bytes from PBKDF2 with HMAC-SHA-256. [password] is ASCII, and is wiped. */
    fun key(password: CharArray, salt: ByteArray, iterations: Int): ByteArray

    /** AES-256-GCM, with its 16-byte tag at the end. [alsoChecked] isn't in what comes back, but is under the tag. */
    fun encrypt(key: ByteArray, nonce: ByteArray, alsoChecked: ByteArray, plain: ByteArray): ByteArray

    /** Null if the tag doesn't fit: another key, or something was changed. */
    fun decrypt(key: ByteArray, nonce: ByteArray, alsoChecked: ByteArray, encrypted: ByteArray): ByteArray?
}
