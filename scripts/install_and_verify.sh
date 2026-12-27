#!/usr/bin/env bash
# Installs APK on connected Android TV via ADB and verifies Manifest Home & Leanback registration.
set -euo pipefail

APK_PATH="${1:-app/build/outputs/apk/release/app-release.apk}"
PKG="com.minimaltv.launcher"

if [[ ! -f "$APK_PATH" ]]; then
  echo "ERROR: APK not found at $APK_PATH"
  echo "Build first with: gradle assembleRelease"
  exit 1
fi

echo "=== 1. APK Size ==="
ls -lh "$APK_PATH"
stat -c "Exact bytes: %s" "$APK_PATH" 2>/dev/null || stat -f "Exact bytes: %z" "$APK_PATH"

echo ""
echo "=== 2. Installing onto connected ADB target ==="
adb install -r "$APK_PATH"

echo ""
echo "=== 3. Verifying HOME intent resolution ==="
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME

echo ""
echo "=== 4. Verifying LEANBACK_LAUNCHER resolution ==="
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER "$PKG"

echo ""
echo "=== 5. Verifying Package Permissions (Confirming NO QUERY_ALL_PACKAGES) ==="
adb shell dumpsys package "$PKG" | grep -E "requested permissions:|QUERY_ALL_PACKAGES" || echo "Confirmed: QUERY_ALL_PACKAGES not requested."

echo ""
echo "=== 6. Installed Disk Footprint ==="
APK_REMOTE_PATH=$(adb shell pm path "$PKG" | tr -d '\r' | sed 's/package://')
adb shell ls -lh "$APK_REMOTE_PATH"

echo ""
echo "Done. To open Android's native Default Home selector without root, run:"
echo "  adb shell am start -a android.settings.HOME_SETTINGS"
