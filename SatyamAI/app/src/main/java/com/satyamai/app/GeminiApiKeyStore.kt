package com.satyamai.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class GeminiApiKeyStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("secure_gemini_settings", Context.MODE_PRIVATE)

    fun hasKey(): Boolean = preferences.contains(KEY_CIPHER_TEXT)

    fun readKey(): String? {
        return readSecret(KEY_CIPHER_TEXT)
    }

    fun saveSecret(name: String, value: String) {
        require(value.isNotBlank()) { "Secret cannot be empty" }
        val secretKey = secretPreferenceKey(name)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val packed = cipher.iv + encrypted
        check(preferences.edit().putString(secretKey, Base64.encodeToString(packed, Base64.NO_WRAP)).commit()) {
            "Could not save encrypted setting"
        }
    }

    fun readSecret(name: String): String? {
        val stored = preferences.getString(secretPreferenceKey(name), null) ?: return null
        val packed = Base64.decode(stored, Base64.NO_WRAP)
        require(packed.size > GCM_IV_LENGTH) { "Saved API key data is invalid" }
        val iv = packed.copyOfRange(0, GCM_IV_LENGTH)
        val encrypted = packed.copyOfRange(GCM_IV_LENGTH, packed.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_LENGTH, iv))
        return cipher.doFinal(encrypted).toString(Charsets.UTF_8)
    }

    fun saveKey(apiKey: String) {
        saveSecret(KEY_CIPHER_TEXT, apiKey)
    }

    fun deleteKey() {
        deleteSecret(KEY_CIPHER_TEXT)
    }

    fun deleteSecret(name: String) {
        check(preferences.edit().remove(secretPreferenceKey(name)).commit()) { "Could not delete encrypted setting" }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "satyam_gemini_api_key"
        const val KEY_CIPHER_TEXT = "encrypted_api_key"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_LENGTH = 12
        const val GCM_TAG_LENGTH = 128
    }

    private fun secretPreferenceKey(name: String): String {
        require(name.matches(Regex("[a-z_]+"))) { "Invalid encrypted setting name" }
        return if (name == KEY_CIPHER_TEXT) KEY_CIPHER_TEXT else "secret_$name"
    }
}
