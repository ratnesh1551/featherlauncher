package com.minimaltv.launcher.ui

import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.minimaltv.launcher.R
import com.minimaltv.launcher.data.AppRepository
import com.minimaltv.launcher.model.AppEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Memory-efficient RecyclerView ListAdapter using DiffUtil and asynchronous lazy icon loading.
 * Avoids main-thread icon decoding and prevents stale icon binding during rapid D-pad scrolling.
 */
class AppGridAdapter(
    private val repository: AppRepository,
    private val iconLoadScope: CoroutineScope,
    private val onAppClick: (AppEntry) -> Unit,
    private val onAppLongClick: (AppEntry) -> Boolean,
    private val onAppFocus: (AppEntry) -> Unit
) : ListAdapter<AppEntry, AppGridAdapter.AppViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_app_tile, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: AppViewHolder) {
        super.onViewRecycled(holder)
        holder.clear()
    }

    inner class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val iconView: ImageView = itemView.findViewById(R.id.appIcon)
        private val labelView: TextView = itemView.findViewById(R.id.appLabel)

        private var boundEntry: AppEntry? = null
        private var iconJob: Job? = null

        init {
            itemView.setOnClickListener {
                boundEntry?.let(onAppClick)
            }
            itemView.setOnLongClickListener {
                boundEntry?.let(onAppLongClick) ?: false
            }
            // Guard against TV remote key-repeat bursts firing repeated launches when held down
            itemView.setOnKeyListener { _, keyCode, event ->
                if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) &&
                    event.action == KeyEvent.ACTION_DOWN &&
                    event.repeatCount > 0
                ) {
                    true
                } else {
                    false
                }
            }
            itemView.setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) {
                    boundEntry?.let(onAppFocus)
                }
            }
        }

        fun bind(entry: AppEntry) {
            boundEntry = entry
            labelView.text = entry.label
            itemView.contentDescription = entry.label

            iconJob?.cancel()

            val resources = itemView.resources
            val cached = repository.getCachedIcon(entry.packageName, resources)
            if (cached != null) {
                iconView.setImageDrawable(cached)
                return
            }

            // Clear stale recycled icon immediately before off-thread load completes
            iconView.setImageDrawable(null)
            val expectedPackage = entry.packageName
            iconJob = iconLoadScope.launch {
                val drawable = repository.loadAppIcon(entry, resources)
                if (boundEntry?.packageName == expectedPackage) {
                    iconView.setImageDrawable(drawable)
                }
            }
        }

        fun clear() {
            iconJob?.cancel()
            iconJob = null
            boundEntry = null
            iconView.setImageDrawable(null)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<AppEntry>() {
        override fun areItemsTheSame(oldItem: AppEntry, newItem: AppEntry): Boolean {
            return oldItem.packageName == newItem.packageName
        }

        override fun areContentsTheSame(oldItem: AppEntry, newItem: AppEntry): Boolean {
            return oldItem == newItem
        }
    }
}
