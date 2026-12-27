# Minimal TV Launcher (Android TV · API 30 · 1 GB RAM)

An ultra-lightweight, offline-only Android TV Home launcher written in Kotlin with Native Android Views (`RecyclerView` + `GridLayoutManager`), engineered specifically for 1 GB RAM / 8 GB storage Xiaomi Mi Android TV 43-inch (1920×1080, Android 11 / API 30).

## Architecture Summary

- **Zero Bloat Stack**: `ComponentActivity` (no AppCompat, no Material Components, no Jetpack Compose, no Glide/Coil, no Room, no Hilt, no Firebase, no networking).
- **Android 11 Package Visibility**: Uses explicit `<queries>` intents (`CATEGORY_LEANBACK_LAUNCHER` + `CATEGORY_LAUNCHER`) in `AndroidManifest.xml` without requesting `QUERY_ALL_PACKAGES`.
- **Off-Main-Thread Discovery & Lazy Icon Loading**: `AppRepository` executes `PackageManager` queries and `Drawable` resolution on `Dispatchers.IO`, caching icons in a bounded `LruCache` (60 entries max) that evicts on `onTrimMemory` / `onLowMemory`.
- **Event-Driven Updates**: Dynamic `PackageChangeReceiver` refreshes the `DiffUtil`-backed `ListAdapter` only when packages are installed, updated, or removed. No polling or background services.
- **TV Remote Focus Integrity**: Pure `#000000` background, `itemAnimator = null`, crisp `2dp` white focus border, remote key-repeat launch debounce (`600ms`), and deterministic focus restoration via `SharedPreferences`.

## 1. Building Debug & Signed Release APKs

Prerequisites: Android Studio (Flamingo / Giraffe / Iguana or newer), JDK 11 or 17, Android SDK Platform 30.

### Generate a Release Keystore (one-time)

```bash
keytool -genkeypair -v \
  -keystore minimal-tv-release.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias minimaltv
```

Copy `keystore.properties.example` to `keystore.properties` and fill in your passwords.

### Compile Debug & Release APKs

```bash
# From inside the android-tv-launcher/ directory (or via Android Studio Gradle panel):
gradle assembleDebug
gradle assembleRelease
```

Outputs:
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Signed Release APK: `app/build/outputs/apk/release/app-release.apk`

## 2. Sideloading onto Xiaomi / Mi Android TV

### Option A: Wireless ADB (Recommended)

1. On Mi TV: **Settings → Device Preferences → About → Build** (click 7 times to enable Developer Options).
2. Enable **Settings → Device Preferences → Developer Options → USB Debugging**.
3. Note TV IP under **Settings → Network & Internet**.
4. Connect and install from your computer:

```bash
adb connect <TV_IP>:5555
adb install -r app/build/outputs/apk/release/app-release.apk
```

### Option B: USB Flash Drive

1. Copy `app-release.apk` to a FAT32 USB drive.
2. Insert into Mi TV USB port, enable **Settings → Device Preferences → Security & Restrictions → Unknown Sources** for your file manager, and install the APK.

## 3. Selecting as Default Home Launcher (No Root, No PatchWall Removal)

Minimal TV registers `ACTION_MAIN` + `CATEGORY_HOME` + `CATEGORY_DEFAULT` + `CATEGORY_LEANBACK_LAUNCHER` cleanly without disabling Xiaomi PatchWall or Android TV Home.

1. Open **Settings → Apps → See all apps → Minimal TV** (or **Settings → Apps → Default apps → Home app** on stock Android 11 TV).
2. If Xiaomi firmware hides the Default Home selector in Settings, press **HOME** once after installing or launch Android's standard Home chooser via ADB (no root required):

```bash
adb shell am start -a android.settings.HOME_SETTINGS
```

3. Select **Minimal TV** and choose **Always**.
4. To revert to stock Android TV Home / PatchWall at any time, run the same Settings screen and pick the original launcher.

## 4. Profiling & Verification on Target Hardware

Run the included ADB scripts with your Mi TV connected to capture real measurements against your device baseline:

```bash
chmod +x scripts/*.sh
./scripts/install_and_verify.sh app/build/outputs/apk/release/app-release.apk
./scripts/profile_launcher.sh com.minimaltv.launcher com.google.android.tvlauncher
./scripts/low_memory_stress_test.sh com.minimaltv.launcher
```

## Build without installing Android Studio (GitHub Actions)

This repository includes `.github/workflows/build-apk.yml`. Upload the project to a GitHub repository, open the **Actions** tab, select **Build Minimal TV Launcher APK**, and choose **Run workflow**. When the workflow completes, download the `MinimalTvLauncher-debug-apk` artifact. The debug APK is signed with the standard debug key and is intended for testing/sideloading, not Play Store distribution.


## Home screen controls added

The home screen now includes a compact top bar with:
- Live local date and time.
- A separate Wi-Fi launcher menu that opens Android's compact Internet panel.
- A separate Bluetooth launcher menu that opens Android's compact Bluetooth panel.
- An Input menu with HDMI, AV and Live TV choices that hands off to the TV's system input selector.
- A visible Settings button for the existing launcher options.

Android 10 and later restrict ordinary third-party apps from silently toggling Wi-Fi or Bluetooth. The launcher therefore opens the supported system quick-control panels for the actual connection changes. Direct HDMI/AV source switching is vendor-specific; the Input menu opens the TV input selector rather than claiming to switch a source directly.
