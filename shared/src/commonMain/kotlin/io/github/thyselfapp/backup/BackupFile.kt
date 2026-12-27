package io.github.thyselfapp.backup

import io.github.thyselfapp.session.Session
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.io.encoding.Base64

// The backup file, version 1, as bolt 6's spec has it. It's for good: every later version has to open it.

/** The largest file that's saved or read, so that nothing is saved that couldn't be restored. */
const val BACKUP_LIMIT_BYTES = 16 * 1024 * 1024

private const val FORMAT = "thyself-backup"
private const val VERSION = "1"
private const val KDF = "PBKDF2-HMAC-SHA256"
private const val CIPHER = "AES-256-GCM"
private const val ITERATIONS = 600_000
private const val MOST_ITERATIONS = 5_000_000
private const val SALT_BYTES = 16
private const val NONCE_BYTES = 12
private const val TAG_BYTES = 16
private const val HEX_DIGITS = "0123456789abcdef"

private val wholeNumber = Regex("[1-9][0-9]*")

/** The bytes of a backup, or null if they'd be more than [BACKUP_LIMIT_BYTES]. They've been decrypted once to check. */
fun writeBackup(sessions: List<Session>, passphrase: String, cipher: BackupCipher): ByteArray? {
    require(passphrase.isNotEmpty()) { "No passphrase" }
    val salt = RandomField(cipher.randomBytes(SALT_BYTES))
    val nonce = RandomField(cipher.randomBytes(NONCE_BYTES))
    val header = Header(ITERATIONS, salt, nonce)
    val before = header.json().encodeToByteArray()
    val room = BACKUP_LIMIT_BYTES - before.size - AFTER.length
    // Base64 makes four characters of every three bytes.
    val plain = encodeSessions(sessions, limit = room / 4 * 3 - TAG_BYTES) ?: return null
    val key = cipher.key(password(passphrase, cipher), salt.bytes, ITERATIONS)
    val encrypted = cipher.encrypt(key, nonce.bytes, header.alsoChecked(), plain)
    val again = cipher.decrypt(key, nonce.bytes, header.alsoChecked(), encrypted)
    check(again.contentEquals(plain)) { "It doesn't open again" }
    val file = ByteArray(before.size + (encrypted.size + 2) / 3 * 4 + AFTER.length)
    before.copyInto(file)
    val end = before.size + Base64.encodeIntoByteArray(encrypted, file, before.size)
    AFTER.encodeToByteArray().copyInto(file, end)
    return file
}

/** What a file turned out to be, before any passphrase. */
sealed interface BackupFile {
    data object NotABackup : BackupFile

    data object Newer : BackupFile

    /** It has everything a backup has, and what's in it still has to be decrypted. */
    class Locked internal constructor(private val header: Header, private val data: String) : BackupFile {
        /** Null if [passphrase] is another one or the file is damaged. Nobody can tell which. */
        fun open(passphrase: String, cipher: BackupCipher): OpenedBackup? =
            // None is saved without one, and Android makes no key of an empty one.
            if (passphrase.isEmpty()) null else decrypt(passphrase, cipher)?.let(::decodeSessions)

        /** On its own, so that the encrypted bytes are gone before the sessions are read. */
        private fun decrypt(passphrase: String, cipher: BackupCipher): ByteArray? {
            val encrypted = data.fromBase64()?.takeIf { it.size >= TAG_BYTES } ?: return null
            val key = cipher.key(password(passphrase, cipher), header.salt.bytes, header.iterations)
            return cipher.decrypt(key, header.nonce.bytes, header.alsoChecked(), encrypted)
        }
    }
}

/** The first thing that fails decides. A newer version is told apart before anything else is asked of the file. */
fun readBackup(bytes: ByteArray): BackupFile {
    val fields = parseOrNull(bytes) as? JsonObject
    val version = fields?.get("version").wholeNumber()
    return when {
        fields?.get("format").string() != FORMAT || version == null -> BackupFile.NotABackup
        version != VERSION -> BackupFile.Newer
        else -> fields?.let(::locked) ?: BackupFile.NotABackup
    }
}

private fun locked(fields: JsonObject): BackupFile.Locked? {
    val header = header(fields)
    val data = fields["data"].string()
    return if (header == null || data == null) null else BackupFile.Locked(header, data)
}

private fun header(fields: JsonObject): Header? {
    val known = fields["kdf"].string() == KDF && fields["cipher"].string() == CIPHER
    val iterations = fields["iterations"].wholeNumber()?.toIntOrNull()?.takeIf { it in ITERATIONS..MOST_ITERATIONS }
    val salt = fields["salt"].random(SALT_BYTES)
    val nonce = fields["nonce"].random(NONCE_BYTES)
    return if (iterations == null || salt == null || nonce == null) {
        null
    } else {
        Header(iterations, salt, nonce).takeIf { known }
    }
}

/** Random bytes, and the Base64 of them that's in the file. */
internal class RandomField(val bytes: ByteArray, val text: String = Base64.encode(bytes))

/** The fields before the data. */
internal class Header(val iterations: Int, val salt: RandomField, val nonce: RandomField) {
    /** Up to where the data starts. No value here has a character that JSON would escape. */
    fun json() =
        """{"format":"$FORMAT","version":$VERSION,"kdf":"$KDF","iterations":$iterations,"salt":"${salt.text}",""" +
            """"cipher":"$CIPHER","nonce":"${nonce.text}","data":""""

    /** What's checked along with the data, so that none of it can be changed unnoticed. */
    fun alsoChecked() = listOf(FORMAT, VERSION, KDF, iterations.toString(), salt.text, CIPHER, nonce.text)
        .joinToString("") { "$it\n" }.encodeToByteArray()
}

private const val AFTER = "\"}"

/** The hexadecimal digits of its UTF-8, so that it doesn't matter how a platform turns other characters into bytes. */
private fun password(passphrase: String, cipher: BackupCipher): CharArray {
    val bytes = cipher.normalise(passphrase).encodeToByteArray()
    val digits = CharArray(bytes.size * 2)
    for ((i, byte) in bytes.withIndex()) {
        val value = byte.toInt() and 0xFF
        digits[i * 2] = HEX_DIGITS[value / HEX_DIGITS.length]
        digits[i * 2 + 1] = HEX_DIGITS[value % HEX_DIGITS.length]
    }
    bytes.fill(0)
    return digits
}

internal fun JsonElement?.string() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonElement?.random(size: Int) =
    string()?.let { text -> text.fromBase64()?.takeIf { it.size == size }?.let { RandomField(it, text) } }

private fun JsonElement?.wholeNumber() =
    (this as? JsonPrimitive)?.takeIf { !it.isString && wholeNumber.matches(it.content) }?.content

private fun String.fromBase64(): ByteArray? = try {
    Base64.decode(this)
} catch (_: IllegalArgumentException) {
    null
}
