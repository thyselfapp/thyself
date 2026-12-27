package io.github.thyselfapp.backup

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/** Against published vectors, so that it isn't only this app that agrees with itself. */
@Suppress("MagicNumber") // Sizes and positions that only this uses.
class BackupCipherTest {
    private val cipher = AndroidBackupCipher()

    private fun key(password: String, salt: String, iterations: Int) =
        cipher.key(password.toCharArray(), salt.encodeToByteArray(), iterations).toHexString()

    @Test
    fun pbkdf2MatchesRfc7914() {
        assertEquals("55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc", key("passwd", "salt", 1))
        assertEquals(
            "4ddcd8f60b98be21830cee5ef22701f9641a4418d04c0414aeff08876b34ab56",
            key("Password", "NaCl", 80_000),
        )
    }

    // Test case 16 of McGrew and Viega's "The Galois/Counter Mode of Operation".
    private val key = "feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308".hexToByteArray()
    private val nonce = "cafebabefacedbaddecaf888".hexToByteArray()
    private val also = "feedfacedeadbeeffeedfacedeadbeefabaddad2".hexToByteArray()
    private val plain = (
        "d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a72" +
            "1c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39"
        ).hexToByteArray()
    private val encrypted = (
        "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa" +
            "8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662" +
            "76fc6ece0f4e1768cddf8853bb2d551b"
        ).hexToByteArray()

    @Test
    fun aesGcmMatchesThePublishedCase() {
        assertContentEquals(encrypted, cipher.encrypt(key, nonce, also, plain))
        assertContentEquals(plain, cipher.decrypt(key, nonce, also, encrypted))
    }

    @Test
    fun aChangedBitAnywhereGivesNothingBack() {
        fun ByteArray.changed(at: Int) = copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }
        for (at in encrypted.indices) assertNull(cipher.decrypt(key, nonce, also, encrypted.changed(at)), "$at")
        for (at in also.indices) assertNull(cipher.decrypt(key, nonce, also.changed(at), encrypted), "$at")
        assertNull(cipher.decrypt(key, nonce.changed(0), also, encrypted))
        assertNull(cipher.decrypt(key.changed(0), nonce, also, encrypted))
        assertNull(cipher.decrypt(key, nonce, also, encrypted.copyOf(encrypted.size - 1)))
    }

    @Test
    fun thePasswordGivenIsWiped() {
        val password = "abc".toCharArray()
        cipher.key(password, ByteArray(16), 1)
        assertEquals("   ", password.concatToString())
    }

    @Test
    fun randomBytesDiffer() {
        assertEquals(16, cipher.randomBytes(16).size)
        assertNotEquals(cipher.randomBytes(16).toList(), cipher.randomBytes(16).toList())
    }
}
