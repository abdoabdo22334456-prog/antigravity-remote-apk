package com.antigravity.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionConfigTest {

    @Test
    fun `accepts valid https and http qr urls and trims whitespace`() {
        assertEquals(
            "https://antigravity.google.com/remote?token=abc123",
            SessionConfig.normalizeAndValidateUrl("  https://antigravity.google.com/remote?token=abc123 \n")
        )
        assertEquals(
            "http://192.168.1.42:8080/session",
            SessionConfig.normalizeAndValidateUrl("http://192.168.1.42:8080/session")
        )
    }

    @Test
    fun `rejects unsafe or non-http schemes and blank payloads`() {
        assertNull(SessionConfig.normalizeAndValidateUrl(""))
        assertNull(SessionConfig.normalizeAndValidateUrl("   "))
        assertNull(SessionConfig.normalizeAndValidateUrl("javascript:alert(1)"))
        assertNull(SessionConfig.normalizeAndValidateUrl("file:///etc/passwd"))
        assertNull(SessionConfig.normalizeAndValidateUrl("ftp://example.com/file"))
        assertNull(SessionConfig.normalizeAndValidateUrl("not a url at all"))
        assertNull(SessionConfig.normalizeAndValidateUrl("https://"))
    }

    @Test
    fun `sanitizes android webview marker from user agent for google login`() {
        val rawUa =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/UP1A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/126.0.6478.122 Mobile Safari/537.36"
        val cleaned = SessionConfig.sanitizeUserAgent(rawUa)

        assertFalse(cleaned.contains("; wv"))
        assertFalse(cleaned.contains("Version/4.0"))
        assertTrue(cleaned.contains("Chrome/126.0.6478.122"))
        assertTrue(cleaned.contains("Mobile Safari/537.36"))
    }

    @Test
    fun `notification bridge script polyfills document-start browser notification apis`() {
        val js = NotificationBridgeScript.BRIDGE_JS
        assertTrue(js.contains("navigator.permissions"))
        assertTrue(js.contains("ServiceWorkerRegistration.prototype.showNotification"))
        assertTrue(js.contains("DOMContentLoaded"))
        assertTrue(js.contains("window.AntigravityNative"))
        assertTrue(js.contains("HTMLAudioElement.prototype.play"))
        assertTrue(js.contains("onDomAlert"))
        assertTrue(js.contains("dom_approval"))
        assertTrue(js.contains("dom_complete"))
        assertTrue(js.contains("resolveAlertUrl"))
        assertTrue(js.contains("window.location.href"))
    }

    @Test
    fun `rate limiter allows first alert, blocks within cooldown, and allows after cooldown`() {
        assertTrue(SessionConfig.shouldDispatchAlert(0L, 1000L))
        assertFalse(SessionConfig.shouldDispatchAlert(1000L, 5000L, cooldownMs = 8000L))
        assertTrue(SessionConfig.shouldDispatchAlert(1000L, 9000L, cooldownMs = 8000L))
    }

    @Test
    fun `notification parser detects samsung internet and chrome antigravity notifications and extracts uuid`() {
        val samsungTag =
            "p#https://antigravity.google.com/#1agent-finished-e2f690c7-6752-4169-b1aa-b62ee5c906ee-1795716778315"
        assertTrue(
            NotificationParser.isAntigravityBrowserNotification(
                "com.sec.android.app.sbrowser",
                samsungTag,
                "antigravity.google.com"
            )
        )
        assertEquals(
            "e2f690c7-6752-4169-b1aa-b62ee5c906ee",
            NotificationParser.extractConversationId(samsungTag)
        )

        assertTrue(
            NotificationParser.isAntigravityBrowserNotification(
                "com.android.chrome",
                "other-tag",
                "antigravity.google.com"
            )
        )

        assertFalse(
            NotificationParser.isAntigravityBrowserNotification(
                "com.zhiliaoapp.musically",
                samsungTag,
                "antigravity.google.com"
            )
        )
        assertFalse(
            NotificationParser.isAntigravityBrowserNotification(
                "com.sec.android.app.sbrowser",
                "p#https://youtube.com/#123",
                "youtube.com"
            )
        )
    }

    @Test
    fun `open chat script escapes quotes and embeds conversation id and title`() {
        val script = NotificationBridgeScript.buildOpenChatScript(
            "e2f690c7-6752-4169-b1aa-b62ee5c906ee",
            "Integrate \"Remote\" Without App"
        )
        assertTrue(script.contains("e2f690c7-6752-4169-b1aa-b62ee5c906ee"))
        assertTrue(script.contains("""Integrate \"Remote\" Without App"""))
        assertTrue(script.contains("tryFindAndClick"))
    }
}
