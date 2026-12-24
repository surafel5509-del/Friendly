package app.friendly.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Small AES/GCM string store. Keys stay in Android Keystore; only ciphertext is in preferences. */
@Singleton
class KeystoreCrypto @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("friendly_secure_values", Context.MODE_PRIVATE)
    private val keyStore: KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Synchronized
    fun putString(key: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val combined = iv + encrypted
        preferences.edit().putString(key, Base64.encodeToString(combined, Base64.NO_WRAP)).apply()
    }

    @Synchronized
    fun getString(key: String): String? {
        val encoded = preferences.getString(key, null) ?: return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            require(combined.size > 12) { "Invalid encrypted value" }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, combined, 0, 12))
            String(cipher.doFinal(combined, 12, combined.size - 12), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun remove(key: String) {
        preferences.edit().remove(key).apply()
    }

    private fun secretKey() = keyStore.getKey(KEY_ALIAS, null)?.let { it as javax.crypto.SecretKey }
        ?: createKey().also { keyStore.getKey(KEY_ALIAS, null) as javax.crypto.SecretKey }

    private fun createKey(): javax.crypto.SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "friendly_secure_storage_v1"
    }
}
