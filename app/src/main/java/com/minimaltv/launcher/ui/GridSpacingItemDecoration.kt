package com.minimaltv.launcher.ui

import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.RecyclerView

/**
 * Lightweight spacing decoration providing even cell gutters without wrapper ViewGroups.
 */
class GridSpacingItemDecoration(
    private val spacingPx: Int
) : RecyclerView.ItemDecoration() {

    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State
    ) {
        val half = spacingPx / 2
        outRect.set(half, half, half, half)
    }
}
