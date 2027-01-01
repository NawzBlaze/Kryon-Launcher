package com.kryon.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Keeps long Java/engine setup downloads alive when the screen locks or the
 * launcher leaves the foreground.
 *
 * The manifest declares FOREGROUND_SERVICE and FOREGROUND_SERVICE_SPECIAL_USE
 * for this service; on the low-RAM phones Kryon targets, a multi-hundred-MB
 * install in a plain viewModelScope coroutine was routinely killed by the LMK
 * or battery saver, which the player only saw as "the install failed by itself".
 *
 * Progress is reported through [update]; cancelling or finishing the setup
 * calls [stop], so no notification is ever left behind.
 */
class DownloadForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            // Null the handler first: cancelRuntimeSetup() also calls stop(), so this
            // must not recurse back into the notification's Cancel action.
            val handler = cancelHandler
            cancelHandler = null
            handler?.invoke()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val text = intent?.getStringExtra(EXTRA_TEXT) ?: "Setting up Java & graphics engine..."
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, -1) ?: -1
        startForeground(NOTIFICATION_ID, buildNotification(text, progress))
        return START_NOT_STICKY
    }

    private fun buildNotification(text: String, progress: Int): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Setup & downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Java and graphics engine setup progress" }
            (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                ?.createNotificationChannel(channel)
        }
        val launchIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_kryon)
            .setContentTitle("Kryon setup")
            .setContentText(text)
            .setContentIntent(launchIntent)
            .addAction(0, "Cancel setup", cancelIntent)
            .apply {
                if (progress in 0..100) setProgress(100, progress, false)
            }
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        /** Active setup's cancel callback, registered for the notification action only. */
        @Volatile
        private var cancelHandler: (() -> Unit)? = null

        fun setCancelHandler(handler: (() -> Unit)?) {
            cancelHandler = handler
        }

        private const val CHANNEL_ID = "kryon_setup"
        private const val NOTIFICATION_ID = 4291
        private const val ACTION_STOP = "com.kryon.launcher.SETUP_CANCEL"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_PROGRESS = "progress"
        private val PERCENT = Regex("\\((\\d{1,3})%\\)")

        fun start(context: Context, text: String) {
            ContextCompat.startForegroundService(context, baseIntent(context, text))
        }

        fun update(context: Context, text: String, progress: Int = -1) {
            ContextCompat.startForegroundService(context, baseIntent(context, text, progress))
        }

        /** Best-effort percentage from the manager's "(... MB (NN%))" status text. */
        fun progressFromStatus(status: String): Int {
            return PERCENT.find(status)?.groupValues?.get(1)?.toIntOrNull()
                ?.coerceIn(0, 100) ?: -1
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, DownloadForegroundService::class.java).setAction(ACTION_STOP))
            }
        }

        private fun baseIntent(context: Context, text: String, progress: Int = -1): Intent =
            Intent(context, DownloadForegroundService::class.java)
                .putExtra(EXTRA_TEXT, text)
                .putExtra(EXTRA_PROGRESS, progress)
    }
}
