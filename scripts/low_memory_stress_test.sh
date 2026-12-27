#!/usr/bin/env bash
# Stress-tests Minimal TV Launcher under Android 11 low-memory trim events and Activity lifecycle cycles.
set -euo pipefail

PKG="${1:-com.minimaltv.launcher}"
ACTIVITY="${PKG}/com.minimaltv.launcher.ui.MainActivity"

echo "=== Starting Low-Memory & Leak Stress Test for $PKG ==="
adb shell am start -W -n "$ACTIVITY" >/dev/null
sleep 2

echo "Baseline Memory & Activity Count:"
adb shell dumpsys meminfo "$PKG" | grep -E "TOTAL PSS:|Activities:|Views:"

echo ""
echo "Sending TRIM_MEMORY_UI_HIDDEN..."
adb shell am send-trim-memory "$PKG" HIDDEN
sleep 1
adb shell dumpsys meminfo "$PKG" | grep -E "TOTAL PSS:|Activities:|Views:"

echo ""
echo "Sending TRIM_MEMORY_RUNNING_CRITICAL..."
adb shell am send-trim-memory "$PKG" RUNNING_CRITICAL
sleep 1
adb shell dumpsys meminfo "$PKG" | grep -E "TOTAL PSS:|Activities:|Views:"

echo ""
echo "Running 10 rapid app-switch + return-home cycles to verify zero Activity leaks..."
for i in $(seq 1 10); do
  adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1
  sleep 0.6
  adb shell input keyevent KEYCODE_HOME
  sleep 0.6
done

echo ""
echo "Post-Cycle Memory & Activity Count (Activities must remain <= 1):"
adb shell dumpsys meminfo "$PKG" | grep -E "TOTAL PSS:|Activities:|Views:"
echo "=== Stress Test Complete ==="
