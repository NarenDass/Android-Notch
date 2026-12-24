package com.notchisland.app

import android.app.PendingIntent
import android.graphics.Bitmap
import android.graphics.drawable.Drawable

/**
 * Discrete states rendered by the Dynamic Island pill.
 * Zero continuous fields are polled while in Idle.
 */
sealed class IslandState {
    data object Idle : IslandState()

    data class Notification(
        val key: String,
        val packageName: String,
        val appName: String,
        val title: String,
        val text: String,
        val icon: Drawable?,
        val contentIntent: PendingIntent?,
        val timestamp: Long = System.currentTimeMillis()
    ) : IslandState()

    data class Media(
        val packageName: String,
        val title: String,
        val artist: String,
        val albumArt: Bitmap?,
        val isPlaying: Boolean,
        val durationMs: Long,
        val positionMs: Long,
        val positionUpdatedAtMs: Long,
        val contentIntent: PendingIntent?
    ) : IslandState()

    data class Charging(
        val levelPercent: Int,
        val isCharging: Boolean,
        val timestamp: Long = System.currentTimeMillis()
    ) : IslandState()
}
