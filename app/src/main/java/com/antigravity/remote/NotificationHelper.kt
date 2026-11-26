package com.antigravity.remote

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object NotificationHelper {
    const val CHANNEL_ALERTS = "antigravity_alerts"
    const val CHANNEL_KEEPALIVE = "antigravity_keepalive"
    const val KEEPALIVE_NOTIFICATION_ID = 1001
    const val EXTRA_NOTIFICATION_URL = "extra_notification_url"
    const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
    const val EXTRA_CHAT_TITLE = "extra_chat_title"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val alertsChannel = NotificationChannel(
            CHANNEL_ALERTS,
            context.getString(R.string.notif_channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_channel_alerts_desc)
            enableVibration(true)
            enableLights(true)
        }

        val keepAliveChannel = NotificationChannel(
            CHANNEL_KEEPALIVE,
            context.getString(R.string.notif_channel_keepalive_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_keepalive_desc)
            setShowBadge(false)
        }

        manager.createNotificationChannel(alertsChannel)
        manager.createNotificationChannel(keepAliveChannel)
    }

    fun showAgentAlert(
        context: Context,
        title: String,
        body: String,
        tag: String,
        targetUrl: String? = null,
        conversationId: String? = null,
        chatTitle: String? = null
    ) {
        ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val notifId = if (tag.isNotBlank()) tag.hashCode() else (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!targetUrl.isNullOrBlank()) {
                putExtra(EXTRA_NOTIFICATION_URL, targetUrl)
            }
            if (!conversationId.isNullOrBlank()) {
                putExtra(EXTRA_CONVERSATION_ID, conversationId)
            }
            if (!chatTitle.isNullOrBlank()) {
                putExtra(EXTRA_CHAT_TITLE, chatTitle)
            }
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val largeIcon = runCatching {
            BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
        }.getOrNull()

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_antigravity)
            .apply { if (largeIcon != null) setLargeIcon(largeIcon) }
            .setContentTitle(title.ifBlank { context.getString(R.string.app_name) })
            .setContentText(body.ifBlank { "يوجد تحديث جديد من Antigravity Remote" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: SecurityException) {
            // Permission may be revoked dynamically on Android 13+
        }
    }

    fun buildKeepAliveNotification(context: Context): Notification {
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, KeepAliveService::class.java).apply {
            action = KeepAliveService.ACTION_STOP_KEEP_ALIVE
        }
        val stopPendingIntent = PendingIntent.getService(
            context,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_KEEPALIVE)
            .setSmallIcon(R.drawable.ic_stat_antigravity)
            .setContentTitle(context.getString(R.string.keepalive_notif_title))
            .setContentText(context.getString(R.string.keepalive_notif_body))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPendingIntent)
            .addAction(0, context.getString(R.string.keepalive_stop), stopPendingIntent)
            .build()
    }
}
