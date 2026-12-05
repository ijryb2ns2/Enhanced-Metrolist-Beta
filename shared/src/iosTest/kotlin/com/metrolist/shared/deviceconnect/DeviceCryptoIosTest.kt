package com.metrolist.shared.deviceconnect

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DeviceCryptoIosTest {
    @Test
    fun sha256AndHmacMatchKnownVectors() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            DeviceCrypto.sha256("abc".encodeToByteArray()).toHex(),
        )
        assertEquals(
            "f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
            DeviceCrypto
                .hmacSha256(
                    "key".encodeToByteArray(),
                    "The quick brown fox jumps over the lazy dog".encodeToByteArray(),
                ).toHex(),
        )
    }

    @Test
    fun hkdfMatchesRfc5869() {
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf",
            DeviceCrypto
                .hkdfSha256(
                    ikm = ByteArray(22) { 0x0b },
                    salt = ByteArray(13) { it.toByte() },
                    info = ByteArray(10) { (0xf0 + it).toByte() },
                ).toHex(),
        )
    }

    @Test
    fun p256KeysInteroperateAndDeriveTheSameSecret() {
        val left = DeviceCrypto.generateEcKeyPair()
        val right = DeviceCrypto.generateEcKeyPair()

        assertTrue(left.publicKeyUncompressed.size > 65)
        assertContentEquals(
            DeviceCrypto.deriveSharedSecret(left.privateKeyPkcs8, right.publicKeyUncompressed),
            DeviceCrypto.deriveSharedSecret(right.privateKeyPkcs8, left.publicKeyUncompressed),
        )
    }

    @Test
    fun aesGcmDecryptsNistKnownAnswerVector() {
        val key = ByteArray(16)
        val iv = ByteArray(12)
        val ciphertext = "0388dace60b6a392f328c2b971b2fe78ab6e47d42cec13bdf53a67b21257bddf".hexToBytes()

        assertContentEquals(
            ByteArray(16),
            DeviceCrypto.aesGcmDecrypt(key, iv + ciphertext, byteArrayOf()),
        )
    }

    @Test
    fun aesGcmRoundTripsWithAssociatedDataAndRejectsTampering() {
        val key = ByteArray(32) { it.toByte() }
        val plaintext = "Metrolist Device Connect on iOS".encodeToByteArray()
        val associatedData = "metrolist-device-connect-v2:STATE:42".encodeToByteArray()
        val encrypted = DeviceCrypto.aesGcmEncrypt(key, plaintext, associatedData)

        assertEquals(12 + plaintext.size + 16, encrypted.size)
        assertContentEquals(plaintext, DeviceCrypto.aesGcmDecrypt(key, encrypted, associatedData))
        assertFailsWith<IllegalArgumentException> {
            DeviceCrypto.aesGcmDecrypt(key, encrypted, "different aad".encodeToByteArray())
        }

        val tampered = encrypted.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        assertFailsWith<IllegalArgumentException> {
            DeviceCrypto.aesGcmDecrypt(key, tampered, associatedData)
        }
    }
}

private fun String.hexToBytes(): ByteArray {
    require(length % 2 == 0)
    return chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

private fun ByteArray.toHex(): String = joinToString("") { it.toUByte().toString(16).padStart(2, '0') }
