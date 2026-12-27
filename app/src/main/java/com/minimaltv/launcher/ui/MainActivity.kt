package com.minimaltv.launcher.ui

import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.minimaltv.launcher.MinimalLauncherApp
import com.minimaltv.launcher.R
import com.minimaltv.launcher.data.AppLauncher
import com.minimaltv.launcher.model.AppEntry
import com.minimaltv.launcher.receiver.PackageChangeReceiver
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Ultra-light Android TV Home Launcher Activity.
 *
 * Extends ComponentActivity directly (skipping AppCompat inflation overhead).
 * Displays a pure #000000 grid of launchable installed applications with native
 * D-pad focus navigation and deterministic focus restoration across app launches.
 */
class MainActivity : ComponentActivity() {

    private val appContainer: MinimalLauncherApp
        get() = application as MinimalLauncherApp

    private val viewModel: LauncherViewModel by viewModels {
        LauncherViewModel.Factory(appContainer.appRepository, appContainer.preferences)
    }

    private lateinit var recyclerView: RecyclerView
    private lateinit var emptyView: TextView
    private lateinit var dateTimeText: TextView
    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockUpdate = object : Runnable {
        override fun run() {
            if (::dateTimeText.isInitialized) {
                dateTimeText.text = SimpleDateFormat("EEE, dd MMM  •  hh:mm a", Locale.getDefault()).format(Date())
            }
            clockHandler.postDelayed(this, CLOCK_REFRESH_MS)
        }
    }
    private lateinit var gridLayoutManager: GridLayoutManager
    private lateinit var adapter: AppGridAdapter
    private lateinit var packageChangeReceiver: PackageChangeReceiver

    private var uiStateJob: Job? = null
    private var needsFocusRestore: Boolean = true
    private var activeColumnCount: Int = DEFAULT_COLUMNS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        recyclerView = findViewById(R.id.appGrid)
        emptyView = findViewById(R.id.emptyStateText)
        dateTimeText = findViewById(R.id.dateTimeText)
        findViewById<TextView>(R.id.settingsButton).setOnClickListener { showLauncherOptionsDialog() }
        findViewById<TextView>(R.id.inputButton).setOnClickListener { showInputSelectionDialog() }
        findViewById<TextView>(R.id.wifiButton).setOnClickListener { showConnectivityPanel(isBluetooth = false) }
        findViewById<TextView>(R.id.bluetoothButton).setOnClickListener { showConnectivityPanel(isBluetooth = true) }
        clockHandler.removeCallbacks(clockUpdate)
        clockUpdate.run()

        activeColumnCount = resolveSpanCount(appContainer.preferences.columnCountOverride)
        gridLayoutManager = GridLayoutManager(this, activeColumnCount)

        adapter = AppGridAdapter(
            repository = appContainer.appRepository,
            iconLoadScope = lifecycleScope,
            onAppClick = ::launchApp,
            onAppLongClick = ::showAppContextMenu,
            onAppFocus = { entry -> viewModel.onAppFocused(entry.packageName) }
        )

        recyclerView.apply {
            layoutManager = gridLayoutManager
            adapter = this@MainActivity.adapter
            setHasFixedSize(true)
            // Eliminate RecyclerView item animations to avoid CPU/GPU spikes and focus flicker
            itemAnimator = null
            // Conservative view cache sized for 1 GB RAM
            setItemViewCacheSize(10)
            descendantFocusability = RecyclerView.FOCUS_AFTER_DESCENDANTS
            addItemDecoration(
                GridSpacingItemDecoration(
                    resources.getDimensionPixelSize(R.dimen.grid_item_spacing)
                )
            )
        }

