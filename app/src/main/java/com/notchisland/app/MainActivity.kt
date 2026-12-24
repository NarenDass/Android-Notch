package com.notchisland.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.material.slider.Slider
import com.notchisland.app.databinding.ActivityMainBinding

/**
 * Minimal setup and live cutout calibration UI.
 * Works alongside your phone's built-in Live Alerts with full touch pass-through.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var config: IslandConfig = IslandConfig()
    private var updatingUi = false

    private val postNotificationsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissionStatus()
        IslandOverlayService.sync(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        config = IslandConfig.load(this)
        bindControls()
        renderConfigToUi()
        refreshPermissionStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
        IslandOverlayService.sync(this)
    }

    private fun bindControls() {
        binding.btnGrantOverlay.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            openSafely(intent)
        }

        binding.btnGrantNotification.setOnClickListener {
            openSafely(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        binding.btnGrantAccessibility.setOnClickListener {
            openSafely(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        binding.btnBatterySettings.setOnClickListener {
            openSafely(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        binding.btnAutoDetectCutout.setOnClickListener {
            val detected = IslandConfig.detectFromCutout(this, window.decorView.rootWindowInsets)
            if (detected != null) {
                config = detected
                saveAndSync(restartService = false)
                renderConfigToUi()
                Toast.makeText(
                    this,
                    "Matched cutout: ${config.widthDp}x${config.heightDp}dp (X:${config.offsetXDp}, Y:${config.offsetYDp})",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    this,
                    "No hardware cutout detected. Adjust the sliders below to fit your camera hole.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        binding.switchEnabled.setOnCheckedChangeListener { _, checked ->
            if (updatingUi) return@setOnCheckedChangeListener
            if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                postNotificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            config = config.copy(enabled = checked)
            saveAndSync()
        }

        binding.switchAccessibilityMode.setOnCheckedChangeListener { _, checked ->
            if (updatingUi) return@setOnCheckedChangeListener
            config = config.copy(useAccessibilityOverlay = checked)
            saveAndSync()
            if (checked && !IslandEventBus.isAccessibilityOverlayActive) {
                Toast.makeText(
                    this,
                    "Enable Notch Island Overlay in Accessibility settings to activate this mode.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        binding.switchHideLandscape.setOnCheckedChangeListener { _, checked ->
            if (updatingUi) return@setOnCheckedChangeListener
            config = config.copy(hideInLandscape = checked)
            saveAndSync(restartService = false)
        }

        binding.switchHideMedia.setOnCheckedChangeListener { _, checked ->
            if (updatingUi) return@setOnCheckedChangeListener
            config = config.copy(hideWhenMediaPlaying = checked)
            saveAndSync(restartService = false)
        }

        binding.switchHideOngoing.setOnCheckedChangeListener { _, checked ->
            if (updatingUi) return@setOnCheckedChangeListener
            config = config.copy(hideWhenOngoingAlert = checked)
            saveAndSync(restartService = false)
        }

        setupSlider(binding.sliderWidth) { value ->
            config = config.copy(widthDp = value)
            binding.labelWidth.text = "Width: ${value}dp"
            saveAndSync(restartService = false)
        }
        setupSlider(binding.sliderHeight) { value ->
            config = config.copy(heightDp = value)
            binding.labelHeight.text = "Height: ${value}dp"
            saveAndSync(restartService = false)
        }
        setupSlider(binding.sliderOffsetY) { value ->
            config = config.copy(offsetYDp = value)
            binding.labelOffsetY.text = "Vertical (Y) offset: ${value}dp"
            saveAndSync(restartService = false)
        }
        setupSlider(binding.sliderOffsetX) { value ->
            config = config.copy(offsetXDp = value)
            binding.labelOffsetX.text = "Horizontal (X) offset: ${value}dp"
            saveAndSync(restartService = false)
        }
        setupSlider(binding.sliderRadius) { value ->
            config = config.copy(cornerRadiusDp = value)
            binding.labelRadius.text = "Corner radius: ${value}dp"
            saveAndSync(restartService = false)
        }
    }

    private fun setupSlider(slider: Slider, onChanged: (Int) -> Unit) {
        slider.addOnChangeListener { _, value, fromUser ->
            if (!fromUser || updatingUi) return@addOnChangeListener
            onChanged(value.toInt())
        }
    }

    private fun renderConfigToUi() {
        updatingUi = true
        binding.switchEnabled.isChecked = config.enabled
        binding.switchAccessibilityMode.isChecked = config.useAccessibilityOverlay
        binding.switchHideLandscape.isChecked = config.hideInLandscape
        binding.switchHideMedia.isChecked = config.hideWhenMediaPlaying
        binding.switchHideOngoing.isChecked = config.hideWhenOngoingAlert

        binding.sliderWidth.value = config.widthDp.toFloat().coerceIn(72f, 220f)
        binding.labelWidth.text = "Width: ${config.widthDp}dp"

        binding.sliderHeight.value = config.heightDp.toFloat().coerceIn(24f, 56f)
        binding.labelHeight.text = "Height: ${config.heightDp}dp"

        binding.sliderOffsetY.value = config.offsetYDp.toFloat().coerceIn(0f, 60f)
        binding.labelOffsetY.text = "Vertical (Y) offset: ${config.offsetYDp}dp"

        binding.sliderOffsetX.value = config.offsetXDp.toFloat().coerceIn(-160f, 160f)
        binding.labelOffsetX.text = "Horizontal (X) offset: ${config.offsetXDp}dp"

        binding.sliderRadius.value = config.cornerRadiusDp.toFloat().coerceIn(10f, 32f)
        binding.labelRadius.text = "Corner radius: ${config.cornerRadiusDp}dp"
        updatingUi = false
    }

    private fun refreshPermissionStatus() {
        val overlayOk = Settings.canDrawOverlays(this)
        val notifOk = NotificationManagerCompat.getEnabledListenerPackages(this)
            .contains(packageName)
        val a11yOk = IslandEventBus.isAccessibilityOverlayActive
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val batteryOk = pm.isIgnoringBatteryOptimizations(packageName)

        binding.btnGrantOverlay.text =
            if (overlayOk) "Overlay Permission: Granted" else "Grant Display Over Other Apps"
        binding.btnGrantNotification.text =
            if (notifOk) "Auto-Hide Access: Active (1 Notch Only)" else "Enable Auto-Hide During Music/Alerts"
        binding.btnGrantAccessibility.text =
            if (a11yOk) "Accessibility Overlay: Active" else "Enable Accessibility Overlay (Optional)"
        binding.btnBatterySettings.text =
            if (batteryOk) "Battery Optimization: Unrestricted" else "Keep Alive (Battery Settings)"
    }

    private fun openSafely(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun saveAndSync(restartService: Boolean = true) {
        IslandConfig.save(this, config)
        if (restartService) {
            IslandOverlayService.sync(this)
        }
    }
}
