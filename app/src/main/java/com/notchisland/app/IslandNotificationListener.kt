package com.notchisland.app

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.content.ContextCompat

/**
 * Fully event-driven source feeding the Dynamic Island pill:
 * - Notifications via NotificationListenerService callbacks (no polling)
 * - Active media playback via MediaSessionManager + MediaController.Callback (no polling)
 * - Charging events via power connected/disconnected broadcasts (no periodic battery polling)
 */
class IslandNotificationListener : NotificationListenerService(), IslandEventBus.Listener {

    private var mediaSessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var lastNotificationKey: String? = null

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            attachMediaController(controllers)
        }

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushCurrentMedia()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushCurrentMedia()
        }

        override fun onSessionDestroyed() {
            detachMediaController()
            if (IslandEventBus.currentState is IslandState.Media) {
                IslandEventBus.updateState(IslandState.Idle)
            }
        }
    }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val config = IslandConfig.load(this@IslandNotificationListener)
            if (!config.enabled || !config.showCharging) return

            val isCharging = intent?.action == Intent.ACTION_POWER_CONNECTED
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
            IslandEventBus.updateState(
                IslandState.Charging(levelPercent = level, isCharging = isCharging)
            )
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        IslandEventBus.isNotificationListenerActive = true
        IslandEventBus.addListener(this)

        mediaSessionManager =
            getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        try {
            val component = ComponentName(this, IslandNotificationListener::class.java)
            mediaSessionManager?.addOnActiveSessionsChangedListener(
                sessionsChangedListener,
                component
            )
            attachMediaController(mediaSessionManager?.getActiveSessions(component))
        } catch (_: SecurityException) {
            // Permission revoked mid-flight; ignore safely.
        }

        val powerFilter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(
            this,
            powerReceiver,
            powerFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onListenerDisconnected() {
        IslandEventBus.isNotificationListenerActive = false
        IslandEventBus.removeListener(this)
        detachMediaController()
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(powerReceiver)
        } catch (_: Exception) {
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName == packageName) return

        val config = IslandConfig.load(this)
        if (!config.enabled || !config.showNotifications) return

        val notification = sbn.notification ?: return
        // Skip ongoing / group summary / silent system noise to avoid unnecessary wake-ups.
        if (sbn.isOngoing) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val appName = resolveAppName(sbn.packageName)
        val icon = resolveAppIcon(sbn.packageName, notification)

        lastNotificationKey = sbn.key
        IslandEventBus.updateState(
            IslandState.Notification(
                key = sbn.key,
                packageName = sbn.packageName,
                appName = appName,
                title = title,
                text = text,
                icon = icon,
                contentIntent = notification.contentIntent
            )
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn?.key != null && sbn.key == lastNotificationKey) {
            lastNotificationKey = null
            // Restore active media pill if something is still playing; otherwise go idle.
            val current = activeController
            if (current != null && isPlaying(current.playbackState)) {
                pushCurrentMedia()
            } else if (IslandEventBus.currentState is IslandState.Notification) {
                IslandEventBus.updateState(IslandState.Idle)
            }
        }
    }

    override fun onMediaAction(action: IslandEventBus.MediaAction) {
        val controls = activeController?.transportControls ?: return
        when (action) {
            IslandEventBus.MediaAction.PLAY_PAUSE -> {
                if (isPlaying(activeController?.playbackState)) controls.pause() else controls.play()
            }
            IslandEventBus.MediaAction.NEXT -> controls.skipToNext()
            IslandEventBus.MediaAction.PREVIOUS -> controls.skipToPrevious()
        }
    }

    override fun onNotificationDismissed(key: String) {
        try {
            cancelNotification(key)
        } catch (_: Exception) {
        }
    }

    private fun attachMediaController(controllers: List<MediaController>?) {
        val chosen = controllers?.firstOrNull { isPlaying(it.playbackState) }
            ?: controllers?.firstOrNull()

        if (chosen?.sessionToken == activeController?.sessionToken) {
            pushCurrentMedia()
            return
        }

        detachMediaController()
        activeController = chosen
        activeController?.registerCallback(mediaCallback)
        pushCurrentMedia()
    }

    private fun detachMediaController() {
        try {
            activeController?.unregisterCallback(mediaCallback)
        } catch (_: Exception) {
        }
        activeController = null
    }

    private fun pushCurrentMedia() {
        val config = IslandConfig.load(this)
        val controller = activeController
        if (!config.enabled || !config.showMedia || controller == null) {
            if (IslandEventBus.currentState is IslandState.Media) {
                IslandEventBus.updateState(IslandState.Idle)
            }
            return
        }

        val pb = controller.playbackState
        val playing = isPlaying(pb)
        val stateCode = pb?.state ?: PlaybackState.STATE_NONE
        if (stateCode == PlaybackState.STATE_NONE || stateCode == PlaybackState.STATE_STOPPED) {
            if (IslandEventBus.currentState is IslandState.Media) {
                IslandEventBus.updateState(IslandState.Idle)
            }
            return
        }

        val meta = controller.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty()
        val rawArt = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val art = rawArt?.let { scaleDownBitmap(it, 96) }
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val pos = pb?.position ?: 0L
        val updatedAt = pb?.lastPositionUpdateTime?.takeIf { it > 0L }
            ?: SystemClock.elapsedRealtime()

        // Don't interrupt an active unread notification alert unless media just started playing.
        val current = IslandEventBus.currentState
        if (current is IslandState.Notification && !playing) return

        IslandEventBus.updateState(
            IslandState.Media(
                packageName = controller.packageName,
                title = title,
                artist = artist,
                albumArt = art,
                isPlaying = playing,
                durationMs = duration,
                positionMs = pos,
                positionUpdatedAtMs = updatedAt,
                contentIntent = controller.sessionActivity
            )
        )
    }

    private fun isPlaying(state: PlaybackState?): Boolean =
        state?.state == PlaybackState.STATE_PLAYING

    private fun resolveAppName(pkg: String): String = try {
        val ai = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(ai).toString()
    } catch (_: Exception) {
        pkg
    }

    private fun resolveAppIcon(pkg: String, notification: Notification): Drawable? = try {
        packageManager.getApplicationIcon(pkg)
    } catch (_: Exception) {
        try {
            notification.smallIcon?.loadDrawable(this)
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleDownBitmap(source: Bitmap, maxSizePx: Int): Bitmap {
        val maxDim = maxOf(source.width, source.height)
        if (maxDim <= maxSizePx) return source
        val ratio = maxSizePx.toFloat() / maxDim.toFloat()
        val w = (source.width * ratio).toInt().coerceAtLeast(1)
        val h = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }
}
