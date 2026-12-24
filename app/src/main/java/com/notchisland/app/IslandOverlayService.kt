package com.notchisland.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager
import androidx.core.app.NotificationCompat

/**
 * Standard overlay service using TYPE_APPLICATION_OVERLAY.
 *
 * Holds zero WakeLocks and runs zero polling loops.
 * Automatically stops if Accessibility overlay mode is active so there is no
 * duplicate window or unnecessary foreground notification.
 */
class IslandOverlayService : Service() {

    private var controller: IslandOverlayController? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val config = IslandConfig.load(this)
        if (!config.enabled ||
            (config.useAccessibilityOverlay && IslandEventBus.isAccessibilityOverlayActive) ||
            !Settings.canDrawOverlays(this)
        ) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification())

        if (controller == null) {
            controller = IslandOverlayController(
                this,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            ).also { it.attach() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        controller?.detach()
        controller = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Dynamic Island Service",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "Keeps the cutout pill visible in standard overlay mode"
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Always-on cutout pill active (low power)")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "notch_island_service"
        private const val NOTIFICATION_ID = 1001

        fun sync(context: Context) {
            val config = IslandConfig.load(context)
            val intent = Intent(context, IslandOverlayService::class.java)
            val shouldRun = config.enabled &&
                Settings.canDrawOverlays(context) &&
                !(config.useAccessibilityOverlay && IslandEventBus.isAccessibilityOverlayActive)

            if (shouldRun) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } else {
                context.stopService(intent)
            }
        }
    }
}
