#!/usr/bin/env bash
# Captures real ADB performance metrics for Minimal TV Launcher vs device stock launcher baseline.
# Usage: ./scripts/profile_launcher.sh [minimal_pkg] [baseline_pkg]
set -euo pipefail

PKG="${1:-com.minimaltv.launcher}"
BASELINE_PKG="${2:-com.google.android.tvlauncher}"
ACTIVITY="${PKG}/com.minimaltv.launcher.ui.MainActivity"
REPORT_FILE="profiling_report_$(date +%Y%m%d_%H%M%S).txt"

{
  echo "============================================================"
  echo "ANDROID TV LAUNCHER PROFILING REPORT"
  echo "Timestamp: $(date -u +"%Y-%m-%dT%H:%M:%SZ")"
  echo "Device Model: $(adb shell getprop ro.product.model | tr -d '\r')"
  echo "Android Version: $(adb shell getprop ro.build.version.release | tr -d '\r') (API $(adb shell getprop ro.build.version.sdk | tr -d '\r'))"
  echo "Display Size: $(adb shell wm size | tr -d '\r')"
  echo "Display Density: $(adb shell wm density | tr -d '\r')"
  echo "Total RAM:"
  adb shell cat /proc/meminfo | head -n 3
  echo "============================================================"

  echo ""
  echo "--- 1. COLD LAUNCH TIME (5 iterations, force-stop before each) ---"
  for i in 1 2 3 4 5; do
    adb shell am force-stop "$PKG"
    sleep 1
    echo "Run $i:"
    adb shell am start -W -n "$ACTIVITY" | grep -E "TotalTime|WaitTime|LaunchState"
  done

  echo ""
  echo "--- 2. WARM LAUNCH TIME (5 iterations, return via Settings then HOME) ---"
  for i in 1 2 3 4 5; do
    adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1
    sleep 1
    echo "Run $i:"
    adb shell am start -W -n "$ACTIVITY" | grep -E "TotalTime|WaitTime|LaunchState"
  done

  echo ""
  echo "--- 3. IDLE MEMORY USAGE (Minimal TV vs Baseline) ---"
  sleep 3
  echo "[Minimal TV: $PKG]"
  adb shell dumpsys meminfo "$PKG" | grep -E "TOTAL PSS:|Native Heap|Dalvik Heap|Graphics|Views:|Activities:" || true
  echo ""
  echo "[Baseline: $BASELINE_PKG]"
  adb shell dumpsys meminfo "$BASELINE_PKG" | grep -E "TOTAL PSS:|Native Heap|Dalvik Heap|Graphics|Views:|Activities:" || echo "Baseline package not running."

  echo ""
  echo "--- 4. IDLE CPU USAGE ---"
  adb shell top -b -n 1 | grep -E "PID|$PKG|$BASELINE_PKG" || true

  echo ""
  echo "--- 5. UI FRAME PERFORMANCE (gfxinfo) ---"
  adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
  # Simulate D-pad grid navigation (right x4, down x2, left x4, up x2)
  for key in 22 22 22 22 20 20 21 21 21 21 19 19; do
    adb shell input keyevent "$key"
    sleep 0.15
  done
  adb shell dumpsys gfxinfo "$PKG" | grep -E "Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile" || true

  echo ""
  echo "--- 6. GC & CRASH / ANR CHECK (logcat) ---"
  adb logcat -d -s AndroidRuntime:E ActivityManager:E dalvikvm:I art:I | grep -E "$PKG|ANR|FATAL" | tail -n 25 || echo "No crashes or ANRs logged."
} | tee "$REPORT_FILE"

echo ""
echo "Saved raw profiling measurements to: $REPORT_FILE"
