package com.minimaltv.launcher

import android.app.Application
import android.content.ComponentCallbacks2
import com.minimaltv.launcher.data.AppIconCache
import com.minimaltv.launcher.data.AppLauncher
import com.minimaltv.launcher.data.AppRepository
import com.minimaltv.launcher.data.LauncherPreferences

/**
 * Minimal Application singleton container.
 * Avoids DI framework reflection/codegen overhead on 1 GB RAM hardware and
 * responds directly to Android memory trim callbacks to release icon cache memory.
 */
class MinimalLauncherApp : Application() {

    lateinit var preferences: LauncherPreferences
        private set

    lateinit var iconCache: AppIconCache
        private set

    lateinit var appRepository: AppRepository
        private set

    lateinit var appLauncher: AppLauncher
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = LauncherPreferences(this)
        iconCache = AppIconCache(maxEntries = MAX_CACHED_ICONS)
        appRepository = AppRepository(
            packageManager = packageManager,
            selfPackageName = packageName,
            iconCache = iconCache
        )
        appLauncher = AppLauncher(packageManager)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                iconCache.clear()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                iconCache.trimToSize(TRIMMED_CACHED_ICONS)
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        iconCache.clear()
    }

    companion object {
        private const val MAX_CACHED_ICONS = 60
        private const val TRIMMED_CACHED_ICONS = 15
    }
}