        // Standard HOME launcher behavior: pressing BACK never exits the Home screen
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Intentionally consumed on Home screen
            }
        })

        packageChangeReceiver = PackageChangeReceiver { changedPkg ->
            viewModel.refreshApps(changedPkg)
        }
        registerReceiver(packageChangeReceiver, PackageChangeReceiver.createIntentFilter())
    }

    override fun onStart() {
        super.onStart()
        uiStateJob?.cancel()
        uiStateJob = lifecycleScope.launch {
            viewModel.uiState.collect { state ->
                renderState(state)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        needsFocusRestore = true
        restoreFocusIfReady()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Pressing HOME while already on the launcher returns focus reliably to the first tile
        if (intent?.hasCategory(Intent.CATEGORY_HOME) == true) {
            focusIndex(0)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateSpanCount(viewModel.uiState.value.columnCountOverride)
    }

    override fun onStop() {
        uiStateJob?.cancel()
        uiStateJob = null
        super.onStop()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(packageChangeReceiver)
        } catch (_: IllegalArgumentException) {
            // Receiver was already unregistered
        }
        clockHandler.removeCallbacks(clockUpdate)
        recyclerView.adapter = null
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU && event?.repeatCount == 0) {
            showLauncherOptionsDialog()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun renderState(state: LauncherUiState) {
        updateSpanCount(state.columnCountOverride)

        val isEmpty = !state.isLoading && state.apps.isEmpty()
        emptyView.visibility = if (isEmpty) View.VISIBLE else View.GONE
        recyclerView.visibility = if (isEmpty) View.GONE else View.VISIBLE

        adapter.submitList(state.apps) {
            if (needsFocusRestore || !recyclerView.hasFocus()) {
                restoreFocusIfReady()
            }
        }
    }

    private fun updateSpanCount(overrideColumns: Int) {
        val target = resolveSpanCount(overrideColumns)
        if (target != activeColumnCount) {
            activeColumnCount = target
            gridLayoutManager.spanCount = target
        }
    }

    /**
     * Dynamically adapts column count to screen width in dp while defaulting to 5 columns
     * on standard 1920x1080 Full HD Android TV displays (960dp x 540dp at xhdpi).
     */
    private fun resolveSpanCount(overrideColumns: Int): Int {
        if (overrideColumns in MIN_COLUMNS..MAX_COLUMNS) {
            return overrideColumns
        }
        val metrics = resources.displayMetrics
        val horizontalPaddingPx = resources.getDimensionPixelSize(R.dimen.grid_horizontal_padding) * 2
        val availableWidthDp = ((metrics.widthPixels - horizontalPaddingPx) / metrics.density).toInt()
        val computed = (availableWidthDp / TARGET_TILE_WIDTH_DP).coerceIn(MIN_COLUMNS, MAX_COLUMNS)
        return if (computed == 0) DEFAULT_COLUMNS else computed
    }

    private fun restoreFocusIfReady() {
        val currentList = adapter.currentList
        if (currentList.isEmpty()) return

        val savedPackage = viewModel.lastFocusedPackage
        val targetIndex = if (savedPackage != null) {
            currentList.indexOfFirst { it.packageName == savedPackage }.takeIf { it >= 0 } ?: 0
        } else {
            0
        }

        needsFocusRestore = false
        focusIndex(targetIndex)
    }

    private fun focusIndex(index: Int) {
        if (index < 0 || index >= adapter.itemCount) return
        recyclerView.post {
            val viewAtPosition = gridLayoutManager.findViewByPosition(index)
            if (viewAtPosition != null) {
                viewAtPosition.requestFocus()
            } else {
                gridLayoutManager.scrollToPositionWithOffset(index, 0)
                recyclerView.post {
                    gridLayoutManager.findViewByPosition(index)?.requestFocus()
                }
            }
        }
    }

    private fun launchApp(entry: AppEntry) {
        viewModel.onAppFocused(entry.packageName)
        when (val result = appContainer.appLauncher.launch(this, entry)) {
            AppLauncher.LaunchResult.Launched,
            AppLauncher.LaunchResult.Debounced -> Unit
            is AppLauncher.LaunchResult.Failed -> {
                val messageRes = when (result.reason) {
                    AppLauncher.FailureReason.NOT_FOUND -> R.string.error_app_unavailable
                    AppLauncher.FailureReason.SECURITY_ERROR -> R.string.error_app_permission
                }
                Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show()
                viewModel.refreshApps(entry.packageName)
            }
        }
    }

    /**
     * Long-pressing DPAD_CENTER on a tile opens a lightweight native Android dialog
     * to open App Info or access minimal launcher preferences without cluttering the Home screen.
     */
    private fun showAppContextMenu(entry: AppEntry): Boolean {
        val options = arrayOf(
            getString(R.string.menu_open_app),
            getString(R.string.menu_app_info),
            getString(R.string.menu_launcher_options)
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(entry.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> launchApp(entry)
                    1 -> openAppInfo(entry.packageName)
                    2 -> showLauncherOptionsDialog()
                }
            }
            .show()
        return true
    }

    private fun openAppInfo(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
        } catch (_: RuntimeException) {
            Toast.makeText(this, R.string.error_app_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Minimal settings dialog triggered only by remote MENU button or tile long-press.
     * Persists preferences in SharedPreferences while keeping the Home UI 100% pure black.
     */
    private fun showLauncherOptionsDialog() {
        val state = viewModel.uiState.value
        val fallbackToggleLabel = if (state.includeMobileApps) {
            getString(R.string.option_mobile_apps_on)
        } else {
            getString(R.string.option_mobile_apps_off)
        }
        val columnsLabel = when (state.columnCountOverride) {
            0 -> getString(R.string.option_columns_auto, activeColumnCount)
            else -> getString(R.string.option_columns_fixed, state.columnCountOverride)
        }

        val items = arrayOf(
            fallbackToggleLabel,
            columnsLabel,
            getString(R.string.option_open_system_settings),
            getString(R.string.option_refresh_apps)
        )

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(R.string.menu_launcher_options)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> viewModel.setIncludeMobileApps(!state.includeMobileApps)
                    1 -> cycleColumnOverride(state.columnCountOverride)
                    2 -> openSystemSettings()
                    3 -> viewModel.refreshApps()
                }
            }
            .show()
    }

    private fun cycleColumnOverride(current: Int) {
        val next = when (current) {
            0 -> 4
            4 -> 5
            5 -> 6
            else -> 0
        }
        viewModel.setColumnCountOverride(next)
    }

    private fun openSystemSettings() {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: RuntimeException) {
            Toast.makeText(this, R.string.error_app_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Opens Android's compact system connectivity panel. Android 10+ restricts
     * ordinary apps from silently toggling Wi-Fi/Bluetooth, so the system panel
     * performs the actual changes with the user's confirmation.
     */
    private fun showConnectivityPanel(isBluetooth: Boolean) {
        val action = if (isBluetooth) {
            Settings.Panel.ACTION_BLUETOOTH
        } else {
            Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        }
        val title = if (isBluetooth) R.string.bluetooth_panel_title else R.string.wifi_panel_title
        val message = if (isBluetooth) R.string.bluetooth_panel_message else R.string.wifi_panel_message
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.open_quick_controls) { _, _ ->
                try {
                    startActivity(Intent(action))
                } catch (_: RuntimeException) {
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle(title)
                        .setMessage(R.string.connectivity_panel_unavailable)
                        .setPositiveButton(R.string.option_open_system_settings) { _, _ -> openSystemSettings() }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /**
     * Source switching is vendor-controlled on Android TV. Show the requested
     * source choices, then hand off to the Xiaomi/Android TV input selector;
     * third-party launchers cannot reliably switch HDMI tuners directly.
     */
    private fun showInputSelectionDialog() {
        val inputs = arrayOf(
            getString(R.string.input_hdmi_1),
            getString(R.string.input_hdmi_2),
            getString(R.string.input_hdmi_3),
            getString(R.string.input_av),
            getString(R.string.input_live_tv),
            getString(R.string.input_open_tv_menu)
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(R.string.input_selection_title)
            .setItems(inputs) { _, _ -> openTvInputSettings() }
            .show()
    }

    private fun openTvInputSettings() {
        try {
            startActivity(Intent(Settings.ACTION_TV_INPUT_SETTINGS))
        } catch (_: RuntimeException) {
            Toast.makeText(this, R.string.input_settings_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val CLOCK_REFRESH_MS = 30_000L
        private const val DEFAULT_COLUMNS = 5
        private const val MIN_COLUMNS = 4
        private const val MAX_COLUMNS = 6
        // 960dp (1920px @ xhdpi) minus 96dp overscan padding = 864dp -> 864 / 172 = 5 columns
        private const val TARGET_TILE_WIDTH_DP = 172
    }
}
