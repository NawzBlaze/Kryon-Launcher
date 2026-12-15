package com.kryon.launcher

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.kryon.launcher.core.auth.TokenProtector
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts sensitive account access tokens using Android Keystore AES-256-GCM.
 *
 * KRY-S8: key creation is serialized twice. An in-process lock stops concurrent threads,
 * and (when [lockDir] is provided) a cross-process file lock stops the launcher and the
 * `:game` process from racing `KeyGenerator.generateKey` on the same alias - a re-generated
 * key would silently invalidate ciphertext written by the losing process. A generation race
 * that slips through anyway is healed by re-reading the existing key, and a key that the
 * system permanently invalidated is deleted and re-created on the next encryption.
 */
class AndroidKeystoreTokenProtector(private val lockDir: File? = null) : TokenProtector {

    private val inProcessKeyLock = Any()

    override fun isProtected(stored: String): Boolean = stored.startsWith(PREFIX)

    override fun protect(plaintext: String): String {
        if (plaintext.isBlank()) return ""
        var key = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        try {
            cipher.init(Cipher.ENCRYPT_MODE, key)
        } catch (e: Exception) {
            // The key material may have been permanently invalidated (e.g. expired
            // or disabled by the system). Delete it and try exactly once more with a
            // fresh key; if that also fails, surface the original failure.
            runCatching { deleteKey() }
            key = getOrCreateKey()
            try {
                cipher.init(Cipher.ENCRYPT_MODE, key)
            } catch (retry: Exception) {
                retry.addSuppressed(e)
                throw retry
            }
        }
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val payload = ByteArray(1 + iv.size + ciphertext.size)
        payload[0] = iv.size.toByte()
        System.arraycopy(iv, 0, payload, 1, iv.size)
        System.arraycopy(ciphertext, 0, payload, 1 + iv.size, ciphertext.size)
        return PREFIX + Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    override fun unprotect(stored: String): String? {
        if (stored.isBlank()) return ""
        if (!isProtected(stored)) return stored
        return runCatching {
            val payload = Base64.decode(stored.removePrefix(PREFIX), Base64.DEFAULT)
            val ivLen = payload[0].toInt() and 0xFF
            if (ivLen <= 0 || payload.size <= 1 + ivLen) return null
            val iv = payload.copyOfRange(1, 1 + ivLen)
            val ciphertext = payload.copyOfRange(1 + ivLen, payload.size)
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun getOrCreateKey(): SecretKey = synchronized(inProcessKeyLock) {
        val lockFile = lockDir?.let { File(it, "kryon-keystore-key.lock") }
        if (lockFile == null) {
            getOrCreateKeyLocked()
        } else {
            lockFile.parentFile?.mkdirs()
            RandomAccessFile(lockFile, "rw").channel.use { channel ->
                channel.lock().use {
                    getOrCreateKeyLocked()
                }
            }
        }
    }

    private fun getOrCreateKeyLocked(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generated = runCatching { generateKey() }.getOrNull()
        if (generated != null) return generated

        // Another thread or process may have created the key between our load() and
        // generateKey(): re-read before treating the failure as fatal.
        val reloaded = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (reloaded.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        error("Android Keystore key generation failed and no existing key is available.")
    }

    private fun deleteKey() {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
    }

    private fun generateKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "kryon_account_token_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFIX = "enc:v1:"
    }
}
