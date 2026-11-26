package com.antigravity.remote

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat

class KeepAliveService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_KEEP_ALIVE) {
            SessionStore(this).setKeepAliveEnabled(false)
            sendBroadcast(Intent(ACTION_KEEP_ALIVE_CHANGED).setPackage(packageName))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = NotificationHelper.buildKeepAliveNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NotificationHelper.KEEPALIVE_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NotificationHelper.KEEPALIVE_NOTIFICATION_ID, notification)
        }

        acquireWakeLock()
        SessionStore(this).setKeepAliveEnabled(true)
        sendBroadcast(Intent(ACTION_KEEP_ALIVE_CHANGED).setPackage(packageName))
        return START_STICKY
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AntigravityRemote::KeepAlive").apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
    }

    override fun onDestroy() {
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP_KEEP_ALIVE = "com.antigravity.remote.ACTION_STOP_KEEP_ALIVE"
        const val ACTION_KEEP_ALIVE_CHANGED = "com.antigravity.remote.ACTION_KEEP_ALIVE_CHANGED"

        fun start(context: Context) {
            val intent = Intent(context, KeepAliveService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, KeepAliveService::class.java).apply {
                action = ACTION_STOP_KEEP_ALIVE
            }
            context.startService(intent)
        }
    }
}
