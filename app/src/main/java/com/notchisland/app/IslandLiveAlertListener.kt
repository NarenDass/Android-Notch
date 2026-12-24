package com.notchisland.app

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Ultra-lightweight event-driven detector for ColorOS 17 Live Alerts.
 *
 * Does NOT draw any UI, decode any icons/bitmaps, read message text, or poll.
 * Only tracks two booleans so our static black cutout pill hides cleanly while
 * ColorOS 17's native Live Alert (music, calls, timers, recorder, maps) is active—
 * guaranteeing you NEVER see two notches on screen.
 */
class IslandLiveAlertListener : NotificationListenerService() {

    private var mediaSessionManager: MediaSessionManager? = null
    private val trackedControllers = mutableListOf<MediaController>()

    private var mediaPlaying = false
    private var ongoingAlertActive = false

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            rebindControllers(controllers)
            evaluateMediaPlaying()
        }

    private val playbackCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            evaluateMediaPlaying()
        }

        override fun onSessionDestroyed() {
            evaluateMediaPlaying()
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        IslandEventBus.isNotificationListenerActive = true

        mediaSessionManager =
            getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        try {
            val component = ComponentName(this, IslandLiveAlertListener::class.java)
            mediaSessionManager?.addOnActiveSessionsChangedListener(
                sessionsChangedListener,
                component
            )
            rebindControllers(mediaSessionManager?.getActiveSessions(component))
        } catch (_: SecurityException) {
            // Permission revoked mid-flight; ignore safely.
        }

        evaluateMediaPlaying()
        evaluateOngoingAlerts()
    }

    override fun onListenerDisconnected() {
        IslandEventBus.isNotificationListenerActive = false
        clearControllers()
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
        mediaPlaying = false
        ongoingAlertActive = false
        IslandEventBus.updateNativeAlertState(false, false)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName == packageName) return
        evaluateOngoingAlerts()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName == packageName) return
        evaluateOngoingAlerts()
    }

    private fun rebindControllers(controllers: List<MediaController>?) {
        clearControllers()
        controllers?.forEach { controller ->
            try {
                controller.registerCallback(playbackCallback)
                trackedControllers.add(controller)
            } catch (_: Exception) {
            }
        }
    }

    private fun clearControllers() {
        trackedControllers.forEach { controller ->
            try {
                controller.unregisterCallback(playbackCallback)
            } catch (_: Exception) {
            }
        }
        trackedControllers.clear()
    }

    private fun evaluateMediaPlaying() {
        val playing = trackedControllers.any { controller ->
            controller.playbackState?.state == PlaybackState.STATE_PLAYING
        }
        if (playing != mediaPlaying) {
            mediaPlaying = playing
            IslandEventBus.updateNativeAlertState(mediaPlaying, ongoingAlertActive)
        }
    }

    private fun evaluateOngoingAlerts() {
        val active = try {
            activeNotifications?.any { sbn -> isLikelyLiveAlert(sbn) } ?: false
        } catch (_: Exception) {
            false
        }
        if (active != ongoingAlertActive) {
            ongoingAlertActive = active
            IslandEventBus.updateNativeAlertState(mediaPlaying, ongoingAlertActive)
        }
    }

    /**
     * Matches ongoing system/app activities that ColorOS 17 renders as Live Alerts
     * (calls, timers/stopwatch, alarms, navigation, active media transport, screen/voice recording)
     * without hiding for persistent background services like VPNs.
     */
    private fun isLikelyLiveAlert(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName == packageName) return false
        if (!sbn.isOngoing) return false
        val n = sbn.notification ?: return false
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return false

        val category = n.category
        return when (category) {
            Notification.CATEGORY_CALL,
            Notification.CATEGORY_ALARM,
            Notification.CATEGORY_STOPWATCH,
            Notification.CATEGORY_NAVIGATION,
            Notification.CATEGORY_TRANSPORT,
            Notification.CATEGORY_PROGRESS -> true
            else -> {
                // Active chronometer timers (e.g., voice recorder, screen recorder, stopwatch)
                n.extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true
            }
        }
    }
}
