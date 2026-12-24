package com.notchisland.app

import java.util.concurrent.CopyOnWriteArraySet

/**
 * Minimal in-process listener hub for live slider updates and native Live Alert auto-hide.
 * Zero broadcasts, zero timers, zero background threads.
 */
object IslandEventBus {

    interface Listener {
        fun onConfigChanged(config: IslandConfig) {}
        fun onNativeAlertStateChanged(mediaPlaying: Boolean, ongoingAlertActive: Boolean) {}
    }

    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile
    var isAccessibilityOverlayActive: Boolean = false

    @Volatile
    var isNotificationListenerActive: Boolean = false

    @Volatile
    var isMediaPlaying: Boolean = false
        private set

    @Volatile
    var isOngoingAlertActive: Boolean = false
        private set

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun updateConfig(config: IslandConfig) {
        for (l in listeners) l.onConfigChanged(config)
    }

    fun updateNativeAlertState(mediaPlaying: Boolean, ongoingAlertActive: Boolean) {
        if (isMediaPlaying == mediaPlaying && isOngoingAlertActive == ongoingAlertActive) return
        isMediaPlaying = mediaPlaying
        isOngoingAlertActive = ongoingAlertActive
        for (l in listeners) l.onNativeAlertStateChanged(mediaPlaying, ongoingAlertActive)
    }
}
