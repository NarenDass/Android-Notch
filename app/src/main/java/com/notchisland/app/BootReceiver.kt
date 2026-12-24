package com.notchisland.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restarts the standard overlay service after device reboot if enabled.
 * (Accessibility overlay mode is automatically restored by Android.)
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val config = IslandConfig.load(context)
        if (config.enabled && !config.useAccessibilityOverlay) {
            IslandOverlayService.sync(context)
        }
    }
}
