package com.notchisland.app

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Pure native Android View rendering the Dynamic Island pill.
 *
 * Battery optimizations:
 * - Zero Jetpack Compose runtime overhead inside the always-on window.
 * - Pure #000000 AMOLED background (OLED pixels draw 0 power when idle).
 * - Zero redraws / zero timers / zero animations in Idle state.
 * - Optional media bars animation is OFF by default and pauses immediately when screen is off.
 * - Media progress bar ticks only once per second while EXPANDED, PLAYING, and SCREEN IS ON.
 */
@SuppressLint("ViewConstructor")
class IslandPillView(
    context: Context,
    private val callbacks: Callbacks
) : FrameLayout(context) {

    interface Callbacks {
        fun onMediaAction(action: IslandEventBus.MediaAction)
        fun onOpenCurrent()
        fun onDismissCurrent()
    }

    private val backgroundShape = GradientDrawable().apply {
        setColor(Color.BLACK)
        cornerRadius = dp(16).toFloat()
    }

    // Compact row: left icon | center camera cutout gap | right indicator (hidden when Idle)
    private val compactRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(9), 0, dp(9), 0)
        visibility = View.GONE
    }

    private val compactLeftIcon = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
    }

    private val compactRightText = TextView(context).apply {
        setTextColor(Color.parseColor("#30D158"))
        textSize = 10.5f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        maxLines = 1
        visibility = View.GONE
    }

    private val compactDot = View(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#0A84FF"))
        }
        layoutParams = LinearLayout.LayoutParams(dp(7), dp(7)).apply {
            rightMargin = dp(4)
        }
    }

    private val compactBarsContainer = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
    }

    private val mediaBars: List<View> = List(3) { index ->
        View(context).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#30D158"))
                cornerRadius = dp(2).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(3), dp(10)).apply {
                if (index > 0) leftMargin = dp(2)
            }
        }
    }

    // Expanded panel (hidden unless user expands)
    private val expandedContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        visibility = View.GONE
        alpha = 0f
    }

    private val expandedHeader = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private val expandedIcon = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            rightMargin = dp(12)
        }
    }

    private val expandedTextCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    private val expandedTitle = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 14f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private val expandedSubtitle = TextView(context).apply {
        setTextColor(Color.parseColor("#B3FFFFFF"))
        textSize = 12f
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }

    private val mediaProgress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 1000
        progressDrawable = createProgressDrawable()
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(4)
        ).apply {
            topMargin = dp(12)
        }
        visibility = View.GONE
    }

    private val expandedControlsRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(10)
        }
        visibility = View.GONE
    }

    private val prevBtn = makeIconButton(R.drawable.ic_prev, "Previous") {
        callbacks.onMediaAction(IslandEventBus.MediaAction.PREVIOUS)
    }

    private val playPauseBtn = makeIconButton(R.drawable.ic_play, "Play or pause") {
        callbacks.onMediaAction(IslandEventBus.MediaAction.PLAY_PAUSE)
    }

    private val nextBtn = makeIconButton(R.drawable.ic_next, "Next") {
        callbacks.onMediaAction(IslandEventBus.MediaAction.NEXT)
    }

    private val notificationActionsRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(10)
        }
        visibility = View.GONE
    }

    private val openBtn = TextView(context).apply {
        text = "Open"
        setTextColor(Color.WHITE)
        textSize = 12f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setPadding(dp(14), dp(6), dp(14), dp(6))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#2C2C2E"))
            cornerRadius = dp(14).toFloat()
        }
        setOnClickListener { callbacks.onOpenCurrent() }
    }

    private val dismissBtn = TextView(context).apply {
        text = "Dismiss"
        setTextColor(Color.parseColor("#FF453A"))
        textSize = 12f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setPadding(dp(14), dp(6), dp(14), dp(6))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#2C2C2E"))
            cornerRadius = dp(14).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = dp(8)
        }
        setOnClickListener { callbacks.onDismissCurrent() }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentState: IslandState = IslandState.Idle
    private var isExpanded = false
    private var isScreenInteractive = true
    private var enableMediaBarsAnimation = false
    private var barsAnimator: ValueAnimator? = null
    private var progressTickRunning = false

    private val progressTickRunnable = object : Runnable {
        override fun run() {
            val state = currentState
            if (!isExpanded || !isScreenInteractive || state !is IslandState.Media || !state.isPlaying) {
                progressTickRunning = false
                return
            }
            updateMediaProgress(state)
            mainHandler.postDelayed(this, 1000L)
        }
    }

    init {
        background = backgroundShape
        clipToOutline = true
        elevation = 0f

        compactBarsContainer.apply {
            mediaBars.forEach { addView(it) }
        }

        val spacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                // Keep a clear gap for the center hole-punch lens
                leftMargin = dp(4)
                rightMargin = dp(4)
            }
        }
        compactRow.addView(compactLeftIcon)
        compactRow.addView(spacer)
        compactRow.addView(compactDot)
        compactRow.addView(compactBarsContainer)
        compactRow.addView(compactRightText)

        expandedTextCol.addView(expandedTitle)
        expandedTextCol.addView(expandedSubtitle)
        expandedHeader.addView(expandedIcon)
        expandedHeader.addView(expandedTextCol)

        expandedControlsRow.addView(prevBtn)
        expandedControlsRow.addView(playPauseBtn)
        expandedControlsRow.addView(nextBtn)

        notificationActionsRow.addView(openBtn)
        notificationActionsRow.addView(dismissBtn)

        expandedContainer.addView(expandedHeader)
        expandedContainer.addView(mediaProgress)
        expandedContainer.addView(expandedControlsRow)
        expandedContainer.addView(notificationActionsRow)

        addView(
            compactRow,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        addView(
            expandedContainer,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
    }

    fun applyCornerRadius(radiusPx: Float) {
        backgroundShape.cornerRadius = radiusPx
    }

    fun setEnableMediaBarsAnimation(enabled: Boolean) {
        enableMediaBarsAnimation = enabled
        updateAnimations()
    }

    fun setScreenInteractive(interactive: Boolean) {
        if (isScreenInteractive == interactive) return
        isScreenInteractive = interactive
        updateAnimations()
    }

    fun render(state: IslandState, expanded: Boolean) {
        currentState = state
        isExpanded = expanded && state !is IslandState.Idle

        if (isExpanded) {
            compactRow.visibility = View.GONE
            expandedContainer.visibility = View.VISIBLE
            bindExpanded(state)
        } else {
            expandedContainer.visibility = View.GONE
            expandedContainer.alpha = 0f
            if (state is IslandState.Idle) {
                compactRow.visibility = View.GONE
            } else {
                compactRow.visibility = View.VISIBLE
                bindCompact(state)
            }
        }
        updateAnimations()
    }

    fun setExpandedContentAlpha(alpha: Float) {
        expandedContainer.alpha = alpha.coerceIn(0f, 1f)
    }

    private fun bindCompact(state: IslandState) {
        compactDot.visibility = View.GONE
        compactBarsContainer.visibility = View.GONE
        compactRightText.visibility = View.GONE

        when (state) {
            is IslandState.Idle -> Unit
            is IslandState.Notification -> {
                if (state.icon != null) {
                    compactLeftIcon.setImageDrawable(state.icon)
                } else {
                    compactLeftIcon.setImageResource(R.drawable.ic_notification)
                }
                compactDot.visibility = View.VISIBLE
                (compactDot.background as? GradientDrawable)?.setColor(Color.parseColor("#0A84FF"))
            }
            is IslandState.Media -> {
                if (state.albumArt != null) {
                    compactLeftIcon.setImageBitmap(state.albumArt)
                } else {
                    compactLeftIcon.setImageResource(R.drawable.ic_music)
                }
                if (state.isPlaying && enableMediaBarsAnimation) {
                    compactBarsContainer.visibility = View.VISIBLE
                } else {
                    compactDot.visibility = View.VISIBLE
                    (compactDot.background as? GradientDrawable)?.setColor(
                        if (state.isPlaying) Color.parseColor("#30D158")
                        else Color.parseColor("#8E8E93")
                    )
                }
            }
            is IslandState.Charging -> {
                compactLeftIcon.setImageResource(R.drawable.ic_battery_charging)
                compactRightText.text = "${state.levelPercent}%"
                compactRightText.setTextColor(
                    if (state.isCharging) Color.parseColor("#30D158")
                    else Color.parseColor("#FFD60A")
                )
                compactRightText.visibility = View.VISIBLE
            }
        }
    }

    private fun bindExpanded(state: IslandState) {
        mediaProgress.visibility = View.GONE
        expandedControlsRow.visibility = View.GONE
        notificationActionsRow.visibility = View.GONE

        when (state) {
            is IslandState.Idle -> Unit
            is IslandState.Notification -> {
                if (state.icon != null) {
                    expandedIcon.setImageDrawable(state.icon)
                } else {
                    expandedIcon.setImageResource(R.drawable.ic_notification)
                }
                expandedTitle.text = state.title.ifBlank { state.appName }
                expandedSubtitle.text = state.text.ifBlank { state.appName }
                notificationActionsRow.visibility = View.VISIBLE
            }
            is IslandState.Media -> {
                if (state.albumArt != null) {
                    expandedIcon.setImageBitmap(state.albumArt)
                } else {
                    expandedIcon.setImageResource(R.drawable.ic_music)
                }
                expandedTitle.text = state.title.ifBlank { "Playing media" }
                expandedSubtitle.text = state.artist.ifBlank { state.packageName }
                playPauseBtn.setImageResource(
                    if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
                )
                expandedControlsRow.visibility = View.VISIBLE
                if (state.durationMs > 0) {
                    mediaProgress.visibility = View.VISIBLE
                    updateMediaProgress(state)
                }
            }
            is IslandState.Charging -> {
                expandedIcon.setImageResource(R.drawable.ic_battery_charging)
                expandedTitle.text = if (state.isCharging) "Charging" else "Battery"
                expandedSubtitle.text = "${state.levelPercent}%"
                mediaProgress.visibility = View.VISIBLE
                mediaProgress.progress = (state.levelPercent.coerceIn(0, 100) * 10)
            }
        }
    }

    private fun updateMediaProgress(state: IslandState.Media) {
        if (state.durationMs <= 0L) {
            mediaProgress.progress = 0
            return
        }
        val elapsed = if (state.isPlaying) {
            (SystemClock.elapsedRealtime() - state.positionUpdatedAtMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val current = (state.positionMs + elapsed).coerceIn(0L, state.durationMs)
        mediaProgress.progress = ((current * 1000L) / state.durationMs).toInt()
    }

    private fun updateAnimations() {
        val state = currentState
        val shouldAnimateBars =
            !isExpanded &&
                isScreenInteractive &&
                enableMediaBarsAnimation &&
                state is IslandState.Media &&
                state.isPlaying

        if (shouldAnimateBars) {
            startBarsAnimator()
        } else {
            stopBarsAnimator()
        }

        val shouldTickProgress =
            isExpanded &&
                isScreenInteractive &&
                state is IslandState.Media &&
                state.isPlaying &&
                state.durationMs > 0L

        if (shouldTickProgress && !progressTickRunning) {
            progressTickRunning = true
            mainHandler.postDelayed(progressTickRunnable, 1000L)
        } else if (!shouldTickProgress && progressTickRunning) {
            progressTickRunning = false
            mainHandler.removeCallbacks(progressTickRunnable)
        }
    }

    private fun startBarsAnimator() {
        if (barsAnimator?.isRunning == true) return
        barsAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val v = anim.animatedValue as Float
                mediaBars[0].scaleY = 0.45f + 0.55f * v
                mediaBars[1].scaleY = 1.0f - 0.55f * v
                mediaBars[2].scaleY = 0.35f + 0.65f * kotlin.math.abs(v - 0.5f) * 2f
            }
            start()
        }
    }

    private fun stopBarsAnimator() {
        barsAnimator?.cancel()
        barsAnimator = null
    }

    override fun onDetachedFromWindow() {
        stopBarsAnimator()
        progressTickRunning = false
        mainHandler.removeCallbacks(progressTickRunnable)
        super.onDetachedFromWindow()
    }

    private fun makeIconButton(
        iconRes: Int,
        contentDesc: String,
        onClick: () -> Unit
    ): ImageButton = ImageButton(context).apply {
        setImageResource(iconRes)
        setColorFilter(Color.WHITE)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#242426"))
        }
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        contentDescription = contentDesc
        val size = dp(38)
        layoutParams = LinearLayout.LayoutParams(size, size).apply {
            leftMargin = dp(10)
            rightMargin = dp(10)
        }
        setOnClickListener { onClick() }
    }

    private fun createProgressDrawable(): LayerDrawable {
        val track = GradientDrawable().apply {
            setColor(Color.parseColor("#33FFFFFF"))
            cornerRadius = dp(2).toFloat()
        }
        val fill = ClipDrawable(
            GradientDrawable().apply {
                setColor(Color.parseColor("#30D158"))
                cornerRadius = dp(2).toFloat()
            },
            Gravity.START,
            ClipDrawable.HORIZONTAL
        )
        return LayerDrawable(arrayOf(track, fill)).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }
    }

    private fun dp(value: Int): Int = IslandConfig.dpToPx(context, value)
}
