package com.antigravity.remote

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class AntigravityNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return

        val notification = sbn.notification ?: return
        val extras = notification.extras
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()

        if (!NotificationParser.isAntigravityBrowserNotification(sbn.packageName, sbn.tag, subText)) {
            return
        }

        // Remove the browser notification (both child alert and group summary) immediately
        cancelNotification(sbn.key)

        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
            return
        }

        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val conversationId = NotificationParser.extractConversationId(sbn.tag)
        val targetUrl = SessionStore(this).getLastUrl() ?: SessionConfig.DEFAULT_REMOTE_URL

        NotificationHelper.showAgentAlert(
            context = this,
            title = title,
            body = body,
            tag = conversationId ?: sbn.tag.orEmpty(),
            targetUrl = targetUrl,
            conversationId = conversationId,
            chatTitle = title
        )
    }
}
