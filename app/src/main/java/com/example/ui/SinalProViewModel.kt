package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.CellularMonitorRepository
import com.example.model.CellularTelemetryState
import com.example.model.DiagnosticLogEntry
import com.example.model.GeoSignalSample
import com.example.model.LogCategory
import com.example.model.LogLevel
import com.example.model.LteBandOption
import com.example.model.PreferredMode
import com.example.model.RawRadioLogLine
import com.example.model.TowerMapState
import com.example.service.NetworkMonitorService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    DASHBOARD("Painel"),
    LOGS("Logs"),
    TOWER_MAP("Mapa Torre")
}

class SinalProViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = CellularMonitorRepository.getInstance(application)

    val telemetry: StateFlow<CellularTelemetryState> = repository.telemetry
    val towerMapState: StateFlow<TowerMapState> = repository.towerMapState
    val geoHeatmapSamples: StateFlow<List<GeoSignalSample>> = repository.geoHeatmapSamples
    val rawRadioLogs: StateFlow<List<RawRadioLogLine>> = repository.rawRadioLogs
    val shutdownEvents: SharedFlow<Unit> = repository.shutdownEvents

    private val _selectedTab = MutableStateFlow(AppTab.DASHBOARD)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _logFilterCategory = MutableStateFlow<LogCategory?>(null)
    val logFilterCategory: StateFlow<LogCategory?> = _logFilterCategory.asStateFlow()

    private val _logFilterLevel = MutableStateFlow<LogLevel?>(null)
    val logFilterLevel: StateFlow<LogLevel?> = _logFilterLevel.asStateFlow()

    val filteredLogs: StateFlow<List<DiagnosticLogEntry>> = combine(
        repository.logs,
        _logFilterCategory,
        _logFilterLevel
    ) { allLogs, cat, lvl ->
        allLogs.filter { entry ->
            (cat == null || entry.category == cat) &&
                (lvl == null || entry.level == lvl)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalLogsCount: StateFlow<Int> = combine(repository.logs) { arr ->
        arr[0].size
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    init {
        repository.startMonitoring()
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun onPermissionsUpdated() {
        if (repository.isShuttingDown) return
        repository.refreshPermissions()
        val state = repository.telemetry.value
        if (state.realtimeNotificationEnabled && state.permissions.hasNotifications) {
            NetworkMonitorService.start(getApplication())
        }
    }

    fun startForegroundMonitorServiceIfPermitted() {
        if (repository.isShuttingDown) return
        val state = repository.telemetry.value
        if (state.realtimeNotificationEnabled && state.permissions.hasNotifications) {
            NetworkMonitorService.start(getApplication())
        }
    }

    fun closeAppCompletely() {
        repository.shutdownCompletely()
        NetworkMonitorService.stop(getApplication())
    }

    fun setPreferredMode(mode: PreferredMode) {
        viewModelScope.launch {
            repository.setPreferredMode(mode)
        }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoReconnectEnabled(enabled)
        }
    }

    fun setRealtimeNotification(enabled: Boolean) {
        viewModelScope.launch {
            repository.setRealtimeNotificationEnabled(enabled)
            if (enabled && repository.telemetry.value.permissions.hasNotifications) {
                NetworkMonitorService.start(getApplication())
            }
        }
    }

    fun triggerReconnect() {
        repository.attemptReconnection(isAutomatic = false)
    }

    fun runManualCheck() {
        repository.triggerManualDiagnosticCheck()
    }

    fun dismissAlert() {
        repository.dismissActiveAlert()
    }

    fun setLogCategoryFilter(category: LogCategory?) {
        _logFilterCategory.value = category
    }

    fun setLogLevelFilter(level: LogLevel?) {
        _logFilterLevel.value = level
    }

    fun clearLogs() {
        repository.clearLogs()
    }

    fun refreshTowerGpsDistance() {
        repository.refreshTowerDistanceWithGps()
    }

    fun requestShizukuPermission() {
        repository.requestShizukuPermission()
    }

    fun requestRootPermission() {
        repository.requestRootPermission()
    }

    fun dismissRootDialog() {
        repository.dismissRootDialog()
    }

    fun setBackgroundSwitchingEnabled(enabled: Boolean) {
        repository.setBackgroundSwitchingEnabled(enabled)
    }

    fun recheckPrivileges() {
        repository.recheckPrivileges()
    }

    fun runCellularSpeedTest() {
        repository.runCellularSpeedTest()
    }

    fun selectLteBandLock(band: LteBandOption) {
        repository.selectLteBandLock(band)
    }

    fun restartRadioModem() {
        repository.restartRadioModem()
    }

    fun refreshRawRadioLogs() {
        repository.refreshRawRadioLogs()
    }

    fun clearHeatmapSamples() {
        repository.clearHeatmapSamples()
    }

    fun buildMobileNetworkSettingsIntent(): Intent {
        return Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildLogsShareText(): String {
        val t = telemetry.value
        val header = buildString {
            appendLine("=== Relatório SinalPro ===")
            appendLine("Operadora: ${t.carrierName}")
            appendLine("Tecnologia: ${t.generation.displayLabel} (${t.networkTypeName})")
            appendLine("Potência: ${t.signalDbm ?: "--"} dBm (Nível ${t.signalLevel}/4)")
            appendLine("Status: ${t.healthStatus.label}")
            appendLine("Causa Raiz: ${t.rootCause.origin.label} - ${t.rootCause.headline}")
            appendLine("--- Logs ---")
        }
        val lines = repository.logs.value.joinToString("\n") { log ->
            "[${log.formattedTime}] [${log.level.label}] [${log.category.label}] ${log.title}: ${log.details}"
        }
        return header + lines
    }

    fun buildExternalMapIntent(lat: Double, lon: Double, label: String): Intent {
        val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(label)})")
        return Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
