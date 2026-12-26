package com.sanatanai.android.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONException
import org.json.JSONObject

/**
 * Keeps the refresh token on the device, encrypted with an AES-GCM key that lives in the Android
 * Keystore and cannot be exported. The access token is never written anywhere.
 */
class TokenVault(context: Context) : RefreshTokenStore {
    private val prefs = context.applicationContext.getSharedPreferences("session", Context.MODE_PRIVATE)

    @Synchronized
    override fun read(): String? = readSecret(KEY)

    private fun readSecret(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return try {
            decrypt(Base64.decode(stored, Base64.NO_WRAP))
        } catch (e: GeneralSecurityException) {
            clear() // the key was lost (for example after a restore): the token is useless now
            null
        } catch (e: IllegalArgumentException) {
            clear()
            null
        }
    }

    @Synchronized
    override fun write(token: String) = writeSecret(KEY, token)

    private fun writeSecret(key: String, value: String) {
        try {
            prefs.edit().putString(key, Base64.encodeToString(encrypt(value), Base64.NO_WRAP)).commit()
        } catch (e: GeneralSecurityException) {
            // Without a working keystore the session simply will not survive a restart.
            prefs.edit().remove(key).commit()
        }
    }

    @Synchronized
    override fun readProfile(): User? {
        val stored = readSecret(PROFILE) ?: return null
        return try {
            val json = JSONObject(stored)
            User(
                id = json.getString("id"),
                name = json.getString("name"),
                email = json.getString("email"),
                picture = json.getString("picture"),
                locale = json.getString("locale"),
                memories = emptyList(),
            )
        } catch (e: JSONException) {
            null
        }
    }

    @Synchronized
    override fun writeProfile(user: User) {
        val json = JSONObject()
            .put("id", user.id)
            .put("name", user.name)
            .put("email", user.email)
            .put("picture", user.picture)
            .put("locale", user.locale)
        writeSecret(PROFILE, json.toString())
    }

    @Synchronized
    override fun clear() {
        prefs.edit().remove(KEY).remove(PROFILE).commit()
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
    }

    private fun decrypt(data: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES))
        return String(cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES), Charsets.UTF_8)
    }

    private companion object {
        const val KEY = "refresh_token"
        const val PROFILE = "profile"
        const val ALIAS = "sanatan_ai_refresh_token"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
