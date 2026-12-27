package io.github.thyselfapp.backup

import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** With the platform's own `javax.crypto`, and nothing else. */
class AndroidBackupCipher : BackupCipher {
    override fun normalise(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

    override fun randomBytes(size: Int) = ByteArray(size).also { SecureRandom().nextBytes(it) }

    override fun key(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        password.fill(' ')
        try {
            return SecretKeyFactory.getInstance("PBKDF2withHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    override fun encrypt(key: ByteArray, nonce: ByteArray, alsoChecked: ByteArray, plain: ByteArray): ByteArray =
        cipher(Cipher.ENCRYPT_MODE, key, nonce, alsoChecked).doFinal(plain)

    override fun decrypt(key: ByteArray, nonce: ByteArray, alsoChecked: ByteArray, encrypted: ByteArray): ByteArray? =
        try {
            cipher(Cipher.DECRYPT_MODE, key, nonce, alsoChecked).doFinal(encrypted)
        } catch (_: AEADBadTagException) {
            null
        }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, alsoChecked: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            updateAAD(alsoChecked)
        }

    private companion object {
        const val KEY_BITS = 256
        const val TAG_BITS = 128
    }
}
