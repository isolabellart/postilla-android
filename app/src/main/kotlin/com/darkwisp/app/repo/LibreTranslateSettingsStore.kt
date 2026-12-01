package com.darkwisp.app.repo

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * User-configurable LibreTranslate endpoint and optional API key.
 * The endpoint is ordinary configuration; the API key is stored encrypted.
 */
class LibreTranslateSettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val encryptedPrefs: SharedPreferences by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            SECRET_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun getServerUrl(): String =
        prefs.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL) ?: DEFAULT_SERVER_URL

    fun setServerUrl(value: String) {
        val normalized = normalizeServerUrl(value)
        prefs.edit().putString(KEY_SERVER_URL, normalized).apply()
    }

    fun getApiKey(): String? = encryptedPrefs.getString(KEY_API_KEY, null)

    fun saveApiKey(value: String) {
        if (value.isBlank()) clearApiKey()
        else encryptedPrefs.edit().putString(KEY_API_KEY, value.trim()).apply()
    }

    fun clearApiKey() {
        encryptedPrefs.edit().remove(KEY_API_KEY).apply()
    }

    companion object {
        // Public community mirror listed by LibreTranslate. Availability and rate limits
        // are controlled by its operator; the endpoint remains editable by the user.
        const val DEFAULT_SERVER_URL = "https://translate.cutie.dating"
        private const val PREFS_NAME = "wisp_libretranslate_settings"
        private const val SECRET_PREFS_NAME = "wisp_libretranslate_secrets"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_API_KEY = "api_key"

        fun normalizeServerUrl(value: String): String {
            val normalized = value.trim().trimEnd('/')
            require(normalized.startsWith("https://", ignoreCase = true)) {
                "LibreTranslate server must use HTTPS."
            }
            require(normalized.length <= 512) { "LibreTranslate server address is too long." }
            return normalized
        }
    }
}
