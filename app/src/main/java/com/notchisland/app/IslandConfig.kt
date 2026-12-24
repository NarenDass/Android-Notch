package com.notchisland.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.TypedValue
import android.view.WindowInsets
import kotlin.math.roundToInt

/**
 * Persistent calibration and feature configuration stored in SharedPreferences.
 * All dimensions are saved in dp so calibration survives density/scaling changes.
 */
data class IslandConfig(
    val enabled: Boolean = true,
    val useAccessibilityOverlay: Boolean = false,
    val showAlwaysIdle: Boolean = true,
    val showNotifications: Boolean = true,
    val showMedia: Boolean = true,
    val showCharging: Boolean = true,
    val hideInLandscape: Boolean = true,
    val enableMediaBarsAnimation: Boolean = false, // Off by default for lowest battery usage
    val fixedNotchSize: Boolean = true, // Keep exact idle size; show event icon/status inside the notch
    val widthDp: Int = 126,
    val heightDp: Int = 34,
    val offsetXDp: Int = 0,
    val offsetYDp: Int = 8,
    val cornerRadiusDp: Int = 17
) {
    fun widthPx(context: Context): Int = dpToPx(context, widthDp)
    fun heightPx(context: Context): Int = dpToPx(context, heightDp)
    fun offsetXPx(context: Context): Int = dpToPx(context, offsetXDp)
    fun offsetYPx(context: Context): Int = dpToPx(context, offsetYDp)
    fun cornerRadiusPx(context: Context): Float = dpToPx(context, cornerRadiusDp).toFloat()

    companion object {
        private const val PREFS_NAME = "notch_island_prefs"

        private const val KEY_ENABLED = "enabled"
        private const val KEY_USE_A11Y = "use_accessibility_overlay"
        private const val KEY_ALWAYS_IDLE = "show_always_idle"
        private const val KEY_NOTIFICATIONS = "show_notifications"
        private const val KEY_MEDIA = "show_media"
        private const val KEY_CHARGING = "show_charging"
        private const val KEY_HIDE_LANDSCAPE = "hide_in_landscape"
        private const val KEY_MEDIA_BARS = "enable_media_bars_animation"
        private const val KEY_FIXED_NOTCH = "fixed_notch_size"
        private const val KEY_WIDTH = "width_dp"
        private const val KEY_HEIGHT = "height_dp"
        private const val KEY_OFFSET_X = "offset_x_dp"
        private const val KEY_OFFSET_Y = "offset_y_dp"
        private const val KEY_RADIUS = "corner_radius_dp"

        private fun prefs(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        fun load(context: Context): IslandConfig {
            val p = prefs(context)
            return IslandConfig(
                enabled = p.getBoolean(KEY_ENABLED, true),
                useAccessibilityOverlay = p.getBoolean(KEY_USE_A11Y, false),
                showAlwaysIdle = p.getBoolean(KEY_ALWAYS_IDLE, true),
                showNotifications = p.getBoolean(KEY_NOTIFICATIONS, true),
                showMedia = p.getBoolean(KEY_MEDIA, true),
                showCharging = p.getBoolean(KEY_CHARGING, true),
                hideInLandscape = p.getBoolean(KEY_HIDE_LANDSCAPE, true),
                enableMediaBarsAnimation = p.getBoolean(KEY_MEDIA_BARS, false),
                fixedNotchSize = p.getBoolean(KEY_FIXED_NOTCH, true),
                widthDp = p.getInt(KEY_WIDTH, 126),
                heightDp = p.getInt(KEY_HEIGHT, 34),
                offsetXDp = p.getInt(KEY_OFFSET_X, 0),
                offsetYDp = p.getInt(KEY_OFFSET_Y, 8),
                cornerRadiusDp = p.getInt(KEY_RADIUS, 17)
            )
        }

        fun save(context: Context, config: IslandConfig) {
            prefs(context).edit()
                .putBoolean(KEY_ENABLED, config.enabled)
                .putBoolean(KEY_USE_A11Y, config.useAccessibilityOverlay)
                .putBoolean(KEY_ALWAYS_IDLE, config.showAlwaysIdle)
                .putBoolean(KEY_NOTIFICATIONS, config.showNotifications)
                .putBoolean(KEY_MEDIA, config.showMedia)
                .putBoolean(KEY_CHARGING, config.showCharging)
                .putBoolean(KEY_HIDE_LANDSCAPE, config.hideInLandscape)
                .putBoolean(KEY_MEDIA_BARS, config.enableMediaBarsAnimation)
                .putBoolean(KEY_FIXED_NOTCH, config.fixedNotchSize)
                .putInt(KEY_WIDTH, config.widthDp)
                .putInt(KEY_HEIGHT, config.heightDp)
                .putInt(KEY_OFFSET_X, config.offsetXDp)
                .putInt(KEY_OFFSET_Y, config.offsetYDp)
                .putInt(KEY_RADIUS, config.cornerRadiusDp)
                .apply()
            IslandEventBus.updateConfig(config)
        }

        /**
         * Reads the hardware camera cutout via WindowInsets.displayCutout (API 28+)
         * and returns recommended iPhone-pill dimensions centered over the cutout.
         */
        fun detectFromCutout(context: Context, insets: WindowInsets?): IslandConfig? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || insets == null) return null
            val cutout = insets.displayCutout ?: return null
            val topRect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cutout.boundingRectTop
            } else {
                cutout.boundingRects.firstOrNull { !it.isEmpty && it.top <= dpToPx(context, 48) }
                    ?: return null
            }
            if (topRect.isEmpty) return null

            val dm = context.resources.displayMetrics
            val screenCenterX = dm.widthPixels / 2f
            val cutoutCenterX = topRect.exactCenterX()

            // Expand slightly beyond the physical camera hole so it reads as an iPhone-style pill.
            val paddedWidthPx = topRect.width() + dpToPx(context, 48)
            val widthDp = pxToDp(context, paddedWidthPx).coerceIn(80, 220)
            val heightDp = pxToDp(context, topRect.height()).coerceIn(24, 56)
            val offsetXDp = pxToDp(context, (cutoutCenterX - screenCenterX).roundToInt())
                .coerceIn(-160, 160)
            val offsetYDp = pxToDp(context, topRect.top).coerceIn(0, 60)
            val radiusDp = (heightDp / 2).coerceIn(10, 32)

            return load(context).copy(
                widthDp = widthDp,
                heightDp = heightDp,
                offsetXDp = offsetXDp,
                offsetYDp = offsetYDp,
                cornerRadiusDp = radiusDp
            )
        }

        fun dpToPx(context: Context, dp: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            context.resources.displayMetrics
        ).roundToInt()

        fun pxToDp(context: Context, px: Int): Int =
            (px / context.resources.displayMetrics.density).roundToInt()
    }
}
