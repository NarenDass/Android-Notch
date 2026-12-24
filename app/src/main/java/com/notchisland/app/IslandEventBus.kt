package com.notchisland.app

import java.util.concurrent.CopyOnWriteArraySet

/**
 * Ultra-lightweight in-process event hub.
 * Avoids broadcasts, binders, and background coroutine dispatchers for zero idle overhead.
 */
object IslandEventBus {

    interface Listener {
        fun onConfigChanged(config: IslandConfig) {}
        fun onStateChanged(state: IslandState) {}
        fun onMediaAction(action: MediaAction) {}
        fun onNotificationDismissed(key: String) {}
    }

    enum class MediaAction {
        PLAY_PAUSE,
        NEXT,
        PREVIOUS
    }

    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile
    var currentConfig: IslandConfig? = null
        private set

    @Volatile
    var currentState: IslandState = IslandState.Idle
        private set

    @Volatile
    var isAccessibilityOverlayActive: Boolean = false

    @Volatile
    var isNotificationListenerActive: Boolean = false

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun updateConfig(config: IslandConfig) {
        currentConfig = config
        for (l in listeners) l.onConfigChanged(config)
    }

    fun updateState(state: IslandState) {
        currentState = state
        for (l in listeners) l.onStateChanged(state)
    }

    fun dispatchMediaAction(action: MediaAction) {
        for (l in listeners) l.onMediaAction(action)
    }

    fun dispatchNotificationDismiss(key: String) {
        for (l in listeners) l.onNotificationDismissed(key)
    }
}
