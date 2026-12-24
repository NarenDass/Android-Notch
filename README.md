# Notch Island (Android Always-On Cutout Pill)

A minimal, near-zero-battery always-on `#000000` iPhone-style cutout pill designed to sit **seamlessly alongside your phone's built-in Live Alerts** (such as **ColorOS 17 / Android 17** on **OPPO Reno 15c**).

## Why It Uses Almost Zero Battery

- **Static pure-black `#000000` `View`:** Drawn once. On AMOLED displays like the OPPO Reno 15c, pure black pixels are physically off.
- **Full touch pass-through (`FLAG_NOT_TOUCHABLE`):** Every tap passes straight through to your phone's built-in Live Alerts underneath.
- **No duplicate bloat:** Zero `NotificationListenerService`, zero `MediaSessionManager`, zero animations, zero timers, zero WakeLocks, zero `INTERNET` permission.
- **Zero accessibility event scraping:** Optional `AccessibilityService` mode subscribes to **no** accessibility events and sets `canRetrieveWindowContent="false"`—used solely for `TYPE_ACCESSIBILITY_OVERLAY` placement over the status bar and lock screen.
- **Auto-hide in landscape mode.**
- **Minified & shrunk release APK** (`isMinifyEnabled = true`, `isShrinkResources = true`).

## Project Structure

```text
notch android/
├── .github/workflows/build-apk.yml
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/gradle-wrapper.properties
├── preview.html
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/notchisland/app/
        │   ├── BootReceiver.kt
        │   ├── IslandAccessibilityService.kt
        │   ├── IslandConfig.kt
        │   ├── IslandEventBus.kt
        │   ├── IslandOverlayController.kt
        │   ├── IslandOverlayService.kt
        │   └── MainActivity.kt
        └── res/
            ├── drawable/
            ├── layout/activity_main.xml
            ├── mipmap-anydpi-v26/
            ├── values/
            └── xml/accessibility_service_config.xml
```

## Cloud Build via GitHub Actions

[`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) automatically builds `NotchIsland-debug.apk` on GitHub using **JDK 17 + Android SDK 35 + Gradle 8.9** every time you push to `main`:

- **Direct phone download:** **Releases → `latest` → `NotchIsland-debug.apk`** (no unzip needed).
- **Backup artifact:** **Actions → Build Android APK → Artifacts**.

## Phone Setup (OPPO Reno 15c / ColorOS 17 / Android 17)

1. Download and install `NotchIsland-debug.apk` from **Releases → `latest`**.
2. Open **Notch Island**:
   - Tap **Grant Display Over Other Apps** and allow it.
   - *(Recommended so the pill covers the status bar & lock screen)*:
     1. Tap **Enable Accessibility Overlay (Optional)** and try toggling **Notch Island Overlay** ON once (if blocked by *Restricted setting*, tap **OK** first so the override unlocks).
     2. Open **Settings → Apps → App management → Notch Island → ⋮ → Allow restricted settings** and confirm your PIN/fingerprint.
     3. Return to Accessibility, enable **Notch Island Overlay**, then toggle **Use Accessibility Overlay** ON in Notch Island.
   - Tap **Keep Alive (Battery Settings)** and allow background activity / auto-launch on ColorOS 17.
3. Tap **Enable Auto-Hide During Music/Alerts** → allow **Notch Island Live Alert Auto-Hide** (uses zero message reading/decoding—only checks whether music, calls, or timers are active so our cutout hides and ColorOS 17 Live Alerts shows alone with **never two notches**!).
4. Tap **Auto-Detect Camera Cutout** (centers both horizontally and vertically over the hole-punch), then fine-tune sliders if needed.
