package com.minimaltv.launcher.data

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import com.minimaltv.launcher.model.AppEntry

/**
 * Handles deterministic, debounced application launching on Android TV.
 * Prefers Leanback launch intents, falls back to explicit component and standard launch intents,
 * and guards against rapid remote key-repeat bursts.
 */
class AppLauncher(private val packageManager: PackageManager) {

    private var lastLaunchTimestampMs: Long = 0L

    sealed class LaunchResult {
        object Launched : LaunchResult()
        object Debounced : LaunchResult()
        data class Failed(val reason: FailureReason) : LaunchResult()
    }

    enum class FailureReason {
        NOT_FOUND,
        SECURITY_ERROR
    }

    fun launch(context: Context, entry: AppEntry): LaunchResult {
        val now = SystemClock.elapsedRealtime()
        if (now - lastLaunchTimestampMs < LAUNCH_DEBOUNCE_MS) {
            return LaunchResult.Debounced
        }

        val intent = buildLaunchIntent(entry)
            ?: return LaunchResult.Failed(FailureReason.NOT_FOUND)

        return try {
            lastLaunchTimestampMs = now
            context.startActivity(intent)
            LaunchResult.Launched
        } catch (_: ActivityNotFoundException) {
            lastLaunchTimestampMs = 0L
            LaunchResult.Failed(FailureReason.NOT_FOUND)
        } catch (_: SecurityException) {
            lastLaunchTimestampMs = 0L
            LaunchResult.Failed(FailureReason.SECURITY_ERROR)
        }
    }

    private fun buildLaunchIntent(entry: AppEntry): Intent? {
        // 1. Prefer Android TV Leanback launch intent
        packageManager.getLeanbackLaunchIntentForPackage(entry.packageName)?.let { leanbackIntent ->
            leanbackIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            return leanbackIntent
        }

        // 2. Fall back to standard launcher intent
        packageManager.getLaunchIntentForPackage(entry.packageName)?.let { standardIntent ->
            standardIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            return standardIntent
        }

        // 3. Final fallback to explicit discovered ComponentName
        return Intent(Intent.ACTION_MAIN).apply {
            addCategory(
                if (entry.isLeanback) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER
            )
            component = ComponentName(entry.packageName, entry.activityName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
    }

    companion object {
        private const val LAUNCH_DEBOUNCE_MS = 600L
    }
}
