package com.sanatanai.android.data

import android.content.Context
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { System, Light, Dark }

/** Small on-device settings. Nothing here is secret. */
class Prefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _language = MutableStateFlow(prefs.getString(LANGUAGE, null)?.takeIf { it == "en" || it == "hi" } ?: deviceLanguage())
    private val _theme = MutableStateFlow(
        runCatching { ThemeMode.valueOf(prefs.getString(THEME, null) ?: "") }.getOrDefault(ThemeMode.System),
    )
    private val _termsAgreed = MutableStateFlow(prefs.getBoolean(TERMS, false))
    private val _deepThink = MutableStateFlow(prefs.getBoolean(DEEP_THINK, false))
    private val _autoUpdate = MutableStateFlow(prefs.getBoolean(AUTO_UPDATE, true))

    /** "en" or "hi". */
    val language: StateFlow<String> = _language.asStateFlow()
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()
    val termsAgreed: StateFlow<Boolean> = _termsAgreed.asStateFlow()
    val deepThink: StateFlow<Boolean> = _deepThink.asStateFlow()

    /** Whether a new stable release is downloaded in the background (on an unmetered network). On by default. */
    val autoUpdate: StateFlow<Boolean> = _autoUpdate.asStateFlow()

    /** When the app last asked GitHub for new releases, in epoch milliseconds. 0 means never. */
    val lastUpdateCheck: Long get() = prefs.getLong(LAST_UPDATE_CHECK, 0L)

    fun setLanguage(value: String) {
        val clean = if (value == "hi") "hi" else "en"
        prefs.edit().putString(LANGUAGE, clean).apply()
        _language.value = clean
    }

    fun setTheme(value: ThemeMode) {
        prefs.edit().putString(THEME, value.name).apply()
        _theme.value = value
    }

    fun setTermsAgreed(value: Boolean) {
        prefs.edit().putBoolean(TERMS, value).apply()
        _termsAgreed.value = value
    }

    fun setDeepThink(value: Boolean) {
        prefs.edit().putBoolean(DEEP_THINK, value).apply()
        _deepThink.value = value
    }

    fun setAutoUpdate(value: Boolean) {
        prefs.edit().putBoolean(AUTO_UPDATE, value).apply()
        _autoUpdate.value = value
    }

    fun setLastUpdateCheck(epochMillis: Long) {
        prefs.edit().putLong(LAST_UPDATE_CHECK, epochMillis).apply()
    }

    private fun deviceLanguage() = if (Locale.getDefault().language == "hi") "hi" else "en"

    private companion object {
        const val LANGUAGE = "language"
        const val THEME = "theme"
        const val TERMS = "terms_agreed"
        const val DEEP_THINK = "deep_think"
        const val AUTO_UPDATE = "auto_update"
        const val LAST_UPDATE_CHECK = "last_update_check"
    }
}
