package com.notchisland.app

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import androidx.core.content.ContextCompat
import kotlin.math.abs

/**
 * Manages the floating pill WindowManager view, spring animations, gestures,
 * screen-off pause, and live cutout calibration updates.
 *
 * Works with either TYPE_APPLICATION_OVERLAY (standard service) or
 * TYPE_ACCESSIBILITY_OVERLAY (AccessibilityService for lock screen & status bar coverage).
 */
class IslandOverlayController(
    private val context: Context,
    private val windowType: Int
) : IslandEventBus.Listener {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var config: IslandConfig = IslandConfig.load(context)
    private var state: IslandState = IslandEventBus.currentState
    private var isExpanded = false
    private var isAttached = false
    private var sizeAnimator: ValueAnimator? = null

    private val pillView = IslandPillView(
        context,
        object : IslandPillView.Callbacks {
            override fun onMediaAction(action: IslandEventBus.MediaAction) {
                IslandEventBus.dispatchMediaAction(action)
            }

            override fun onOpenCurrent() {
                openCurrentIntent()
                collapse()
            }

            override fun onDismissCurrent() {
                dismissCurrentState()
            }
        }
    )

    private val layoutParams = WindowManager.LayoutParams(
        config.widthPx(context),
        config.heightPx(context),
        windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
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

    private val autoCollapseRunnable = Runnable {
        when (state) {
            is IslandState.Notification, is IslandState.Charging -> {
                if (!isExpanded) {
                    IslandEventBus.updateState(IslandState.Idle)
                }
            }
            else -> Unit
        }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    pillView.setScreenInteractive(false)
                    mainHandler.removeCallbacks(autoCollapseRunnable)
                }
                Intent.ACTION_SCREEN_ON -> {
                    pillView.setScreenInteractive(true)
                    applyVisibilityAndGeometry(animate = false)
                }
                Intent.ACTION_CONFIGURATION_CHANGED -> {
                    applyVisibilityAndGeometry(animate = false)
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachGestures() {
        var downX = 0f
        var downY = 0f
        val swipeThreshold = IslandConfig.dpToPx(context, 36).toFloat()

        val detector = GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    if (state is IslandState.Idle) return false
                    if (config.fixedNotchSize) {
                        // Fixed notch mode: never expand—tap acts directly on the event
                        when (state) {
                            is IslandState.Media -> {
                                IslandEventBus.dispatchMediaAction(IslandEventBus.MediaAction.PLAY_PAUSE)
                            }
                            else -> openCurrentIntent()
                        }
                        return true
                    }
                    if (isExpanded) {
                        openCurrentIntent()
                        collapse()
                    } else {
                        expand()
                    }
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    if (state is IslandState.Idle) return
                    if (config.fixedNotchSize) {
                        openCurrentIntent()
                        return
                    }
                    if (isExpanded) collapse() else expand()
                }
            }
        )

        pillView.setOnTouchListener { _, event ->
            detector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (dy < -swipeThreshold || abs(dx) > swipeThreshold * 1.5f) {
                        if (isExpanded) collapse() else dismissCurrentState()
                        return@setOnTouchListener true
                    }
                }
            }
            false
        }
    }

    fun attach() {
        if (isAttached) return
        config = IslandConfig.load(context)
        state = IslandEventBus.currentState
        attachGestures()
        pillView.setEnableMediaBarsAnimation(config.enableMediaBarsAnimation)
        pillView.setScreenInteractive(powerManager.isInteractive)
        pillView.applyCornerRadius(config.cornerRadiusPx(context))

        try {
            windowManager.addView(pillView, layoutParams)
            isAttached = true
        } catch (_: Exception) {
            return
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
        }
        ContextCompat.registerReceiver(
            context,
            systemReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        IslandEventBus.addListener(this)
        applyVisibilityAndGeometry(animate = false)
    }

    fun detach() {
        if (!isAttached) return
        isAttached = false
        sizeAnimator?.cancel()
        sizeAnimator = null
        mainHandler.removeCallbacks(autoCollapseRunnable)
        IslandEventBus.removeListener(this)
        try {
            context.unregisterReceiver(systemReceiver)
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
            if (config.fixedNotchSize) {
                isExpanded = false
            }
            pillView.setEnableMediaBarsAnimation(config.enableMediaBarsAnimation)
            applyVisibilityAndGeometry(animate = false)
        }
    }

    override fun onStateChanged(state: IslandState) {
        mainHandler.post {
            val prev = this.state
            this.state = state
            mainHandler.removeCallbacks(autoCollapseRunnable)

            if (state is IslandState.Idle) {
                isExpanded = false
            }

            // Brief auto-hide for one-shot events so the island settles back to low-power idle
            when (state) {
                is IslandState.Notification -> {
                    if (!isExpanded) mainHandler.postDelayed(autoCollapseRunnable, 5000L)
                }
                is IslandState.Charging -> {
                    if (!isExpanded) mainHandler.postDelayed(autoCollapseRunnable, 3500L)
                }
                else -> Unit
            }

            val animate = !config.fixedNotchSize && prev != state && powerManager.isInteractive
            applyVisibilityAndGeometry(animate = animate)
        }
    }

    private fun expand() {
        if (config.fixedNotchSize || state is IslandState.Idle) return
        isExpanded = true
        mainHandler.removeCallbacks(autoCollapseRunnable)
        applyVisibilityAndGeometry(animate = true)
    }

    private fun collapse() {
        isExpanded = false
        applyVisibilityAndGeometry(animate = true)
        if (state is IslandState.Notification || state is IslandState.Charging) {
            mainHandler.postDelayed(autoCollapseRunnable, 2500L)
        }
    }

    private fun openCurrentIntent() {
        val intent: PendingIntent? = when (val s = state) {
            is IslandState.Notification -> s.contentIntent
            is IslandState.Media -> s.contentIntent
            else -> null
        }
        try {
            intent?.send()
        } catch (_: Exception) {
        }
    }

    private fun dismissCurrentState() {
        when (val s = state) {
            is IslandState.Notification -> IslandEventBus.dispatchNotificationDismiss(s.key)
            else -> Unit
        }
        isExpanded = false
        IslandEventBus.updateState(IslandState.Idle)
    }

    private fun applyVisibilityAndGeometry(animate: Boolean) {
        if (!isAttached) return

        val isLandscape =
            context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val shouldHideForLandscape = config.hideInLandscape && isLandscape
        val shouldHideForIdle = !config.showAlwaysIdle && state is IslandState.Idle

        val visible = config.enabled && !shouldHideForLandscape && !shouldHideForIdle
        pillView.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) return

        val (targetW, targetH, targetRadius) = computeTargetGeometry()
        pillView.render(state, isExpanded)

        val targetX = config.offsetXPx(context)
        val targetY = config.offsetYPx(context)

        if (!animate) {
            sizeAnimator?.cancel()
            layoutParams.width = targetW
            layoutParams.height = targetH
            layoutParams.x = targetX
            layoutParams.y = targetY
            pillView.applyCornerRadius(targetRadius)
            pillView.setExpandedContentAlpha(if (isExpanded) 1f else 0f)
            safeUpdateViewLayout()
            return
        }

        val startW = layoutParams.width
        val startH = layoutParams.height
        val startX = layoutParams.x
        val startY = layoutParams.y
        val startR = if (isExpanded) config.cornerRadiusPx(context) else dpF(28)

        sizeAnimator?.cancel()
        sizeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320L
            interpolator = OvershootInterpolator(0.85f)
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                val clamped = f.coerceIn(0f, 1f)
                layoutParams.width = lerp(startW, targetW, f).coerceAtLeast(config.widthPx(context) / 2)
                layoutParams.height = lerp(startH, targetH, f).coerceAtLeast(config.heightPx(context) / 2)
                layoutParams.x = lerp(startX, targetX, clamped)
                layoutParams.y = lerp(startY, targetY, clamped)
                pillView.applyCornerRadius(lerpF(startR, targetRadius, clamped))
                if (isExpanded) {
                    pillView.setExpandedContentAlpha(clamped)
                }
                safeUpdateViewLayout()
            }
            start()
        }
    }

    private fun computeTargetGeometry(): Triple<Int, Int, Float> {
        val dm = context.resources.displayMetrics
        val maxScreenW = dm.widthPixels - IslandConfig.dpToPx(context, 36)

        // Default fixed-notch mode: never resize or expand—show event icons inside the exact idle pill.
        if (config.fixedNotchSize || state is IslandState.Idle) {
            return Triple(
                config.widthPx(context),
                config.heightPx(context),
                config.cornerRadiusPx(context)
            )
        }

        return when {
            isExpanded && state is IslandState.Media -> {
                val w = maxScreenW.coerceAtMost(IslandConfig.dpToPx(context, 308))
                Triple(w, IslandConfig.dpToPx(context, 136), dpF(28))
            }
            isExpanded && state is IslandState.Notification -> {
                val w = maxScreenW.coerceAtMost(IslandConfig.dpToPx(context, 296))
                Triple(w, IslandConfig.dpToPx(context, 114), dpF(26))
            }
            isExpanded && state is IslandState.Charging -> {
                val w = maxScreenW.coerceAtMost(IslandConfig.dpToPx(context, 230))
                Triple(w, IslandConfig.dpToPx(context, 88), dpF(24))
            }
            else -> {
                Triple(
                    config.widthPx(context),
                    config.heightPx(context),
                    config.cornerRadiusPx(context)
                )
            }
        }
    }

    private fun safeUpdateViewLayout() {
        if (!isAttached) return
        try {
            windowManager.updateViewLayout(pillView, layoutParams)
        } catch (_: Exception) {
        }
    }

    private fun lerp(start: Int, end: Int, fraction: Float): Int =
        (start + (end - start) * fraction).toInt()

    private fun lerpF(start: Float, end: Float, fraction: Float): Float =
        start + (end - start) * fraction

    private fun dpF(value: Int): Float = IslandConfig.dpToPx(context, value).toFloat()
}
