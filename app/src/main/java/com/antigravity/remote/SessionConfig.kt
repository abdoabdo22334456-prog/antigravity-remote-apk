package com.antigravity.remote

import android.content.Context
import java.net.URI

object SessionConfig {
    const val DEFAULT_REMOTE_URL = "https://antigravity.google.com"

    fun normalizeAndValidateUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        if (uri.host.isNullOrBlank()) return null

        return trimmed
    }

    fun sanitizeUserAgent(defaultUa: String): String {
        return defaultUa
            .replace("; wv)", ")")
            .replace("; wv", "")
            .replace(Regex("""Version/\d+(\.\d+)?\s*"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
    }

    fun shouldDispatchAlert(lastSentMs: Long, nowMs: Long, cooldownMs: Long = 8000L): Boolean {
        if (lastSentMs <= 0L) return true
        return (nowMs - lastSentMs) >= cooldownMs
    }
}

class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLastUrl(): String? = prefs.getString(KEY_LAST_URL, null)

    fun saveLastUrl(url: String) {
        prefs.edit().putString(KEY_LAST_URL, url).apply()
    }

    fun isKeepAliveEnabled(): Boolean = prefs.getBoolean(KEY_KEEP_ALIVE, false)

    fun setKeepAliveEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_ALIVE, enabled).apply()
    }

    companion object {
        private const val PREFS_NAME = "antigravity_remote_prefs"
        private const val KEY_LAST_URL = "last_url"
        private const val KEY_KEEP_ALIVE = "keep_alive_enabled"
    }
}
