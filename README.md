# Notch Island (Android Dynamic Island APK)

An ultra-lightweight, always-on iPhone-style cutout pill for Android built with native Kotlin Views and Android's built-in system APIs.

## Why It Uses Very Little Battery

- **Pure native Android `View` overlay (no Jetpack Compose runtime in background):** Minimal RAM and zero recomposition overhead 24/7.
- **AMOLED pure black (`#000000`):** On OLED/AMOLED displays, black pixels are physically turned off while the pill is idle.
- **Zero idle redraws & zero polling:** In the idle cutout state there are no timers, no animation loops, and no WakeLocks.
- **100% event-driven:**
  - `NotificationListenerService` wakes only when a real notification arrives or clears (ongoing/summary spam is ignored).
  - `MediaSessionManager` + `MediaController.Callback` updates only on play/pause/track changes.
  - `ACTION_POWER_CONNECTED` / `ACTION_POWER_DISCONNECTED` handles charging popups with no battery polling.
- **Zero accessibility event scraping:** Optional `AccessibilityService` mode subscribes to **no** accessibility events and sets `canRetrieveWindowContent="false"`, so Android never wakes it when scrolling or typing—it only provides `TYPE_ACCESSIBILITY_OVERLAY` for status bar & lock screen positioning.
- **Screen-off pause:** Immediately stops all animations and progress updates on `ACTION_SCREEN_OFF`.
- **Optional animated music bars:** Off by default; progress bar ticks once per second **only** while expanded, playing, and screen is on.
- **No `INTERNET` permission & no `WAKE_LOCK` permission.**
- **Shrunk & minified release build** (`isMinifyEnabled = true`, `isShrinkResources = true`).

## Features

- **Always-visible pure-black cutout pill** that wraps your phone's camera cutout like an iPhone Dynamic Island.
- **Auto-detect camera cutout (`DisplayCutout` API)** + manual calibration sliders (`Width`, `Height`, `X offset`, `Y offset`, `Corner radius`).
- **Two overlay modes:**
  - Standard (`TYPE_APPLICATION_OVERLAY` — Display over other apps)
  - Optional Accessibility (`TYPE_ACCESSIBILITY_OVERLAY` — sits cleanly over status bar & lock screen with no ongoing foreground notification)
- **Built-in event support:** Incoming notifications (Open / Dismiss), music/media playback (album art, title/artist, Play/Pause/Prev/Next, progress bar), and charging/battery popup.
- **Gestures:** Tap to expand/open, long-press to toggle expand/collapse, swipe up or sideways to dismiss/collapse.
- **Auto-hide in landscape mode.**

## Project Structure

```text
notch android/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/gradle-wrapper.properties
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
        │   ├── IslandNotificationListener.kt
        │   ├── IslandOverlayController.kt
        │   ├── IslandOverlayService.kt
        │   ├── IslandPillView.kt
        │   ├── IslandState.kt
        │   └── MainActivity.kt
        └── res/
            ├── drawable/
            ├── layout/activity_main.xml
            ├── mipmap-anydpi-v26/
            ├── values/
            └── xml/accessibility_service_config.xml
```

## Build the APK

### Requirements
- **JDK 17 or JDK 21** (Note: Android Gradle Plugin `8.7.3` does not support JDK 26 directly; if you have JDK 26 installed, select Android Studio's bundled JBR 17/21 or install JDK 17/21.)
- **Android SDK 35** (`compileSdk = 35`, `minSdk = 26`).

### Option 1: Android Studio (Easiest)
1. Open `N:\TV-Audit\notch android` in Android Studio.
2. Let Gradle sync (it will download Gradle 8.9 and the three minimal AndroidX/Material dependencies).
3. Run **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Find the APK at `app/build/outputs/apk/debug/app-debug.apk`.

### Option 2: Command Line (after installing Android SDK + Gradle/wrapper)
```powershell
gradle wrapper
.\gradlew.bat assembleDebug
```
For the smallest, fastest, lowest-memory build:
```powershell
.\gradlew.bat assembleRelease
```

## Phone Setup After Installing the APK (OPPO Reno 15c / ColorOS 16)

Because **OPPO Reno 15c** runs **Android 16 (ColorOS 16)** with a **6.57" 1080p AMOLED** center hole-punch display:

1. **Install the APK:** Download `NotchIsland-debug.apk` from the repo's **Releases → latest** page on your phone and tap it to install (*Allow from this source* if prompted).
2. **Allow Restricted Settings (Android 16 requirement for sideloaded APKs):**
   - Go to **Settings → Apps → App management → Notch Island → ⋮ (top right) → Allow restricted settings**.
   - *(Without this, Android 16 greys out Notification Access and Accessibility for sideloaded APKs.)*
3. Open **Notch Island**:
   - Tap **Grant Display Over Other Apps** and allow it.
   - Tap **Grant Notification Access** and enable **Notch Island Listener**.
   - *(Recommended for exact cutout look)* Tap **Enable Accessibility Overlay (Optional)** → enable **Notch Island Overlay** → toggle **Use Accessibility Overlay** ON.
4. **Prevent ColorOS from killing the pill:**
   - **Settings → Apps → App management → Notch Island → Battery usage → Allow background activity** ON and **Auto-launch** ON.
5. **Calibrate to your hole-punch:**
   - Tap **Auto-Detect Camera Cutout** (default starts at `126×34dp`, centered like an iPhone pill), then fine-tune sliders if needed.
6. **Battery saver tip:**
   - Keep **Animated music bars** OFF. Your Reno 15c has an **AMOLED** screen, so the pure `#000000` pill consumes virtually zero display power while idle.
7. *(Optional)* In **Settings → Notifications & Quick Settings → Live Alerts**, disable any duplicate ColorOS alerts you prefer to see inside Notch Island instead.

## Cloud Build via GitHub Actions

This repo includes [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml), which automatically builds `NotchIsland-debug.apk` on GitHub using **JDK 17 + Android SDK + Gradle 8.9** every time you push to `main`.

- **Direct phone download:** Open your repo on GitHub → **Releases → latest → `NotchIsland-debug.apk`** (no unzip needed).
- **Artifact backup:** Also available under **Actions → Build Android APK → Artifacts**.
