package com.minimaltv.launcher.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Minimal SharedPreferences store for launcher settings and focus restoration.
 * Uses asynchronous apply() writes to avoid disk I/O stalls on the UI thread.
 */
class LauncherPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var lastFocusedPackage: String?
        get() = prefs.getString(KEY_LAST_FOCUSED_PACKAGE, null)
        set(value) {
            if (value == lastFocusedPackage) return
            prefs.edit().putString(KEY_LAST_FOCUSED_PACKAGE, value).apply()
        }

    var includeMobileApps: Boolean
        get() = prefs.getBoolean(KEY_INCLUDE_MOBILE_APPS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_INCLUDE_MOBILE_APPS, value).apply()
        }

    /**
     * 0 = Auto (5 columns at 1920x1080), or explicit override (4, 5, or 6).
     */
    var columnCountOverride: Int
        get() = prefs.getInt(KEY_COLUMN_COUNT, 0)
        set(value) {
            prefs.edit().putInt(KEY_COLUMN_COUNT, value.coerceIn(0, 6)).apply()
        }

    companion object {
        private const val PREFS_NAME = "minimal_tv_launcher_prefs"
        private const val KEY_LAST_FOCUSED_PACKAGE = "last_focused_package"
        private const val KEY_INCLUDE_MOBILE_APPS = "include_mobile_apps"
        private const val KEY_COLUMN_COUNT = "column_count_override"
    }
}
