package com.pocketledger.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The user's own API keys and mailbox password, encrypted at rest with an AES-256-GCM
 * key held in the Android Keystore (hardware-backed where available). The
 * ciphertext lives in private SharedPreferences; plaintext keys exist only
 * in memory while a request is made. Keys are never exported in backups.
 */
class AiKeys(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(provider: AiProvider): String? = get(provider.name.lowercase())
    fun set(provider: AiProvider, key: String) = set(provider.name.lowercase(), key)
    fun clear(provider: AiProvider) = clear(provider.name.lowercase())

    /** Any other secret by name: a chat provider's key, or the mailbox address and password. */
    fun get(name: String): String? {
        val stored = prefs.getString("ai_key_$name", null) ?: return null
        return runCatching { decrypt(stored) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun set(name: String, key: String) {
        val trimmed = key.trim()
        if (trimmed.isBlank()) { clear(name); return }
        prefs.edit().putString("ai_key_$name", encrypt(trimmed)).apply()
    }

    fun clear(name: String) {
        prefs.edit().remove("ai_key_$name").apply()
    }

    fun hasAny(): Boolean =
        AiProvider.entries.any { get(it) != null }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(ciphertext, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val (ivB64, dataB64) = stored.split(":", limit = 2)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(
            Cipher.DECRYPT_MODE, secretKey(),
            GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP)),
        )
        return String(cipher.doFinal(Base64.decode(dataB64, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    companion object {
        private const val PREFS = "pocketledger_ai_keys"
        private const val ALIAS = "pocketledger_ai_keys_aes"
        private const val TRANSFORM = "AES/GCM/NoPadding"

        /** "AIza••••••3f9a" style masked display; never reveals the middle. */
        fun mask(key: String): String {
            val k = key.trim()
            if (k.length <= 8) return "••••••••"
            return k.take(4) + "••••••" + k.takeLast(4)
        }
    }
}
