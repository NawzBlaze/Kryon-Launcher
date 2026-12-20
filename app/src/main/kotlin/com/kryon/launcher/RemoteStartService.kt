package com.kryon.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * Foreground host for the S3 remote-start gate (SERVER_ARCHITECTURE §4):
 * keeps the MQTT `<inviteToken>/cmd` subscription alive while the launcher
 * is idle, so invited friends can start the owner's server. Started only on
 * explicit user opt-in from the Server dialog; `START_STICKY` so the system
 * restores the gate after a low-memory kill.
 */
class RemoteStartService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Remote start",
                NotificationManager.IMPORTANCE_LOW
            ).apply { setShowBadge(false) }
            manager.createNotificationChannel(channel)
        }
        val tap = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Kryon remote start")
            .setContentText("Invited friends can start your server")
            .setContentIntent(tap)
            .setOngoing(true)
            .build()
        // Must reach startForeground promptly after startForegroundService().
        startForeground(NOTIFICATION_ID, notification)
        (application as KryonApplication).remoteStartGate.start()
        return START_STICKY
    }

    override fun onDestroy() {
        (application as KryonApplication).remoteStartGate.stop()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "remote_start"
        private const val NOTIFICATION_ID = 41
    }
}
