package com.minimaltv.launcher.data

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Resources
import android.graphics.drawable.Drawable
import com.minimaltv.launcher.model.AppEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

/**
 * Discovers installed launchable applications using PackageManager on Dispatchers.IO.
 * Respects Android 11 (API 30) package visibility declared via <queries> in AndroidManifest.xml.
 */
class AppRepository(
    private val packageManager: PackageManager,
    private val selfPackageName: String,
    private val iconCache: AppIconCache
) {

    /**
     * Queries CATEGORY_LEANBACK_LAUNCHER first, then optionally falls back to CATEGORY_LAUNCHER.
     * Deduplicates by packageName (preferring Leanback activities), excludes non-launchable
     * entries and this launcher itself, and sorts alphabetically.
     */
    suspend fun loadInstalledApps(includeMobileFallback: Boolean): List<AppEntry> =
        withContext(Dispatchers.IO) {
            val deduplicated = LinkedHashMap<String, AppEntry>(48)

            val leanbackIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            }
            collectResolveInfos(
                resolveInfos = safeQueryIntentActivities(leanbackIntent),
                isLeanback = true,
                target = deduplicated
            )

            if (includeMobileFallback) {
                val standardIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                collectResolveInfos(
                    resolveInfos = safeQueryIntentActivities(standardIntent),
                    isLeanback = false,
                    target = deduplicated
                )
            }

            val collator = Collator.getInstance(Locale.getDefault()).apply {
                strength = Collator.PRIMARY
            }

            deduplicated.values.sortedWith { a, b ->
                val labelCompare = collator.compare(a.label, b.label)
                if (labelCompare != 0) labelCompare else a.packageName.compareTo(b.packageName)
            }
        }

    /**
     * Resolves an application's native Drawable icon on Dispatchers.IO with LRU caching
     * and safe fallbacks for missing icons or recently removed packages.
     */
    suspend fun loadAppIcon(entry: AppEntry, resources: Resources): Drawable =
        withContext(Dispatchers.IO) {
            iconCache.get(entry.packageName, resources)?.let { return@withContext it }

            val loaded = resolveNativeDrawable(entry)
            iconCache.put(entry.packageName, loaded)
            loaded.constantState?.newDrawable(resources) ?: loaded
        }

    fun getCachedIcon(packageName: String, resources: Resources): Drawable? {
        return iconCache.get(packageName, resources)
    }

    fun invalidateIcon(packageName: String) {
        iconCache.remove(packageName)
    }

    private fun safeQueryIntentActivities(intent: Intent): List<ResolveInfo> {
        return try {
            packageManager.queryIntentActivities(intent, 0)
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
    }

    private fun collectResolveInfos(
        resolveInfos: List<ResolveInfo>,
        isLeanback: Boolean,
        target: MutableMap<String, AppEntry>
    ) {
        for (info in resolveInfos) {
            val activityInfo = info.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            val actName = activityInfo.name ?: continue

            if (pkg == selfPackageName) continue
            if (!activityInfo.exported) continue
            if (target.containsKey(pkg)) continue

            // Verify at least one launch path exists before exposing the app tile.
            if (!isLaunchable(pkg, isLeanback)) continue

            val rawLabel = try {
                info.loadLabel(packageManager)?.toString()?.trim()
            } catch (_: RuntimeException) {
                null
            }
            val label = if (!rawLabel.isNullOrEmpty()) rawLabel else pkg

            target[pkg] = AppEntry(
                packageName = pkg,
                activityName = actName,
                label = label,
                isLeanback = isLeanback
            )
        }
    }

    private fun isLaunchable(packageName: String, isLeanback: Boolean): Boolean {
        return try {
            if (isLeanback && packageManager.getLeanbackLaunchIntentForPackage(packageName) != null) {
                true
            } else {
                packageManager.getLaunchIntentForPackage(packageName) != null ||
                    packageManager.getLeanbackLaunchIntentForPackage(packageName) != null
            }
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun resolveNativeDrawable(entry: AppEntry): Drawable {
        val component = ComponentName(entry.packageName, entry.activityName)
        return try {
            packageManager.getActivityIcon(component)
        } catch (_: PackageManager.NameNotFoundException) {
            resolveApplicationIconOrDefault(entry.packageName)
        } catch (_: Resources.NotFoundException) {
            resolveApplicationIconOrDefault(entry.packageName)
        } catch (_: OutOfMemoryError) {
            iconCache.clear()
            packageManager.defaultActivityIcon
        }
    }

    private fun resolveApplicationIconOrDefault(packageName: String): Drawable {
        return try {
            packageManager.getApplicationIcon(packageName)
        } catch (_: PackageManager.NameNotFoundException) {
            packageManager.defaultActivityIcon
        } catch (_: Resources.NotFoundException) {
            packageManager.defaultActivityIcon
        } catch (_: OutOfMemoryError) {
            iconCache.clear()
            packageManager.defaultActivityIcon
        }
    }
}
