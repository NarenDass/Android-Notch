package com.notchisland.app

import android.accessibilityservice.AccessibilityService
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * Optional Accessibility overlay service.
 *
 * Uses TYPE_ACCESSIBILITY_OVERLAY so the black pill sits cleanly over the
 * status bar and lock screen—just like a hardware cutout.
 *
 * Battery design:
 * - accessibility_service_config.xml subscribes to ZERO accessibility events
 *   and sets canRetrieveWindowContent="false", so Android never wakes this
 *   service when you scroll or tap in other apps.
 */
class IslandAccessibilityService : AccessibilityService(), IslandEventBus.Listener {

    private var controller: IslandOverlayController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        IslandEventBus.isAccessibilityOverlayActive = true
        IslandEventBus.addListener(this)
        syncOverlay(IslandConfig.load(this))
    }

    override fun onConfigChanged(config: IslandConfig) {
        syncOverlay(config)
    }

    private fun syncOverlay(config: IslandConfig) {
        if (config.enabled && config.useAccessibilityOverlay) {
            if (controller == null) {
                controller = IslandOverlayController(
                    this,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                ).also { it.attach() }
            }
        } else {
            controller?.detach()
            controller = null
        }
        IslandOverlayService.sync(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: zero event processing = zero wasted battery.
    }

    override fun onInterrupt() {
        // Nothing to interrupt.
    }

    override fun onDestroy() {
        IslandEventBus.removeListener(this)
        IslandEventBus.isAccessibilityOverlayActive = false
        controller?.detach()
        controller = null
        IslandOverlayService.sync(this)
        super.onDestroy()
    }
}
