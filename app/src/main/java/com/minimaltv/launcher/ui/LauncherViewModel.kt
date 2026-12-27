package com.minimaltv.launcher.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.minimaltv.launcher.data.AppRepository
import com.minimaltv.launcher.data.LauncherPreferences
import com.minimaltv.launcher.model.AppEntry
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LauncherUiState(
    val apps: List<AppEntry> = emptyList(),
    val isLoading: Boolean = true,
    val includeMobileApps: Boolean = true,
    val columnCountOverride: Int = 0
)

/**
 * Lightweight MVVM ViewModel coordinating background PackageManager queries
 * and preserving the app list across configuration changes.
 */
class LauncherViewModel(
    private val repository: AppRepository,
    private val preferences: LauncherPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LauncherUiState(
            includeMobileApps = preferences.includeMobileApps,
            columnCountOverride = preferences.columnCountOverride
        )
    )
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    var lastFocusedPackage: String? = preferences.lastFocusedPackage
        private set

    private var refreshJob: Job? = null

    init {
        refreshApps()
    }

    fun refreshApps(changedPackageName: String? = null) {
        if (changedPackageName != null) {
            repository.invalidateIcon(changedPackageName)
        }
        refreshJob?.cancel()
        val includeMobile = preferences.includeMobileApps
        refreshJob = viewModelScope.launch {
            val loadedApps = repository.loadInstalledApps(includeMobileFallback = includeMobile)
            _uiState.value = LauncherUiState(
                apps = loadedApps,
                isLoading = false,
                includeMobileApps = includeMobile,
                columnCountOverride = preferences.columnCountOverride
            )
        }
    }

    fun onAppFocused(packageName: String) {
        lastFocusedPackage = packageName
        preferences.lastFocusedPackage = packageName
    }

    fun setIncludeMobileApps(enabled: Boolean) {
        preferences.includeMobileApps = enabled
        refreshApps()
    }

    fun setColumnCountOverride(columns: Int) {
        preferences.columnCountOverride = columns
        _uiState.value = _uiState.value.copy(columnCountOverride = preferences.columnCountOverride)
    }

    class Factory(
        private val repository: AppRepository,
        private val preferences: LauncherPreferences
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(LauncherViewModel::class.java)) {
                return LauncherViewModel(repository, preferences) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
