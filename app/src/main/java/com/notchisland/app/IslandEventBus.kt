package com.notchisland.app

import java.util.concurrent.CopyOnWriteArraySet

/**
 * Minimal in-process listener hub for live slider updates from MainActivity.
 * Zero broadcasts, zero timers, zero background threads.
 */
object IslandEventBus {

    interface Listener {
        fun onConfigChanged(config: IslandConfig)
    }

    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile
    var isAccessibilityOverlayActive: Boolean = false

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun updateConfig(config: IslandConfig) {
        for (l in listeners) l.onConfigChanged(config)
    }
}
