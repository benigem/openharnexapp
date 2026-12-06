package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedBlob(
    val ciphertextBase64: String,
    val ivBase64: String,
    val hint: String
)

class AndroidCryptoVault(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("openharnex_vault_meta", Context.MODE_PRIVATE)
    private val keyAlias = "openharnex_master_aes_key"

    private fun getOrCreateKey(): SecretKey {
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore")
            ks.load(null)
            val existing = ks.getKey(keyAlias, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            keyGen.init(
                KeyGenParameterSpec.Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            return keyGen.generateKey()
        } catch (_: Throwable) {
            // Fallback for JVM/Robolectric test environments without AndroidKeyStore daemon
            val stored = prefs.getString("fallback_key_b64", null)
            val bytes = if (stored != null) {
                Base64.decode(stored, Base64.NO_WRAP)
            } else {
                ByteArray(32).also {
                    SecureRandom().nextBytes(it)
                    prefs.edit().putString("fallback_key_b64", Base64.encodeToString(it, Base64.NO_WRAP)).apply()
                }
            }
            return SecretKeySpec(bytes, "AES")
        }
    }

    fun encrypt(plaintext: String): EncryptedBlob {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        return EncryptedBlob(
            ciphertextBase64 = Base64.encodeToString(encrypted, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
            hint = maskApiKey(plaintext)
        )
    }

    fun decrypt(ciphertextBase64: String, ivBase64: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(128, Base64.decode(ivBase64, Base64.NO_WRAP))
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), spec)
        val plain = cipher.doFinal(Base64.decode(ciphertextBase64, Base64.NO_WRAP))
        return String(plain, Charsets.UTF_8)
    }

    fun hashPassword(password: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val spec = PBEKeySpec(password.toCharArray(), salt, 65_536, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val hash = factory.generateSecret(spec).encoded
        return "pbkdf2$" +
            Base64.encodeToString(salt, Base64.NO_WRAP) + "$" +
            Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    fun verifyPassword(password: String, stored: String): Boolean {
        val parts = stored.split('$')
        if (parts.size != 3 || parts[0] != "pbkdf2") return false
        val salt = Base64.decode(parts[1], Base64.NO_WRAP)
        val expected = Base64.decode(parts[2], Base64.NO_WRAP)
        val spec = PBEKeySpec(password.toCharArray(), salt, 65_536, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val actual = factory.generateSecret(spec).encoded
        return MessageDigest.isEqual(expected, actual)
    }

    companion object {
        fun maskApiKey(apiKey: String): String {
            val trimmed = apiKey.trim()
            if (trimmed.length <= 8) return "••••" + trimmed.takeLast(2)
            return "${trimmed.take(4)}••••${trimmed.takeLast(4)}"
        }

        fun redactSecrets(text: String, secrets: List<String>): String {
            var out = text
            for (s in secrets) {
                if (s.length >= 6) {
                    out = out.replace(s, "[REDACTED_KEY]")
                }
            }
            return out
        }
    }
}
