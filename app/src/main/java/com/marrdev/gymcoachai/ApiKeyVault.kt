package com.marrdev.gymcoachai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** API Keys BYOK cifradas localmente con Android Keystore; nunca se sincronizan a Firebase. */
class ApiKeyVault(context: Context) {
    private val prefs = context.getSharedPreferences("secure_settings", Context.MODE_PRIVATE)
    private val alias = "gymcoach_openai_key_v1"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    fun save(value: String) = save("openai", value)

    fun save(providerId: String, value: String) {
        val cleaned = value.trim()
        require(cleaned.length >= 20) { "Pega una API Key válida del proveedor seleccionado." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val packed = cipher.iv + cipher.doFinal(cleaned.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(storageKey(providerId), Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    fun read(): String = read("openai")

    fun read(providerId: String): String {
        val stored = prefs.getString(storageKey(providerId), null)
            ?: (if (providerId == "openai") prefs.getString("openai_key", null) else null)
            ?: error("Configura una API Key de ${LocalAiProvider.fromId(providerId).label} en Ajustes.")
        val packed = Base64.decode(stored, Base64.NO_WRAP)
        val iv = packed.copyOfRange(0, 12)
        val encrypted = packed.copyOfRange(12, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    fun hasKey(): Boolean = hasKey("openai")
    fun hasKey(providerId: String): Boolean = prefs.contains(storageKey(providerId)) ||
        (providerId == "openai" && prefs.contains("openai_key"))
    fun delete(providerId: String) { prefs.edit().remove(storageKey(providerId)).apply() }

    /** Elimina todas las claves cifradas al cerrar sesión o borrar la cuenta. */
    fun clear() {
        prefs.edit().clear().apply()
        runCatching {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (store.containsAlias(alias)) store.deleteEntry(alias)
        }
    }

    private fun storageKey(providerId: String) = "api_key_${providerId.lowercase()}"
}
