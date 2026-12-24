package com.notchisland.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.content.ContextCompat

/**
 * Ultra-lightweight pure-black (#000000) cutout pill overlay.
 *
 * Designed specifically to pair with ColorOS 17 / built-in Live Alerts:
 * - Zero notification/media listeners, zero animations, zero timers, zero redraws.
 * - Pure #000000 AMOLED pixels consume virtually zero display power.
 * - FLAG_NOT_TOUCHABLE passes every tap straight through to built-in Live Alerts underneath.
 * - Automatically hides in landscape mode when enabled.
 */
class IslandOverlayController(
    private val context: Context,
    windowType: Int
) : IslandEventBus.Listener {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var config: IslandConfig = IslandConfig.load(context)
    private var mediaPlaying: Boolean = IslandEventBus.isMediaPlaying
    private var ongoingAlertActive: Boolean = IslandEventBus.isOngoingAlertActive
    private var isAttached = false

    private val pillShape = GradientDrawable().apply {
        setColor(Color.BLACK)
        cornerRadius = config.cornerRadiusPx(context)
    }

    private val pillView = View(context).apply {
        background = pillShape
        elevation = 0f
    }

    private val layoutParams = WindowManager.LayoutParams(
        config.widthPx(context),
        config.heightPx(context),
        windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        x = config.offsetXPx(context)
        y = config.offsetYPx(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
        }
    }

    private val orientationReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_CONFIGURATION_CHANGED) {
                applyGeometry()
            }
        }
    }

    fun attach() {
        if (isAttached) return
        config = IslandConfig.load(context)
        applyValues()

        try {
            windowManager.addView(pillView, layoutParams)
            isAttached = true
        } catch (_: Exception) {
            return
        }

        ContextCompat.registerReceiver(
            context,
            orientationReceiver,
            IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        IslandEventBus.addListener(this)
        applyGeometry()
    }

    fun detach() {
        if (!isAttached) return
        isAttached = false
        IslandEventBus.removeListener(this)
        try {
            context.unregisterReceiver(orientationReceiver)
        } catch (_: Exception) {
        }
        try {
            windowManager.removeView(pillView)
        } catch (_: Exception) {
        }
    }

    override fun onConfigChanged(config: IslandConfig) {
        mainHandler.post {
            this.config = config
            applyGeometry()
        }
    }

    override fun onNativeAlertStateChanged(mediaPlaying: Boolean, ongoingAlertActive: Boolean) {
        mainHandler.post {
            this.mediaPlaying = mediaPlaying
            this.ongoingAlertActive = ongoingAlertActive
            applyGeometry()
        }
    }

    private fun applyValues() {
        layoutParams.width = config.widthPx(context)
        layoutParams.height = config.heightPx(context)
        layoutParams.x = config.offsetXPx(context)
        layoutParams.y = config.offsetYPx(context)
        pillShape.cornerRadius = config.cornerRadiusPx(context)
    }

    private fun applyGeometry() {
        if (!isAttached) return

        val isLandscape =
            context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val hideForMedia = config.hideWhenMediaPlaying && mediaPlaying
        val hideForOngoing = config.hideWhenOngoingAlert && ongoingAlertActive
        val visible = config.enabled &&
            !(config.hideInLandscape && isLandscape) &&
            !hideForMedia &&
            !hideForOngoing
        pillView.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) return

        applyValues()
        try {
            windowManager.updateViewLayout(pillView, layoutParams)
        } catch (_: Exception) {
        }
    }
}
