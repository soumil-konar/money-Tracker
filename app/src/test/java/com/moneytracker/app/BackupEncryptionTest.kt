package com.moneytracker.app

import com.moneytracker.app.backup.BackupManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException

class BackupEncryptionTest {

    @Test
    fun `test encrypt and decrypt round trip returns original plaintext`() {
        val originalText = "{\"app\":\"MoneyTracker\",\"accounts\":[{\"name\":\"HDFC Bank\",\"balance\":54200.50}]}"
        val plaintextBytes = originalText.toByteArray(Charsets.UTF_8)
        val passphrase = "SuperSecretStrongPassword123!"

        val encryptedBytes = BackupManager.encryptData(plaintextBytes, passphrase)

        // Ensure encrypted bytes contain the "MTBK" magic header
        assertEquals('M'.code.toByte(), encryptedBytes[0])
        assertEquals('T'.code.toByte(), encryptedBytes[1])
        assertEquals('B'.code.toByte(), encryptedBytes[2])
        assertEquals('K'.code.toByte(), encryptedBytes[3])
        assertEquals(2.toByte(), encryptedBytes[4]) // format version 2
        // Iteration count is stored big-endian right after the version byte.
        assertEquals(
            BackupManager.PBKDF2_ITERATIONS,
            java.nio.ByteBuffer.wrap(encryptedBytes, 5, 4).int,
        )

        val decryptedBytes = BackupManager.decryptData(encryptedBytes, passphrase)
        assertArrayEquals(plaintextBytes, decryptedBytes)
        assertEquals(originalText, String(decryptedBytes, Charsets.UTF_8))
    }

    @Test
    fun `test decrypt with wrong passphrase fails with authentication error`() {
        val plaintext = "Sensitive financial records".toByteArray(Charsets.UTF_8)
        val encrypted = BackupManager.encryptData(plaintext, "CorrectPassword")

        assertThrows(GeneralSecurityException::class.java) {
            BackupManager.decryptData(encrypted, "WrongPassword")
        }
    }

    @Test
    fun `test decrypt with tampered ciphertext fails with authentication error`() {
        val plaintext = "Sensitive financial records".toByteArray(Charsets.UTF_8)
        val encrypted = BackupManager.encryptData(plaintext, "CorrectPassword")

        // Tamper with the last byte (part of ciphertext or authentication tag)
        val tampered = encrypted.clone()
        tampered[tampered.size - 1] = (tampered[tampered.size - 1].toInt() xor 0xFF).toByte()

        assertThrows(GeneralSecurityException::class.java) {
            BackupManager.decryptData(tampered, "CorrectPassword")
        }
    }

    @Test
    fun `test decrypt with invalid magic header throws IllegalArgumentException`() {
        val plaintext = "Test data".toByteArray(Charsets.UTF_8)
        val encrypted = BackupManager.encryptData(plaintext, "Password")

        val invalidMagic = encrypted.clone()
        invalidMagic[0] = 'Z'.code.toByte()

        val ex = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.decryptData(invalidMagic, "Password")
        }
        assertTrue(ex.message!!.contains("header magic mismatch"))
    }

    @Test
    fun `legacy v1 backups still decrypt`() {
        val plaintext = "Legacy ledger".toByteArray(Charsets.UTF_8)
        val passphrase = "oldpass"
        val v1 = buildLegacyV1Backup(plaintext, passphrase)

        assertArrayEquals(plaintext, BackupManager.decryptData(v1, passphrase))
    }

    @Test
    fun `changing the stored iteration count breaks authentication`() {
        val plaintext = "Sensitive financial records".toByteArray(Charsets.UTF_8)
        val encrypted = BackupManager.encryptData(plaintext, "CorrectPassword", 100_000)

        // Rewrite iterations 100,000 -> 100,001 (still inside the accepted range).
        val tampered = encrypted.clone()
        java.nio.ByteBuffer.wrap(tampered, 5, 4).putInt(100_001)

        assertThrows(GeneralSecurityException::class.java) {
            BackupManager.decryptData(tampered, "CorrectPassword")
        }
    }

    @Test
    fun `out of range iteration count is rejected before key derivation`() {
        val encrypted = BackupManager.encryptData("x".toByteArray(), "CorrectPassword", 100_000)
        val tampered = encrypted.clone()
        java.nio.ByteBuffer.wrap(tampered, 5, 4).putInt(1)

        val ex = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.decryptData(tampered, "CorrectPassword")
        }
        assertTrue(ex.message!!.contains("key derivation"))
    }

    /** Builds a backup exactly as format v1 did: magic | 1 | salt | iv | ciphertext, 10,000 iterations. */
    private fun buildLegacyV1Backup(plaintext: ByteArray, passphrase: String): ByteArray {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val keySpec = javax.crypto.spec.PBEKeySpec(passphrase.toCharArray(), salt, 10_000, 256)
        val key = javax.crypto.spec.SecretKeySpec(
            javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(keySpec).encoded,
            "AES",
        )
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key, javax.crypto.spec.GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(plaintext)
        return byteArrayOf('M'.code.toByte(), 'T'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte(), 1) +
            salt + iv + ciphertext
    }

    @Test
    fun `test decrypt with truncated file throws IllegalArgumentException`() {
        val tinyBytes = byteArrayOf(1, 2, 3)
        val ex = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.decryptData(tinyBytes, "Password")
        }
        assertTrue(ex.message!!.contains("size too small"))
    }
}
