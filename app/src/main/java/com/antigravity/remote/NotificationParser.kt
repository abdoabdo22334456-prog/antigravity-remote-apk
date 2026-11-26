package com.antigravity.remote

object NotificationParser {
    val SUPPORTED_BROWSER_PACKAGES = setOf(
        "com.sec.android.app.sbrowser",
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.microsoft.emmx",
        "org.mozilla.firefox",
        "com.brave.browser",
        "com.opera.browser"
    )

    private val UUID_REGEX = Regex(
        """([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})"""
    )

    fun isAntigravityBrowserNotification(
        pkg: String?,
        tag: String?,
        subText: String?
    ): Boolean {
        if (pkg.isNullOrBlank() || pkg !in SUPPORTED_BROWSER_PACKAGES) return false
        val tagHasDomain = tag?.contains("antigravity.google.com", ignoreCase = true) == true
        val subHasDomain = subText?.contains("antigravity.google.com", ignoreCase = true) == true
        return tagHasDomain || subHasDomain
    }

    fun extractConversationId(tag: String?): String? {
        if (tag.isNullOrBlank()) return null
        return UUID_REGEX.find(tag)?.groupValues?.getOrNull(1)
    }
}
