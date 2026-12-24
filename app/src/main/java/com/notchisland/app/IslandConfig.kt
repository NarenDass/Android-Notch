package com.notchisland.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.TypedValue
import android.view.WindowInsets
import kotlin.math.roundToInt

/**
 * Persistent cutout-pill calibration and smart auto-hide settings.
 * All dimensions are stored in dp so alignment survives display scaling changes.
 */
data class IslandConfig(
    val enabled: Boolean = true,
    val useAccessibilityOverlay: Boolean = false,
    val hideInLandscape: Boolean = true,
    val hideWhenMediaPlaying: Boolean = true,
    val hideWhenOngoingAlert: Boolean = true,
    val widthDp: Int = 112,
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
        private const val KEY_HIDE_LANDSCAPE = "hide_in_landscape"
        private const val KEY_HIDE_MEDIA = "hide_when_media_playing"
        private const val KEY_HIDE_ONGOING = "hide_when_ongoing_alert"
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
                hideInLandscape = p.getBoolean(KEY_HIDE_LANDSCAPE, true),
                hideWhenMediaPlaying = p.getBoolean(KEY_HIDE_MEDIA, true),
                hideWhenOngoingAlert = p.getBoolean(KEY_HIDE_ONGOING, true),
                widthDp = p.getInt(KEY_WIDTH, 112),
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
                .putBoolean(KEY_HIDE_LANDSCAPE, config.hideInLandscape)
                .putBoolean(KEY_HIDE_MEDIA, config.hideWhenMediaPlaying)
                .putBoolean(KEY_HIDE_ONGOING, config.hideWhenOngoingAlert)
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
         * and returns pill dimensions centered both horizontally AND vertically
         * over the physical camera hole (so it never hangs below as a second notch).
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
            val cutoutCenterY = topRect.exactCenterY()

            // Expand symmetrically around the hole-punch so it reads as a sleek iPhone pill.
            val paddedWidthPx = topRect.width() + dpToPx(context, 60)
            val widthDp = pxToDp(context, paddedWidthPx).coerceIn(72, 220)
            val heightDp = pxToDp(context, topRect.height() + dpToPx(context, 6)).coerceIn(24, 56)
            val heightPx = dpToPx(context, heightDp)

            val offsetXDp = pxToDp(context, (cutoutCenterX - screenCenterX).roundToInt())
                .coerceIn(-160, 160)
            // Center vertically directly over the hole-punch center.
            val offsetYDp = pxToDp(context, (cutoutCenterY - heightPx / 2f).roundToInt())
                .coerceIn(0, 60)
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
