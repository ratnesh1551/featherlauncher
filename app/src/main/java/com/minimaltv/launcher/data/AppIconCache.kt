package com.minimaltv.launcher.data

import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.LruCache

/**
 * Bounded in-memory LRU cache for native Android application Drawables.
 * Tuned for 1 GB RAM devices: limits retained icon count and supports immediate
 * eviction on ComponentCallbacks2 trim events or package updates.
 */
class AppIconCache(maxEntries: Int) {

    private val cache = LruCache<String, Drawable>(maxEntries.coerceAtLeast(10))

    fun get(packageName: String, resources: Resources): Drawable? {
        val cached = cache.get(packageName) ?: return null
        // Clone constantState when available so ImageView state never leaks across recycled holders
        // while still sharing the underlying bitmap/texture memory without copying pixels.
        return cached.constantState?.newDrawable(resources) ?: cached
    }

    fun put(packageName: String, drawable: Drawable) {
        cache.put(packageName, drawable)
    }

    fun remove(packageName: String) {
        cache.remove(packageName)
    }

    fun trimToSize(maxSize: Int) {
        cache.trimToSize(maxSize.coerceAtLeast(0))
    }

    fun clear() {
        cache.evictAll()
    }
}
