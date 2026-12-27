package com.minimaltv.launcher.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

/**
 * Dynamic BroadcastReceiver listening for package install, update, and removal events.
 * Eliminates periodic polling and refreshes the app grid strictly on system package changes.
 */
class PackageChangeReceiver(
    private val onPackageChanged: (changedPackageName: String?) -> Unit
) : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val action = intent?.action ?: return

        // During an app update, Android emits ACTION_PACKAGE_REMOVED with EXTRA_REPLACING=true
        // followed immediately by ACTION_PACKAGE_ADDED / ACTION_PACKAGE_REPLACED.
        // Skip the intermediate removal to prevent redundant PackageManager queries.
        if (action == Intent.ACTION_PACKAGE_REMOVED &&
            intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
        ) {
            return
        }

        val packageName = intent.data?.schemeSpecificPart
        onPackageChanged(packageName)
    }

    companion object {
        fun createIntentFilter(): IntentFilter {
            return IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
        }
    }
}
