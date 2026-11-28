package com.moneytracker.app.data.local

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Result of reading a secure value.
 * - [Value]: decrypted (or legacy plaintext) value.
 * - [Missing]: nothing stored for the key.
 * - [Unreadable]: a value is stored but could not be decrypted (for example after the
 *   Keystore key was invalidated). The user must enter it again.
 */
sealed class SecureRead {
    data class Value(val value: String) : SecureRead()
    data object Missing : SecureRead()
    data object Unreadable : SecureRead()
}

/**
 * AES-256-GCM encrypted storage for sensitive credentials (API key, Gmail App Password),
 * backed by an Android Keystore key, with automatic migration of legacy plaintext values.
 *
 * Fails closed: if encryption is not possible, nothing is written (plaintext is never stored),
 * and an undecryptable value is reported as [SecureRead.Unreadable] instead of silently
 * turning into an empty string.
 */
class SecurePreferencesHelper(
    context: Context,
    prefsName: String,
) {
    private val rawPrefs: SharedPreferences = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    companion object {
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "money_tracker_master_key"
        private const val AES_GCM_NO_PADDING = "AES/GCM/NoPadding"
        private const val IV_SIZE_BYTES = 12
        private const val TAG_SIZE_BITS = 128
        private const val GCM_TAG_BYTES = 16
        private const val ENCRYPTED_PREFIX = "enc:v1:"
    }

    private fun getOrCreateSecretKey(): SecretKey? = runCatching {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) {
            (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        } else {
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        }
    }.getOrNull()

    /** Returns the encrypted form, or null when encryption is not possible. */
    private fun encryptString(plaintext: String): String? {
        val secretKey = getOrCreateSecretKey() ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(AES_GCM_NO_PADDING)
            val iv = ByteArray(IV_SIZE_BYTES).also { SecureRandom().nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(TAG_SIZE_BITS, iv))
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val buffer = ByteBuffer.allocate(iv.size + ciphertext.size)
            buffer.put(iv)
            buffer.put(ciphertext)
            ENCRYPTED_PREFIX + Base64.encodeToString(buffer.array(), Base64.NO_WRAP)
        }.getOrNull()
    }

    /** Returns the plaintext, or null when the stored ciphertext cannot be decrypted. */
    private fun decryptString(storedValue: String): String? {
        val secretKey = getOrCreateSecretKey() ?: return null
        return runCatching {
            val bytes = Base64.decode(storedValue.removePrefix(ENCRYPTED_PREFIX), Base64.NO_WRAP)
            require(bytes.size >= IV_SIZE_BYTES + GCM_TAG_BYTES)
            val buffer = ByteBuffer.wrap(bytes)
            val iv = ByteArray(IV_SIZE_BYTES).also { buffer.get(it) }
            val ciphertext = ByteArray(buffer.remaining()).also { buffer.get(it) }
            val cipher = Cipher.getInstance(AES_GCM_NO_PADDING)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_SIZE_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    fun read(key: String): SecureRead {
        val raw = rawPrefs.getString(key, null)
        if (raw.isNullOrBlank()) return SecureRead.Missing
        if (!raw.startsWith(ENCRYPTED_PREFIX)) {
            // Legacy plaintext from an older version: migrate it. If encryption is not possible,
            // leave it as is rather than losing the user's credential.
            encryptString(raw)?.let { rawPrefs.edit().putString(key, it).apply() }
            return SecureRead.Value(raw)
        }
        return decryptString(raw)?.let { SecureRead.Value(it) } ?: SecureRead.Unreadable
    }

    /**
     * Encrypts and stores [value]. A blank value removes the key. Returns false, and writes
     * nothing, when the value could not be encrypted.
     */
    fun putSecureString(key: String, value: String): Boolean {
        if (value.isBlank()) {
            remove(key)
            return true
        }
        val encrypted = encryptString(value) ?: return false
        rawPrefs.edit().putString(key, encrypted).apply()
        return true
    }

    fun remove(key: String) {
        rawPrefs.edit().remove(key).apply()
    }
}
