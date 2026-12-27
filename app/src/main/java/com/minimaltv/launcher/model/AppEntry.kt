package com.minimaltv.launcher.model

/**
 * Allocation-light immutable model for a single launchable application.
 * Icons are intentionally excluded from the model and resolved lazily via AppIconCache
 * so DiffUtil comparisons stay fast and Drawables are never retained in ViewModel state.
 */
data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val isLeanback: Boolean
)
