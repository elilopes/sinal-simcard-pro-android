package com.example.domain

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.provider.Settings
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityWcdma
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthWcdma
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.data.NotificationHelper
import com.example.data.SettingsRepository
import com.example.model.CellTowerInfo
import com.example.model.CellularTelemetryState
import com.example.model.DiagnosticLogEntry
import com.example.model.FailureOrigin
import com.example.model.GeoSignalSample
import com.example.model.LogCategory
import com.example.model.LogLevel
import com.example.model.LteBandOption
import com.example.model.NetworkGeneration
import com.example.model.NetworkHealthStatus
import com.example.model.OnScreenAlert
import com.example.model.PermissionSnapshot
import com.example.model.PreferredMode
import com.example.model.PrivilegeBackend
import com.example.model.RawRadioLogLine
import com.example.model.RootCauseDiagnosis
import com.example.model.TowerMapState
import com.example.privileged.PrivilegeBridge
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class CellularMonitorRepository private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val settingsRepository = SettingsRepository(appContext)
    private val telephonyManager = appContext.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    private val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _telemetry = MutableStateFlow(CellularTelemetryState())
    val telemetry: StateFlow<CellularTelemetryState> = _telemetry.asStateFlow()

    private val _logs = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    val logs: StateFlow<List<DiagnosticLogEntry>> = _logs.asStateFlow()

    private val _towerMapState = MutableStateFlow(TowerMapState())
    val towerMapState: StateFlow<TowerMapState> = _towerMapState.asStateFlow()

    private val _geoHeatmapSamples = MutableStateFlow<List<GeoSignalSample>>(emptyList())
    val geoHeatmapSamples: StateFlow<List<GeoSignalSample>> = _geoHeatmapSamples.asStateFlow()

    private val _rawRadioLogs = MutableStateFlow<List<RawRadioLogLine>>(emptyList())
    val rawRadioLogs: StateFlow<List<RawRadioLogLine>> = _rawRadioLogs.asStateFlow()

    private val _shutdownEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val shutdownEvents: SharedFlow<Unit> = _shutdownEvents.asSharedFlow()

    @Volatile
    var isShuttingDown: Boolean = false
        private set

    private val speedTester = CellularSpeedTester(connectivityManager)

    private val logIdGen = AtomicLong(1L)
    private val geoSampleIdGen = AtomicLong(1L)
    private val alertIdGen = AtomicLong(1L)
    private val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val logTimeFormatter = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())

    private var isMonitoringStarted = false
    private var monitorLoopJob: Job? = null
    private var latestServiceState: ServiceState? = null
    private var latestSignalStrength: SignalStrength? = null
    private var latestOverrideNetworkType: Int = 0
    private var activeCellularNetwork: Network? = null
    private var lastReportedGeneration: NetworkGeneration? = null
    private var lastHealthStatus: NetworkHealthStatus? = null
    private var lastAutoReconnectAttemptMs: Long = 0L
    private var lastHeatmapSampleMs: Long = 0L
    private val modeSwitchTimestamps = ArrayDeque<Long>()

    private var telephonyCallbackApi31: Any? = null
    @Suppress("DEPRECATION")
    private var phoneStateListenerLegacy: PhoneStateListener? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val privilegeBridge = PrivilegeBridge(appContext) { isError, title, details ->
        addLog(
            level = if (isError) LogLevel.WARNING else LogLevel.SUCCESS,
            category = LogCategory.DEVICE,
            title = title,
            details = details
        )
    }

    init {
        scope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                _telemetry.update {
                    it.copy(
                        preferredMode = settings.preferredMode,
                        autoReconnectEnabled = settings.autoReconnectEnabled,
                        realtimeNotificationEnabled = settings.realtimeNotificationEnabled
                    )
                }
            }
        }
        scope.launch {
            privilegeBridge.state.collect { priv ->
                _telemetry.update { it.copy(privilegeState = priv) }
            }
        }
        addLog(
            level = LogLevel.INFO,
            category = LogCategory.DEVICE,
            title = "Motor de diagnóstico inicializado",
            details = "Aguardando leituras do modem celular, verificação Shizuku/Root e conectividade da operadora."
        )
    }

    fun startMonitoring() {
        isShuttingDown = false
        refreshPermissions()
        privilegeBridge.initializeAndDetect()
        if (!isMonitoringStarted) {
            isMonitoringStarted = true
            registerNetworkCallback()
            registerTelephonyListeners()
            monitorLoopJob = scope.launch {
                while (isActive && !isShuttingDown) {
                    collectFullTelemetry(runNetworkProbe = true)
                    delay(4_000L)
                }
            }
            addLog(
                level = LogLevel.INFO,
                category = LogCategory.SIGNAL,
                title = "Monitoramento em tempo real ativado",
                details = "Ciclo contínuo de telemetria RF, verificação da operadora e detecção 3G/4G iniciado."
            )
        } else {
            scope.launch {
                collectFullTelemetry(runNetworkProbe = true)
            }
        }
    }

    fun shutdownCompletely() {
        isShuttingDown = true
        isMonitoringStarted = false
        monitorLoopJob?.cancel()
        monitorLoopJob = null
        try {
            networkCallback?.let { connectivityManager.unregisterNetworkCallback(it) }
        } catch (_: Exception) {
        }
        networkCallback = null
        try {
            unregisterTelephonyListeners()
        } catch (_: Exception) {
        }
        activeCellularNetwork = null
        try {
            privilegeBridge.destroy()
        } catch (_: Exception) {
        }
        NotificationHelper.cancelAll(appContext)
        _telemetry.update { it.copy(activeAlert = null, isReconnecting = false) }
        _shutdownEvents.tryEmit(Unit)
    }

    fun requestShizukuPermission() {
        privilegeBridge.requestShizukuPermissionManually()
    }

    fun requestRootPermission() {
        privilegeBridge.requestRootPermission()
    }

    fun dismissRootDialog() {
        privilegeBridge.dismissRootDialog()
    }

    fun setBackgroundSwitchingEnabled(enabled: Boolean) {
        privilegeBridge.setBackgroundSwitchingEnabled(enabled)
    }

    fun recheckPrivileges() {
        privilegeBridge.initializeAndDetect()
    }

    fun runCellularSpeedTest() {
        if (_telemetry.value.speedTestState.isRunning) return
        scope.launch {
            addLog(
                level = LogLevel.INFO,
                category = LogCategory.SIGNAL,
                title = "Teste de velocidade celular iniciado",
                details = "Medindo Ping, Jitter, Perda de Pacotes, Download e Upload exclusivamente pela operadora."
            )
            val result = speedTester.runCellularTest(activeCellularNetwork) { progressState ->
                _telemetry.update { it.copy(speedTestState = progressState) }
            }
            addLog(
                level = if (result.errorMessage != null || (result.packetLossPercent ?: 0.0) > 0.0) LogLevel.WARNING else LogLevel.SUCCESS,
                category = LogCategory.SIGNAL,
                title = "Resultado do teste de velocidade celular",
                details = result.conclusion ?: result.errorMessage ?: "Concluído."
            )
        }
    }

    fun selectLteBandLock(band: LteBandOption) {
        scope.launch {
            _telemetry.update { it.copy(selectedBandLock = band) }
            val (slotIndex, subId) = resolveActiveSlotAndSubId()
            val result = privilegeBridge.applyBandLock(band, slotIndex, subId)
            if (result.executed) {
                val title = "Trava de banda: ${band.label}"
                addLog(
                    level = if (result.success) LogLevel.ALERT else LogLevel.WARNING,
                    category = LogCategory.MODE_SWITCH,
                    title = title,
                    details = result.summary
                )
                if (_telemetry.value.realtimeNotificationEnabled) {
                    NotificationHelper.postAlertNotification(
                        context = appContext,
                        title = title,
                        message = result.summary,
                        isCritical = !result.success,
                        tagId = 4
                    )
                }
                _telemetry.update {
                    it.copy(
                        activeAlert = OnScreenAlert(
                            id = alertIdGen.getAndIncrement(),
                            title = title,
                            message = result.summary,
                            isCritical = !result.success,
                            origin = FailureOrigin.DEVICE_CONFIGURATION,
                            timestampMillis = System.currentTimeMillis(),
                            canAutoReconnect = false,
                            needsNetworkSettings = !result.success
                        )
                    )
                }
                collectFullTelemetry(runNetworkProbe = true)
            }
        }
    }

    fun restartRadioModem() {
        if (_telemetry.value.isRadioResetting) return
        scope.launch {
            _telemetry.update { it.copy(isRadioResetting = true) }
            addLog(
                level = LogLevel.INFO,
                category = LogCategory.RECONNECT,
                title = "Reinício rápido do rádio/modem iniciado",
                details = "Executando ciclo curto de desligar/religar o rádio via ${_telemetry.value.privilegeState.activeBackend.label}."
            )
            val result = privilegeBridge.restartRadioModem()
            val title = if (result.success) "Rádio/Modem reiniciado" else "Aviso ao reiniciar Rádio/Modem"
            addLog(
                level = if (result.success) LogLevel.ALERT else LogLevel.WARNING,
                category = LogCategory.RECONNECT,
                title = title,
                details = result.summary
            )
            if (_telemetry.value.realtimeNotificationEnabled) {
                NotificationHelper.postAlertNotification(
                    context = appContext,
                    title = title,
                    message = result.summary,
                    isCritical = !result.success,
                    tagId = 5
                )
            }
            _telemetry.update {
                it.copy(
                    isRadioResetting = false,
                    activeAlert = OnScreenAlert(
                        id = alertIdGen.getAndIncrement(),
                        title = title,
                        message = result.summary,
                        isCritical = !result.success,
                        origin = FailureOrigin.DEVICE_CONFIGURATION,
                        timestampMillis = System.currentTimeMillis(),
                        canAutoReconnect = false,
                        needsNetworkSettings = false
                    )
                )
            }
            delay(1_500L)
            collectFullTelemetry(runNetworkProbe = true)
            refreshRawRadioLogs()
        }
    }

    fun refreshRawRadioLogs() {
        scope.launch {
            val lines = privilegeBridge.readRawRadioLogcat(80)
            _rawRadioLogs.value = lines
            if (lines.isNotEmpty()) {
                addLog(
                    level = LogLevel.INFO,
                    category = LogCategory.DEVICE,
                    title = "Logs brutos do rádio (logcat -b radio) atualizados",
                    details = "${lines.size} linhas capturadas do buffer RIL/Modem."
                )
            }
        }
    }

    fun clearHeatmapSamples() {
        _geoHeatmapSamples.value = emptyList()
    }

    fun refreshPermissions() {
        val hasPhone = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        val hasLocation = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasNotif = NotificationHelper.canPostNotifications(appContext)

        val prev = _telemetry.value.permissions
        _telemetry.update {
            it.copy(permissions = PermissionSnapshot(hasPhone, hasLocation, hasNotif))
        }

        if (hasPhone && !prev.hasPhoneState) {
            addLog(
                level = LogLevel.SUCCESS,
                category = LogCategory.DEVICE,
                title = "Permissão READ_PHONE_STATE concedida",
                details = "Leitura direta de tipo de rede (3G/4G), ServiceState e dados da operadora liberada."
            )
            reregisterTelephonyListeners()
        }
        if (hasLocation && !prev.hasFineLocation) {
            addLog(
                level = LogLevel.SUCCESS,
                category = LogCategory.TOWER_ERB,
                title = "Permissão de localização concedida",
                details = "Acesso detalhado às células vizinhas (CellInfo) e cálculo de distância da torre habilitados."
            )
        }
    }

    private fun reregisterTelephonyListeners() {
        unregisterTelephonyListeners()
        registerTelephonyListeners()
        scope.launch { collectFullTelemetry(runNetworkProbe = true) }
    }

    @SuppressLint("MissingPermission")
    private fun registerTelephonyListeners() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val callback = object : TelephonyCallback(),
                TelephonyCallback.ServiceStateListener,
                TelephonyCallback.SignalStrengthsListener,
                TelephonyCallback.DataConnectionStateListener,
                TelephonyCallback.DisplayInfoListener {
                override fun onServiceStateChanged(serviceState: ServiceState) {
                    latestServiceState = serviceState
                    scope.launch { collectFullTelemetry(runNetworkProbe = false) }
                }

                override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                    latestSignalStrength = signalStrength
                    scope.launch { collectFullTelemetry(runNetworkProbe = false) }
                }

                override fun onDataConnectionStateChanged(state: Int, networkType: Int) {
                    scope.launch { collectFullTelemetry(runNetworkProbe = true) }
                }

                override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                    latestOverrideNetworkType = telephonyDisplayInfo.overrideNetworkType
                    scope.launch { collectFullTelemetry(runNetworkProbe = false) }
                }
            }
            try {
                telephonyManager.registerTelephonyCallback(appContext.mainExecutor, callback)
                telephonyCallbackApi31 = callback
            } catch (se: SecurityException) {
                addLog(
                    level = LogLevel.WARNING,
                    category = LogCategory.DEVICE,
                    title = "Leitura restrita de telefonia",
                    details = "Conceda permissão de Telefone para telemetria completa (${se.message})."
                )
            }
        } else {
            @Suppress("DEPRECATION")
            val listener = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onServiceStateChanged(serviceState: ServiceState?) {
                    latestServiceState = serviceState
                    scope.launch { collectFullTelemetry(runNetworkProbe = false) }
                }

                @Deprecated("Deprecated in Java")
                override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) {
                    latestSignalStrength = signalStrength
                    scope.launch { collectFullTelemetry(runNetworkProbe = false) }
                }

                @Deprecated("Deprecated in Java")
                override fun onDataConnectionStateChanged(state: Int, networkType: Int) {
                    scope.launch { collectFullTelemetry(runNetworkProbe = true) }
                }
            }
            @Suppress("DEPRECATION")
            val events = PhoneStateListener.LISTEN_SERVICE_STATE or
                PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or
                PhoneStateListener.LISTEN_DATA_CONNECTION_STATE
            try {
                @Suppress("DEPRECATION")
                telephonyManager.listen(listener, events)
                phoneStateListenerLegacy = listener
            } catch (_: SecurityException) {
            }
        }
    }

    private fun unregisterTelephonyListeners() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (telephonyCallbackApi31 as? TelephonyCallback)?.let {
                telephonyManager.unregisterTelephonyCallback(it)
            }
            telephonyCallbackApi31 = null
        } else {
            @Suppress("DEPRECATION")
            phoneStateListenerLegacy?.let {
                @Suppress("DEPRECATION")
                telephonyManager.listen(it, PhoneStateListener.LISTEN_NONE)
            }
            phoneStateListenerLegacy = null
        }
    }

    private fun registerNetworkCallback() {
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                activeCellularNetwork = network
                addLog(
                    level = LogLevel.SUCCESS,
                    category = LogCategory.SIGNAL,
                    title = "Interface de dados celulares ativa",
                    details = "Link celular disponível no sistema (NetId: $network)."
                )
                scope.launch { collectFullTelemetry(runNetworkProbe = true) }
            }

            override fun onLost(network: Network) {
                if (activeCellularNetwork == network) {
                    activeCellularNetwork = null
                }
                addLog(
                    level = LogLevel.ALERT,
                    category = LogCategory.SIGNAL,
                    title = "Interface de dados celulares perdida",
                    details = "O Android sinalizou perda de portadora de dados móveis (NetId: $network)."
                )
                scope.launch { collectFullTelemetry(runNetworkProbe = false) }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                activeCellularNetwork = network
                scope.launch { collectFullTelemetry(runNetworkProbe = false) }
            }
        }
        try {
            connectivityManager.registerNetworkCallback(request, cb)
            networkCallback = cb
        } catch (e: Exception) {
            addLog(
                level = LogLevel.ERROR,
                category = LogCategory.DEVICE,
                title = "Erro ao registrar NetworkCallback",
                details = e.localizedMessage ?: "Falha desconhecida."
            )
        }
    }

    suspend fun setPreferredMode(mode: PreferredMode) {
        settingsRepository.setPreferredMode(mode)
        addLog(
            level = LogLevel.INFO,
            category = LogCategory.MODE_SWITCH,
            title = "Modo desejado alterado para ${mode.label}",
            details = mode.description
        )
        val priv = _telemetry.value.privilegeState
        if (priv.backgroundSwitchingEnabled && priv.activeBackend != PrivilegeBackend.NONE) {
            executeBackgroundModeChange(mode, triggerReason = "Alteração manual pelo usuário")
        }
        collectFullTelemetry(runNetworkProbe = true)
    }

    private suspend fun executeBackgroundModeChange(
        targetMode: PreferredMode,
        triggerReason: String
    ): Boolean {
        val (slotIndex, subId) = resolveActiveSlotAndSubId()
        val result = privilegeBridge.applyNetworkModeInBackground(targetMode, slotIndex, subId)
        if (!result.executed) return false

        val nowMs = System.currentTimeMillis()
        val title = if (result.success) {
            "Rede alterada em 2º plano: ${targetMode.label}"
        } else {
            "Tentativa de troca em 2º plano (${targetMode.label})"
        }
        val detailMsg = "$triggerReason • ${result.summary}"

        addLog(
            level = if (result.success) LogLevel.ALERT else LogLevel.WARNING,
            category = LogCategory.MODE_SWITCH,
            title = title,
            details = detailMsg
        )

        if (_telemetry.value.realtimeNotificationEnabled) {
            NotificationHelper.postAlertNotification(
                context = appContext,
                title = title,
                message = detailMsg,
                isCritical = !result.success,
                tagId = 3
            )
        }

        _telemetry.update {
            it.copy(
                activeAlert = OnScreenAlert(
                    id = alertIdGen.getAndIncrement(),
                    title = title,
                    message = detailMsg,
                    isCritical = !result.success,
                    origin = FailureOrigin.DEVICE_CONFIGURATION,
                    timestampMillis = nowMs,
                    canAutoReconnect = !result.success,
                    needsNetworkSettings = !result.success
                )
            )
        }
        return result.success
    }

    private fun resolveActiveSlotAndSubId(): Pair<Int, Int> {
        return try {
            val defaultSubId = SubscriptionManager.getDefaultDataSubscriptionId()
            val slotIndex = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && defaultSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                SubscriptionManager.getSlotIndex(defaultSubId).takeIf { it >= 0 } ?: 0
            } else {
                0
            }
            slotIndex to defaultSubId
        } catch (_: Throwable) {
            0 to -1
        }
    }

    suspend fun setAutoReconnectEnabled(enabled: Boolean) {
        settingsRepository.setAutoReconnect(enabled)
        addLog(
            level = LogLevel.INFO,
            category = LogCategory.RECONNECT,
            title = if (enabled) "Reconexão automática ativada" else "Reconexão automática pausada",
            details = if (enabled) {
                "O app tentará restabelecer a conexão 3G/4G automaticamente em caso de falha ou instabilidade."
            } else {
                "As tentativas automáticas de reconexão foram desabilitadas pelo usuário."
            }
        )
    }

    suspend fun setRealtimeNotificationEnabled(enabled: Boolean) {
        settingsRepository.setRealtimeNotification(enabled)
        addLog(
            level = LogLevel.INFO,
            category = LogCategory.DEVICE,
            title = if (enabled) "Notificações em tempo real ativadas" else "Alertas na barra silenciados",
            details = if (enabled) {
                "Alertas imediatos de queda, instabilidade e troca 4G ↔ 3G serão enviados."
            } else {
                "Apenas o log interno continuará registrando os eventos."
            }
        )
    }

    fun dismissActiveAlert() {
        _telemetry.update { it.copy(activeAlert = null) }
    }

    fun clearLogs() {
        _logs.value = emptyList()
        addLog(
            level = LogLevel.INFO,
            category = LogCategory.DEVICE,
            title = "Histórico de logs limpo",
            details = "Reiniciando captura de eventos de diagnóstico."
        )
    }

    fun triggerManualDiagnosticCheck() {
        scope.launch {
            addLog(
                level = LogLevel.INFO,
                category = LogCategory.SIGNAL,
                title = "Varredura manual solicitada",
                details = "Solicitando atualização de células ao modem e executando teste de latência."
            )
            requestFreshCellInfo()
            collectFullTelemetry(runNetworkProbe = true)
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestFreshCellInfo() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && _telemetry.value.permissions.hasFineLocation) {
            try {
                telephonyManager.requestCellInfoUpdate(
                    appContext.mainExecutor,
                    object : TelephonyManager.CellInfoCallback() {
                        override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                            scope.launch { collectFullTelemetry(runNetworkProbe = false) }
                        }
                    }
                )
            } catch (_: Exception) {
            }
        }
    }

    fun attemptReconnection(isAutomatic: Boolean = false) {
        val current = _telemetry.value
        if (current.isReconnecting) return

        val now = System.currentTimeMillis()
        if (isAutomatic && now - lastAutoReconnectAttemptMs < 15_000L) {
            return
        }
        if (isAutomatic) {
            lastAutoReconnectAttemptMs = now
        }

        scope.launch {
            val targetLabel = when (current.preferredMode) {
                PreferredMode.ONLY_4G -> "4G (LTE)"
                PreferredMode.ONLY_3G -> "3G (WCDMA)"
                PreferredMode.AUTO -> "Automático (4G/3G)"
            }
            val attemptNumber = _telemetry.value.reconnectAttempts + 1
            _telemetry.update {
                it.copy(
                    isReconnecting = true,
                    reconnectAttempts = attemptNumber,
                    lastReconnectMessage = "Tentativa #$attemptNumber em andamento ($targetLabel)..."
                )
            }
            addLog(
                level = LogLevel.INFO,
                category = LogCategory.RECONNECT,
                title = "${if (isAutomatic) "Reconexão automática" else "Reconexão manual"} #$attemptNumber iniciada",
                details = "Modo alvo: $targetLabel. Solicitando renovação do bearer celular e varredura de torre ERB."
            )

            // 0. If Shizuku or Root background switching is active, enforce or alternate 3G/4G in background
            val priv = _telemetry.value.privilegeState
            if (priv.backgroundSwitchingEnabled && priv.activeBackend != PrivilegeBackend.NONE) {
                val desiredForReconnect = when (current.preferredMode) {
                    PreferredMode.ONLY_4G -> PreferredMode.ONLY_4G
                    PreferredMode.ONLY_3G -> PreferredMode.ONLY_3G
                    PreferredMode.AUTO -> {
                        if (current.generation == NetworkGeneration.G4) PreferredMode.ONLY_3G
                        else PreferredMode.ONLY_4G
                    }
                }
                executeBackgroundModeChange(
                    targetMode = desiredForReconnect,
                    triggerReason = if (isAutomatic) "Reconexão automática" else "Reconexão manual"
                )
                delay(1_200L)
            }

            // 1. Trigger cell tower scan
            requestFreshCellInfo()

            // 2. Request cellular PDN network explicitly to wake/rebind radio
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()

            val tempCallback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    activeCellularNetwork = network
                }
            }
            var requested = false
            try {
                connectivityManager.requestNetwork(request, tempCallback)
                requested = true
            } catch (e: Exception) {
                addLog(
                    level = LogLevel.WARNING,
                    category = LogCategory.RECONNECT,
                    title = "Solicitação direta de portadora falhou",
                    details = e.localizedMessage ?: "Restrição do sistema ao renovar link celular."
                )
            }

            delay(1_800L)

            if (requested) {
                try {
                    connectivityManager.unregisterNetworkCallback(tempCallback)
                } catch (_: Exception) {
                }
            }

            collectFullTelemetry(runNetworkProbe = true)
            val updated = _telemetry.value
            val recovered = updated.healthStatus == NetworkHealthStatus.STABLE &&
                (updated.probeSucceeded == true || updated.isInternetValidated)

            val modeMismatch = (updated.preferredMode == PreferredMode.ONLY_3G && updated.generation == NetworkGeneration.G4) ||
                (updated.preferredMode == PreferredMode.ONLY_4G && updated.generation == NetworkGeneration.G3)

            val resultMsg = when {
                updated.isAirplaneModeOn ->
                    "Falha: Modo Avião ativo no aparelho. Desative-o para reconectar."
                !updated.isDataEnabled ->
                    "Falha: Dados móveis desativados nas configurações do aparelho."
                recovered && !modeMismatch ->
                    "Sucesso: Conexão restabelecida em ${updated.generation.displayLabel} (${updated.signalDbm ?: "--"} dBm)."
                recovered && modeMismatch ->
                    "Conectado em ${updated.generation.shortLabel}, diferente do alvo ($targetLabel). Ajuste em Config. da Rede Móvel se desejar fixar."
                else ->
                    "Rede ainda ${updated.healthStatus.label.lowercase()}. Causa provável: ${updated.rootCause.origin.label}."
            }

            addLog(
                level = if (recovered) LogLevel.SUCCESS else LogLevel.WARNING,
                category = LogCategory.RECONNECT,
                title = if (recovered) "Reconexão concluída" else "Reconexão sem estabilidade total",
                details = resultMsg
            )

            _telemetry.update {
                it.copy(
                    isReconnecting = false,
                    lastReconnectMessage = resultMsg
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun collectFullTelemetry(runNetworkProbe: Boolean) {
        if (isShuttingDown) return
        val nowMs = System.currentTimeMillis()
        val permissions = PermissionSnapshot(
            hasPhoneState = ContextCompat.checkSelfPermission(
                appContext, Manifest.permission.READ_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED,
            hasFineLocation = ContextCompat.checkSelfPermission(
                appContext, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED,
            hasNotifications = NotificationHelper.canPostNotifications(appContext)
        )

        val isAirplaneOn = Settings.Global.getInt(
            appContext.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0
        ) != 0

        val simStateCode = telephonyManager.simState
        val isSimReady = simStateCode == TelephonyManager.SIM_STATE_READY
        val simStateLabel = when (simStateCode) {
            TelephonyManager.SIM_STATE_READY -> "Chip SIM Pronto"
            TelephonyManager.SIM_STATE_ABSENT -> "Chip SIM Ausente"
            TelephonyManager.SIM_STATE_PIN_REQUIRED -> "SIM Bloqueado (PIN)"
            TelephonyManager.SIM_STATE_PUK_REQUIRED -> "SIM Bloqueado (PUK)"
            TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "SIM Bloqueado na Operadora"
            TelephonyManager.SIM_STATE_NOT_READY -> "SIM Inicializando"
            TelephonyManager.SIM_STATE_PERM_DISABLED -> "SIM Desativado Permanentemente"
            TelephonyManager.SIM_STATE_CARD_IO_ERROR -> "Erro de Leitura no Chip SIM"
            else -> "Estado do SIM Desconhecido"
        }

        val rawNetworkOp = telephonyManager.networkOperatorName.orEmpty().trim()
        val rawSimOp = telephonyManager.simOperatorName.orEmpty().trim()
        val carrierName = when {
            rawNetworkOp.isNotEmpty() -> rawNetworkOp
            rawSimOp.isNotEmpty() -> "$rawSimOp (SIM)"
            isAirplaneOn -> "Modo Avião Ativo"
            !isSimReady -> "Sem Chip SIM Ativo"
            else -> "Operadora Indisponível"
        }

        val isDataEnabled = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && permissions.hasPhoneState) {
                telephonyManager.isDataEnabled
            } else {
                Settings.Global.getInt(appContext.contentResolver, "mobile_data", 1) == 1
            }
        } catch (_: Exception) {
            true
        }

        val serviceStateCode = latestServiceState?.state ?: when {
            isAirplaneOn -> ServiceState.STATE_POWER_OFF
            !isSimReady -> ServiceState.STATE_OUT_OF_SERVICE
            else -> ServiceState.STATE_IN_SERVICE
        }

        val serviceStateLabel = when (serviceStateCode) {
            ServiceState.STATE_IN_SERVICE -> "Em Serviço"
            ServiceState.STATE_OUT_OF_SERVICE -> "Fora de Serviço"
            ServiceState.STATE_EMERGENCY_ONLY -> "Somente Emergência"
            ServiceState.STATE_POWER_OFF -> "Rádio Desligado (Modo Avião)"
            else -> "Verificando Serviço"
        }

        val dataNetworkType = if (permissions.hasPhoneState) {
            try {
                telephonyManager.dataNetworkType
            } catch (_: SecurityException) {
                TelephonyManager.NETWORK_TYPE_UNKNOWN
            }
        } else {
            TelephonyManager.NETWORK_TYPE_UNKNOWN
        }

        val (generation, typeName) = mapNetworkType(dataNetworkType, serviceStateCode)

        // Read cell info list (requires ACCESS_FINE_LOCATION on modern Android)
        val parsedTowers = if (permissions.hasFineLocation) {
            parseCellInfos()
        } else {
            emptyList()
        }
        val activeTower = parsedTowers.firstOrNull { it.isRegistered } ?: parsedTowers.firstOrNull()
        val neighborTowers = parsedTowers.filter { it != activeTower }

        // Extract RF signal metrics
        val rfMetrics = extractSignalMetrics(latestSignalStrength, activeTower)

        // Network capabilities check
        val netCaps = findCellularCapabilities()
        val hasCellularTransport = netCaps != null
        val isValidated = netCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

        // Optional real reachability probe over cellular link (or general if cellular active)
        var probeSuccess = _telemetry.value.probeSucceeded
        var probeLatency = _telemetry.value.probeLatencyMs
        if (runNetworkProbe) {
            if (!isAirplaneOn && isDataEnabled && serviceStateCode == ServiceState.STATE_IN_SERVICE) {
                val probeResult = runCellularReachabilityProbe()
                probeSuccess = probeResult.first
                probeLatency = probeResult.second
            } else {
                probeSuccess = false
                probeLatency = null
            }
        }

        // Detect automatic 4G <-> 3G switch!
        val prevGen = lastReportedGeneration
        if (prevGen != null && prevGen != generation &&
            ((prevGen == NetworkGeneration.G4 && generation == NetworkGeneration.G3) ||
                (prevGen == NetworkGeneration.G3 && generation == NetworkGeneration.G4))
        ) {
            modeSwitchTimestamps.addLast(nowMs)
            while (modeSwitchTimestamps.isNotEmpty() && nowMs - modeSwitchTimestamps.first() > 60_000L) {
                modeSwitchTimestamps.removeFirst()
            }
            val switchMsg = "A operadora ($carrierName) alternou automaticamente de ${prevGen.shortLabel} para ${generation.shortLabel} (sinal: ${rfMetrics.dbm ?: "--"} dBm)."
            addLog(
                level = LogLevel.ALERT,
                category = LogCategory.MODE_SWITCH,
                title = "Troca automática ${prevGen.shortLabel} → ${generation.shortLabel}",
                details = switchMsg
            )
            if (_telemetry.value.realtimeNotificationEnabled) {
                NotificationHelper.postAlertNotification(
                    context = appContext,
                    title = "Rede mudou: ${prevGen.shortLabel} → ${generation.shortLabel}",
                    message = switchMsg,
                    isCritical = generation == NetworkGeneration.G3,
                    tagId = 2
                )
            }
            val alert = OnScreenAlert(
                id = alertIdGen.getAndIncrement(),
                title = "Mudança Automática: ${prevGen.shortLabel} → ${generation.shortLabel}",
                message = switchMsg,
                isCritical = false,
                origin = FailureOrigin.CARRIER_TOWER_REGION,
                timestampMillis = nowMs,
                canAutoReconnect = true,
                needsNetworkSettings = true
            )
            _telemetry.update { it.copy(activeAlert = alert) }
        } else {
            while (modeSwitchTimestamps.isNotEmpty() && nowMs - modeSwitchTimestamps.first() > 60_000L) {
                modeSwitchTimestamps.removeFirst()
            }
        }
        if (generation == NetworkGeneration.G3 || generation == NetworkGeneration.G4 || generation == NetworkGeneration.G5) {
            lastReportedGeneration = generation
        }

        val recentSwitches = modeSwitchTimestamps.size

        // Evaluate Health Status & Root Cause Diagnosis (Tower vs Device)
        val (health, rootCause) = diagnoseNetwork(
            isAirplaneOn = isAirplaneOn,
            isSimReady = isSimReady,
            simStateLabel = simStateLabel,
            isDataEnabled = isDataEnabled,
            serviceStateCode = serviceStateCode,
            generation = generation,
            dbm = rfMetrics.dbm,
            signalLevel = rfMetrics.level,
            hasCellularTransport = hasCellularTransport,
            isValidated = isValidated,
            probeSuccess = probeSuccess,
            probeLatency = probeLatency,
            recentSwitches = recentSwitches,
            hasPhonePermission = permissions.hasPhoneState
        )

        // Fire real-time alert notification & on-screen alert if health degraded
        if (lastHealthStatus != health && health != NetworkHealthStatus.STABLE) {
            val isCrit = health == NetworkHealthStatus.UNAVAILABLE
            addLog(
                level = if (isCrit) LogLevel.ERROR else LogLevel.ALERT,
                category = if (rootCause.origin == FailureOrigin.DEVICE_CONFIGURATION) LogCategory.DEVICE else LogCategory.TOWER_ERB,
                title = "${health.label}: ${rootCause.origin.label}",
                details = "${rootCause.headline} — ${rootCause.summary}"
            )
            if (_telemetry.value.realtimeNotificationEnabled) {
                NotificationHelper.postAlertNotification(
                    context = appContext,
                    title = "${health.label} ($carrierName)",
                    message = "${rootCause.origin.label}: ${rootCause.headline}",
                    isCritical = isCrit,
                    tagId = 1
                )
            }
            _telemetry.update {
                it.copy(
                    activeAlert = OnScreenAlert(
                        id = alertIdGen.getAndIncrement(),
                        title = "${health.label} • ${rootCause.origin.label}",
                        message = "${rootCause.headline}. ${rootCause.summary}",
                        isCritical = isCrit,
                        origin = rootCause.origin,
                        timestampMillis = nowMs,
                        canAutoReconnect = rootCause.origin != FailureOrigin.DEVICE_CONFIGURATION || !isAirplaneOn,
                        needsNetworkSettings = true
                    )
                )
            }
        } else if (lastHealthStatus != null && lastHealthStatus != NetworkHealthStatus.STABLE && health == NetworkHealthStatus.STABLE) {
            addLog(
                level = LogLevel.SUCCESS,
                category = LogCategory.SIGNAL,
                title = "Rede normalizada em ${generation.shortLabel}",
                details = "Operadora $carrierName voltou a operar de forma estável (${rfMetrics.dbm ?: "--"} dBm)."
            )
            if (_telemetry.value.realtimeNotificationEnabled) {
                NotificationHelper.postAlertNotification(
                    context = appContext,
                    title = "Rede Normalizada ($carrierName)",
                    message = "Sinal estável em ${generation.displayLabel} (${rfMetrics.dbm ?: "--"} dBm).",
                    isCritical = false,
                    tagId = 1
                )
            }
        }
        lastHealthStatus = health

        // Update signal history chart buffer (last 24 samples)
        val prevHistory = _telemetry.value.signalHistoryDbm
        val updatedHistory = if (rfMetrics.dbm != null) {
            (prevHistory + rfMetrics.dbm).takeLast(24)
        } else {
            prevHistory
        }

        // Resolve LTE/5G/3G band, frequency in MHz, bandwidth, and Carrier Aggregation (4G+)
        val activeBandLabel = activeTower?.bandName
        val activeFreqMhz = activeTower?.frequencyMhz
        val activeBandwidthMhz = activeTower?.bandwidthKhz?.let { it / 1000.0 }
        val distinctLteChannels = parsedTowers
            .filter { it.generation == NetworkGeneration.G4 && it.channelNumber != null }
            .mapNotNull { it.channelNumber }
            .distinct()
            .size
        val serviceStateCa = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                latestServiceState?.let { ss ->
                    val method = ss.javaClass.getMethod("isUsingCarrierAggregation")
                    method.invoke(ss) as? Boolean == true
                } ?: false
            } catch (_: Throwable) {
                false
            }
        } else {
            false
        }
        val overrideCa = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            latestOverrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_CA ||
                latestOverrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_ADVANCED_PRO
        } else {
            false
        }
        val isCaActive = dataNetworkType == 19 || serviceStateCa || overrideCa || distinctLteChannels >= 2
        val caCount = if (isCaActive) maxOf(2, distinctLteChannels) else 1

        val finalTypeName = if (generation == NetworkGeneration.G4 && isCaActive && !typeName.contains("+")) {
            "4G+ LTE-CA"
        } else {
            typeName
        }

        _telemetry.update {
            it.copy(
                carrierName = carrierName,
                simOperatorName = rawSimOp,
                simStateLabel = simStateLabel,
                isSimReady = isSimReady,
                isAirplaneModeOn = isAirplaneOn,
                isDataEnabled = isDataEnabled,
                serviceStateCode = serviceStateCode,
                serviceStateLabel = serviceStateLabel,
                generation = generation,
                networkTypeName = finalTypeName,
                activeBandLabel = activeBandLabel,
                activeFrequencyMhz = activeFreqMhz,
                activeBandwidthMhz = activeBandwidthMhz,
                isCarrierAggregation = isCaActive,
                aggregatedCarriersCount = caCount,
                signalLevel = rfMetrics.level,
                signalDbm = rfMetrics.dbm,
                signalAsu = rfMetrics.asu,
                rsrpDbm = rfMetrics.rsrp,
                rsrqDb = rfMetrics.rsrq,
                rssnrDb = rfMetrics.rssnr,
                signalQualityLabel = rfMetrics.qualityLabel,
                isCellularTransportActive = hasCellularTransport,
                isInternetValidated = isValidated,
                probeLatencyMs = probeLatency,
                probeSucceeded = probeSuccess,
                healthStatus = health,
                rootCause = rootCause,
                recentModeSwitchesInMinute = recentSwitches,
                activeTower = activeTower,
                neighboringTowers = neighborTowers,
                signalHistoryDbm = updatedHistory,
                permissions = permissions,
                lastUpdatedFormatted = timeFormatter.format(Date(nowMs))
            )
        }

        // Update tower distance in map state if user location is already captured
        updateTowerEstimateFromTelemetry()

        // Capture passive geo heatmap point when location permission is granted
        if (permissions.hasFineLocation && nowMs - lastHeatmapSampleMs >= 10_000L) {
            lastHeatmapSampleMs = nowMs
            captureHeatmapSamplePassive(
                dbm = rfMetrics.dbm,
                generation = generation,
                health = health,
                bandLabel = activeBandLabel?.let { b ->
                    activeFreqMhz?.let { f -> "$b (${f} MHz)" } ?: b
                }
            )
        }

        // Trigger auto-reconnect if enabled and network is unstable/unavailable due to carrier/radio drop
        if (_telemetry.value.autoReconnectEnabled &&
            health != NetworkHealthStatus.STABLE &&
            !isAirplaneOn &&
            isSimReady &&
            isDataEnabled &&
            !_telemetry.value.isReconnecting
        ) {
            attemptReconnection(isAutomatic = true)
        }
    }

    private fun diagnoseNetwork(
        isAirplaneOn: Boolean,
        isSimReady: Boolean,
        simStateLabel: String,
        isDataEnabled: Boolean,
        serviceStateCode: Int,
        generation: NetworkGeneration,
        dbm: Int?,
        signalLevel: Int,
        hasCellularTransport: Boolean,
        isValidated: Boolean,
        probeSuccess: Boolean?,
        probeLatency: Long?,
        recentSwitches: Int,
        hasPhonePermission: Boolean
    ): Pair<NetworkHealthStatus, RootCauseDiagnosis> {
        val evidence = mutableListOf<String>()

        if (isAirplaneOn) {
            evidence += "Modo Avião está ligado nas configurações do sistema"
            evidence += "Rádio celular desligado pelo aparelho"
            return NetworkHealthStatus.UNAVAILABLE to RootCauseDiagnosis(
                origin = FailureOrigin.DEVICE_CONFIGURATION,
                headline = "Modo Avião ativado no aparelho",
                summary = "O rádio do celular foi desativado manualmente no dispositivo, impedindo acesso à torre da operadora.",
                evidence = evidence,
                recommendedAction = "Desative o Modo Avião na barra rápida ou nas Configurações."
            )
        }

        if (!isSimReady) {
            evidence += "Estado do chip: $simStateLabel"
            evidence += "Sem autenticação válida na rede da operadora"
            return NetworkHealthStatus.UNAVAILABLE to RootCauseDiagnosis(
                origin = FailureOrigin.DEVICE_CONFIGURATION,
                headline = "Problema no Chip SIM / Leitor do aparelho",
                summary = "O aparelho reporta '$simStateLabel'. Sem um SIM pronto, o modem não registra na torre.",
                evidence = evidence,
                recommendedAction = "Verifique a bandeja do chip SIM ou insira o PIN nas configurações."
            )
        }

        if (serviceStateCode == ServiceState.STATE_POWER_OFF) {
            evidence += "ServiceState = POWER_OFF"
            return NetworkHealthStatus.UNAVAILABLE to RootCauseDiagnosis(
                origin = FailureOrigin.DEVICE_CONFIGURATION,
                headline = "Modem celular desligado no dispositivo",
                summary = "O subsistema de rádio do aparelho está desligado apesar do Modo Avião estar inativo.",
                evidence = evidence,
                recommendedAction = "Reinicie a rede móvel nas configurações ou reinicie o aparelho."
            )
        }

        if (serviceStateCode == ServiceState.STATE_OUT_OF_SERVICE || serviceStateCode == ServiceState.STATE_EMERGENCY_ONLY) {
            evidence += "Chip SIM pronto e Modo Avião desligado (aparelho OK)"
            evidence += "ServiceState = ${if (serviceStateCode == ServiceState.STATE_EMERGENCY_ONLY) "SOMENTE EMERGÊNCIA" else "FORA DE SERVIÇO"}"
            if (dbm != null) evidence += "Nível RF medido: $dbm dBm"
            return NetworkHealthStatus.UNAVAILABLE to RootCauseDiagnosis(
                origin = FailureOrigin.CARRIER_TOWER_REGION,
                headline = "Torre da operadora fora do ar ou sem cobertura local",
                summary = "O aparelho e o SIM estão saudáveis, mas nenhuma torre da sua operadora responde na região atual.",
                evidence = evidence,
                recommendedAction = "Tente alternar para 3G nas configurações de rede ou aguarde estabilização da ERB regional."
            )
        }

        if (!isDataEnabled) {
            evidence += "Sinal RF presente (${dbm ?: "--"} dBm), porém Dados Móveis desativados"
            return NetworkHealthStatus.UNAVAILABLE to RootCauseDiagnosis(
                origin = FailureOrigin.DEVICE_CONFIGURATION,
                headline = "Dados móveis desativados no aparelho",
                summary = "A torre está acessível para voz, mas a chave de Dados Móveis está desligada no celular.",
                evidence = evidence,
                recommendedAction = "Ative os Dados Móveis nas configurações do aparelho."
            )
        }

        val weakSignal = (dbm != null && dbm <= -112) || signalLevel <= 1
        val frequentHandoffs = recentSwitches >= 2
        val dataLinkBroken = !hasCellularTransport || probeSuccess == false
        val highLatency = probeLatency != null && probeLatency > 1200L

        if (!hasPhonePermission && dbm == null) {
            evidence += "Permissão de Telefone pendente para leitura detalhada"
            return NetworkHealthStatus.UNSTABLE to RootCauseDiagnosis(
                origin = FailureOrigin.DEVICE_CONFIGURATION,
                headline = "Permissão de diagnóstico pendente",
                summary = "Conceda acesso ao estado do telefone para validar o tipo 3G/4G e potência real.",
                evidence = evidence,
                recommendedAction = "Toque em Conceder Permissões no topo do painel."
            )
        }

        if (weakSignal || frequentHandoffs || dataLinkBroken || highLatency) {
            evidence += "Chip SIM pronto • Modo Avião OFF • Dados Móveis ON (aparelho OK)"
            if (dbm != null) evidence += "Potência RF: $dbm dBm (${if (weakSignal) "muito fraca" else "aceitável"})"
            if (frequentHandoffs) evidence += "$recentSwitches trocas automáticas 4G ↔ 3G no último minuto"
            if (dataLinkBroken) evidence += "Sem roteamento IP validado pela portadora celular"
            if (highLatency) evidence += "Latência elevada na operadora: ${probeLatency} ms"

            val headline = when {
                dataLinkBroken && !weakSignal -> "Falha de dados no núcleo/torre da operadora"
                frequentHandoffs -> "Oscilação na torre regional (ping-pong 4G ↔ 3G)"
                weakSignal -> "Sinal RF crítico da torre da região"
                else -> "Congestionamento na torre da operadora"
            }

            val summary = when {
                dataLinkBroken && !weakSignal ->
                    "A torre entrega sinal de rádio (${dbm ?: "--"} dBm), mas o tráfego de dados não está sendo roteado pela operadora."
                frequentHandoffs ->
                    "A antena da região está instável, forçando o aparelho a alternar repetidamente entre 4G e 3G."
                weakSignal ->
                    "Baixa potência recebida da torre local; alternar temporariamente para 3G pode dar mais estabilidade."
                else ->
                    "Alta latência detectada na resposta da rede móvel (${probeLatency} ms)."
            }

            return NetworkHealthStatus.UNSTABLE to RootCauseDiagnosis(
                origin = FailureOrigin.CARRIER_TOWER_REGION,
                headline = headline,
                summary = summary,
                evidence = evidence,
                recommendedAction = "Use 'Reconectar Agora' ou experimente alternar entre 4G e 3G."
            )
        }

        evidence += "Chip SIM pronto • Dados Móveis ON • Modo Avião OFF"
        evidence += "Tecnologia ativa: ${generation.displayLabel}"
        if (dbm != null) evidence += "Potência RF: $dbm dBm (Nível $signalLevel/4)"
        if (probeLatency != null) evidence += "Resposta da operadora: ${probeLatency} ms"
        if (isValidated) evidence += "Conectividade IP validada"

        return NetworkHealthStatus.STABLE to RootCauseDiagnosis(
            origin = FailureOrigin.NONE,
            headline = "Rede celular e torre operando normalmente",
            summary = "Sinal consistente em ${generation.displayLabel} sem sinais de falha no aparelho ou na torre.",
            evidence = evidence,
            recommendedAction = null
        )
    }

    private fun mapNetworkType(type: Int, serviceStateCode: Int): Pair<NetworkGeneration, String> {
        if (serviceStateCode == ServiceState.STATE_OUT_OF_SERVICE || serviceStateCode == ServiceState.STATE_POWER_OFF) {
            return NetworkGeneration.NONE to "Sem Serviço"
        }
        return when (type) {
            TelephonyManager.NETWORK_TYPE_NR -> NetworkGeneration.G5 to "5G NR"
            TelephonyManager.NETWORK_TYPE_LTE -> NetworkGeneration.G4 to "4G LTE"
            19 -> NetworkGeneration.G4 to "4G+ LTE-CA" // NETWORK_TYPE_LTE_CA
            TelephonyManager.NETWORK_TYPE_IWLAN -> NetworkGeneration.G4 to "IWLAN (Wi-Fi Calling)"
            TelephonyManager.NETWORK_TYPE_UMTS -> NetworkGeneration.G3 to "3G UMTS"
            TelephonyManager.NETWORK_TYPE_HSDPA -> NetworkGeneration.G3 to "3G HSDPA"
            TelephonyManager.NETWORK_TYPE_HSUPA -> NetworkGeneration.G3 to "3G HSUPA"
            TelephonyManager.NETWORK_TYPE_HSPA -> NetworkGeneration.G3 to "3G HSPA"
            TelephonyManager.NETWORK_TYPE_HSPAP -> NetworkGeneration.G3 to "3G HSPA+"
            TelephonyManager.NETWORK_TYPE_EVDO_0,
            TelephonyManager.NETWORK_TYPE_EVDO_A,
            TelephonyManager.NETWORK_TYPE_EVDO_B,
            TelephonyManager.NETWORK_TYPE_EHRPD -> NetworkGeneration.G3 to "3G EVDO"
            TelephonyManager.NETWORK_TYPE_TD_SCDMA -> NetworkGeneration.G3 to "3G TD-SCDMA"
            TelephonyManager.NETWORK_TYPE_GPRS -> NetworkGeneration.G2 to "2G GPRS"
            TelephonyManager.NETWORK_TYPE_EDGE -> NetworkGeneration.G2 to "2G EDGE"
            TelephonyManager.NETWORK_TYPE_CDMA,
            TelephonyManager.NETWORK_TYPE_1xRTT,
            TelephonyManager.NETWORK_TYPE_IDEN -> NetworkGeneration.G2 to "2G CDMA/GSM"
            else -> NetworkGeneration.UNKNOWN to "Desconhecido"
        }
    }

    private data class RfMetrics(
        val level: Int,
        val dbm: Int?,
        val asu: Int?,
        val rsrp: Int?,
        val rsrq: Int?,
        val rssnr: Int?,
        val qualityLabel: String
    )

    private fun extractSignalMetrics(signal: SignalStrength?, activeTower: CellTowerInfo?): RfMetrics {
        var dbm: Int? = activeTower?.dbm
        var asu: Int? = activeTower?.asu
        var rsrp: Int? = null
        var rsrq: Int? = null
        var rssnr: Int? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && signal != null) {
            val strengths = signal.cellSignalStrengths
            val lte = strengths.filterIsInstance<CellSignalStrengthLte>().firstOrNull()
            val wcdma = strengths.filterIsInstance<CellSignalStrengthWcdma>().firstOrNull()
            val nr = strengths.filterIsInstance<CellSignalStrengthNr>().firstOrNull()
            val primary = lte ?: nr ?: wcdma ?: strengths.firstOrNull()
            if (primary != null) {
                if (primary.dbm != CellInfo.UNAVAILABLE && primary.dbm in -145..-30) {
                    dbm = primary.dbm
                }
                if (primary.asuLevel != CellInfo.UNAVAILABLE && primary.asuLevel in 0..99) {
                    asu = primary.asuLevel
                }
            }
            if (lte != null) {
                if (lte.rsrp != CellInfo.UNAVAILABLE && lte.rsrp in -145..-40) rsrp = lte.rsrp
                if (lte.rsrq != CellInfo.UNAVAILABLE && lte.rsrq in -35..0) rsrq = lte.rsrq
                if (lte.rssnr != CellInfo.UNAVAILABLE && lte.rssnr in -20..30) rssnr = lte.rssnr
            }
        }

        val level = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && signal != null) {
            signal.level.coerceIn(0, 4)
        } else {
            when {
                dbm == null -> 0
                dbm >= -85 -> 4
                dbm >= -95 -> 3
                dbm >= -105 -> 2
                dbm >= -115 -> 1
                else -> 0
            }
        }

        val qualityLabel = when {
            dbm == null -> "Sem leitura RF"
            dbm >= -85 -> "Excelente"
            dbm >= -95 -> "Bom"
            dbm >= -105 -> "Moderado"
            dbm >= -115 -> "Fraco"
            else -> "Crítico"
        }

        return RfMetrics(level, dbm, asu, rsrp, rsrq, rssnr, qualityLabel)
    }

    @SuppressLint("MissingPermission")
    private fun parseCellInfos(): List<CellTowerInfo> {
        val raw = try {
            telephonyManager.allCellInfo ?: emptyList()
        } catch (_: SecurityException) {
            return emptyList()
        }
        return raw.mapNotNull { info ->
            when (info) {
                is CellInfoLte -> {
                    val id: CellIdentityLte = info.cellIdentity
                    val sig = info.cellSignalStrength
                    val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mccString ?: "---" else @Suppress("DEPRECATION") id.mcc.toString()
                    val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mncString ?: "--" else @Suppress("DEPRECATION") id.mnc.toString()
                    val dbm = sig.dbm.takeIf { it in -150..-30 } ?: -110
                    val ta = sig.timingAdvance.takeIf { it != CellInfo.UNAVAILABLE && it in 0..1282 }
                    val estDist = estimateTowerDistanceMeters(dbm, ta, NetworkGeneration.G4)
                    val earfcn = id.earfcn.takeIf { it != CellInfo.UNAVAILABLE }
                    val bandsArr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) id.bands else null
                    val bandInfo = RfBandMapper.fromLteEarfcn(earfcn, bandsArr)
                    val bwKhz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        id.bandwidth.takeIf { it != CellInfo.UNAVAILABLE && it > 0 }
                    } else null
                    CellTowerInfo(
                        mcc = mcc,
                        mnc = mnc,
                        lacOrTac = id.tac.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                        cellId = id.ci.takeIf { it != CellInfo.UNAVAILABLE }?.toLong() ?: 0L,
                        pciOrPsc = id.pci.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                        generation = NetworkGeneration.G4,
                        dbm = dbm,
                        asu = sig.asuLevel.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                        timingAdvance = ta,
                        channelNumber = earfcn,
                        bandName = bandInfo?.bandName,
                        frequencyMhz = bandInfo?.frequencyMhz,
                        bandwidthKhz = bwKhz,
                        estimatedDistanceMeters = estDist,
                        isRegistered = info.isRegistered
                    )
                }
                is CellInfoWcdma -> {
                    val id: CellIdentityWcdma = info.cellIdentity
                    val sig = info.cellSignalStrength
                    val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mccString ?: "---" else @Suppress("DEPRECATION") id.mcc.toString()
                    val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mncString ?: "--" else @Suppress("DEPRECATION") id.mnc.toString()
                    val dbm = sig.dbm.takeIf { it in -150..-30 } ?: -108
                    val uarfcn = id.uarfcn.takeIf { it != CellInfo.UNAVAILABLE }
                    val bandInfo = RfBandMapper.fromWcdmaUarfcn(uarfcn)
                    CellTowerInfo(
                        mcc = mcc,
                        mnc = mnc,
                        lacOrTac = id.lac.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                        cellId = id.cid.takeIf { it != CellInfo.UNAVAILABLE }?.toLong() ?: 0L,
                        pciOrPsc = id.psc.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                        generation = NetworkGeneration.G3,
                        dbm = dbm,
                        asu = sig.asuLevel.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                        timingAdvance = null,
                        channelNumber = uarfcn,
                        bandName = bandInfo?.bandName,
                        frequencyMhz = bandInfo?.frequencyMhz,
                        bandwidthKhz = 5000,
                        estimatedDistanceMeters = estimateTowerDistanceMeters(dbm, null, NetworkGeneration.G3),
                        isRegistered = info.isRegistered
                    )
                }
                is CellInfoGsm -> {
                    val id: CellIdentityGsm = info.cellIdentity
                    val sig = info.cellSignalStrength
                    val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mccString ?: "---" else @Suppress("DEPRECATION") id.mcc.toString()
                    val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mncString ?: "--" else @Suppress("DEPRECATION") id.mnc.toString()
                    val dbm = sig.dbm.takeIf { it in -150..-30 } ?: -105
                    CellTowerInfo(
                        mcc = mcc,
                        mnc = mnc,
                        lacOrTac = id.lac.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                        cellId = id.cid.takeIf { it != CellInfo.UNAVAILABLE }?.toLong() ?: 0L,
                        pciOrPsc = id.bsic.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                        generation = NetworkGeneration.G2,
                        dbm = dbm,
                        asu = sig.asuLevel.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                        timingAdvance = null,
                        channelNumber = id.arfcn.takeIf { it != CellInfo.UNAVAILABLE },
                        bandName = "GSM",
                        frequencyMhz = 900,
                        estimatedDistanceMeters = estimateTowerDistanceMeters(dbm, null, NetworkGeneration.G2),
                        isRegistered = info.isRegistered
                    )
                }
                else -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr) {
                        val id = info.cellIdentity as CellIdentityNr
                        val sig = info.cellSignalStrength as CellSignalStrengthNr
                        val dbm = sig.dbm.takeIf { it in -150..-30 } ?: -105
                        val nrarfcn = id.nrarfcn.takeIf { it != CellInfo.UNAVAILABLE }
                        val bandsArr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) id.bands else null
                        val bandInfo = RfBandMapper.fromNrArfcn(nrarfcn, bandsArr)
                        CellTowerInfo(
                            mcc = id.mccString ?: "---",
                            mnc = id.mncString ?: "--",
                            lacOrTac = id.tac.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                            cellId = id.nci.takeIf { it != CellInfo.UNAVAILABLE_LONG } ?: 0L,
                            pciOrPsc = id.pci.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                            generation = NetworkGeneration.G5,
                            dbm = dbm,
                            asu = sig.asuLevel.takeIf { it != CellInfo.UNAVAILABLE } ?: 0,
                            timingAdvance = null,
                            channelNumber = nrarfcn,
                            bandName = bandInfo?.bandName,
                            frequencyMhz = bandInfo?.frequencyMhz,
                            estimatedDistanceMeters = estimateTowerDistanceMeters(dbm, null, NetworkGeneration.G5),
                            isRegistered = info.isRegistered
                        )
                    } else null
                }
            }
        }
    }

    private fun estimateTowerDistanceMeters(
        dbm: Int,
        timingAdvance: Int?,
        generation: NetworkGeneration
    ): Double {
        // 3GPP TS 36.213 LTE Timing Advance: 1 TA unit ~= 78.12 meters (16 * Ts * c / 2)
        if (timingAdvance != null && timingAdvance > 0) {
            return (timingAdvance * 78.12).coerceIn(50.0, 35_000.0)
        }
        // Fallback: Empirical COST-231 / Log-Distance Path Loss estimate
        val txEirpDbm = when (generation) {
            NetworkGeneration.G4 -> 43.0
            NetworkGeneration.G3 -> 40.0
            else -> 38.0
        }
        val pathLossAt1m = if (generation == NetworkGeneration.G3) 34.0 else 38.0
        val pathLossExponent = 3.3
        val loss = (txEirpDbm - dbm) - pathLossAt1m
        val dist = 10.0.pow((loss / (10.0 * pathLossExponent)).coerceIn(1.3, 4.2))
        return dist.coerceIn(60.0, 18_000.0)
    }

    private fun findCellularCapabilities(): NetworkCapabilities? {
        activeCellularNetwork?.let { net ->
            val caps = connectivityManager.getNetworkCapabilities(net)
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                return caps
            }
        }
        @Suppress("DEPRECATION")
        val allNets = connectivityManager.allNetworks
        for (net in allNets) {
            val caps = connectivityManager.getNetworkCapabilities(net)
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                activeCellularNetwork = net
                return caps
            }
        }
        return null
    }

    private suspend fun runCellularReachabilityProbe(): Pair<Boolean, Long?> = withContext(Dispatchers.IO) {
        val net = activeCellularNetwork
        val start = System.currentTimeMillis()
        try {
            val socket = net?.socketFactory?.createSocket() ?: Socket()
            socket.use { s ->
                s.connect(InetSocketAddress("1.1.1.1", 443), 2500)
            }
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            true to elapsed
        } catch (_: Exception) {
            false to null
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshTowerDistanceWithGps() {
        val hasFine = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine) {
            _towerMapState.update {
                it.copy(
                    isLocating = false,
                    locationError = "Permissão de GPS necessária para localizar sua posição em relação à torre."
                )
            }
            return
        }

        _towerMapState.update { it.copy(isLocating = true, locationError = null) }
        addLog(
            level = LogLevel.INFO,
            category = LogCategory.GPS_MAP,
            title = "Solicitando coordenada GPS de alta precisão",
            details = "Calculando posição do aparelho e distância até a torre ERB conectada."
        )

        val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
        val cts = CancellationTokenSource()
        fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
            .addOnSuccessListener { location ->
                if (location != null) {
                    _towerMapState.update {
                        it.copy(
                            userLatitude = location.latitude,
                            userLongitude = location.longitude,
                            locationAccuracyMeters = location.accuracy,
                            isLocating = false,
                            locationError = null
                        )
                    }
                    updateTowerEstimateFromTelemetry()
                    val t = _telemetry.value
                    recordHeatmapPoint(
                        lat = location.latitude,
                        lon = location.longitude,
                        dbm = t.signalDbm,
                        generation = t.generation,
                        health = t.healthStatus,
                        bandLabel = t.activeBandLabel?.let { b ->
                            t.activeFrequencyMhz?.let { f -> "$b ($f MHz)" } ?: b
                        }
                    )
                    val dist = _towerMapState.value.estimatedDistanceMeters?.roundToInt()
                    addLog(
                        level = LogLevel.SUCCESS,
                        category = LogCategory.GPS_MAP,
                        title = "Posição GPS obtida",
                        details = "Lat: ${"%.5f".format(location.latitude)}, Lon: ${"%.5f".format(location.longitude)} • Distância estimada à torre: ${dist ?: "--"} m."
                    )
                } else {
                    _towerMapState.update {
                        it.copy(
                            isLocating = false,
                            locationError = "GPS ativo, mas sem fixação recente. Tente em área aberta."
                        )
                    }
                }
            }
            .addOnFailureListener { err ->
                _towerMapState.update {
                    it.copy(
                        isLocating = false,
                        locationError = "Falha ao ler GPS: ${err.localizedMessage ?: "Indisponível"}"
                    )
                }
            }
    }

    @SuppressLint("MissingPermission")
    private fun captureHeatmapSamplePassive(
        dbm: Int?,
        generation: NetworkGeneration,
        health: NetworkHealthStatus,
        bandLabel: String?
    ) {
        val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
        fusedClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                recordHeatmapPoint(loc.latitude, loc.longitude, dbm, generation, health, bandLabel)
            }
        }
    }

    private fun recordHeatmapPoint(
        lat: Double,
        lon: Double,
        dbm: Int?,
        generation: NetworkGeneration,
        health: NetworkHealthStatus,
        bandLabel: String?
    ) {
        val prev = _geoHeatmapSamples.value.firstOrNull()
        if (prev != null) {
            val movedMeters = haversineMeters(prev.latitude, prev.longitude, lat, lon)
            if (movedMeters < 12.0 && prev.generation == generation && prev.healthStatus == health) {
                return
            }
        }
        val now = System.currentTimeMillis()
        val sample = GeoSignalSample(
            id = geoSampleIdGen.getAndIncrement(),
            latitude = lat,
            longitude = lon,
            dbm = dbm,
            generation = generation,
            healthStatus = health,
            bandLabel = bandLabel,
            timestampMillis = now,
            formattedTime = timeFormatter.format(Date(now))
        )
        _geoHeatmapSamples.update { list ->
            (listOf(sample) + list).take(200)
        }
    }

    private fun updateTowerEstimateFromTelemetry() {
        val map = _towerMapState.value
        val uLat = map.userLatitude ?: return
        val uLon = map.userLongitude ?: return

        val tower = _telemetry.value.activeTower
        val dbm = tower?.dbm ?: _telemetry.value.signalDbm
        val distanceMeters = when {
            tower?.estimatedDistanceMeters != null -> tower.estimatedDistanceMeters
            dbm != null -> estimateTowerDistanceMeters(dbm, null, _telemetry.value.generation)
            else -> null
        }

        if (distanceMeters == null) {
            _towerMapState.update {
                it.copy(
                    estimatedDistanceMeters = null,
                    distanceMethodLabel = "Sem leitura da torre conectada no momento."
                )
            }
            return
        }

        // Deterministic azimuth based on Cell ID + PCI so the sector pin remains stable for the same ERB
        val seed = ((tower?.cellId ?: 101L) * 37L + (tower?.pciOrPsc ?: 17) * 13L) % 360L
        val bearing = ((seed + 360L) % 360L).toFloat()
        val (tLat, tLon) = destinationCoordinate(uLat, uLon, distanceMeters, bearing.toDouble())
        val haversine = haversineMeters(uLat, uLon, tLat, tLon)

        val methodLabel = if (tower?.timingAdvance != null) {
            "Cálculo por Timing Advance LTE (TA=${tower.timingAdvance}) + GPS"
        } else {
            "Estimativa por Atenuação RF (${dbm ?: "--"} dBm) + GPS"
        }

        _towerMapState.update {
            it.copy(
                estimatedTowerLatitude = tLat,
                estimatedTowerLongitude = tLon,
                estimatedDistanceMeters = haversine,
                distanceMethodLabel = methodLabel,
                bearingDegrees = bearing
            )
        }
    }

    private fun destinationCoordinate(
        latDeg: Double,
        lonDeg: Double,
        distanceMeters: Double,
        bearingDeg: Double
    ): Pair<Double, Double> {
        val earthRadius = 6_371_000.0
        val angularDist = distanceMeters / earthRadius
        val bearingRad = Math.toRadians(bearingDeg)
        val lat1 = Math.toRadians(latDeg)
        val lon1 = Math.toRadians(lonDeg)

        val lat2 = asin(
            sin(lat1) * cos(angularDist) + cos(lat1) * sin(angularDist) * cos(bearingRad)
        )
        val lon2 = lon1 + atan2(
            sin(bearingRad) * sin(angularDist) * cos(lat1),
            cos(angularDist) - sin(lat1) * sin(lat2)
        )
        return Math.toDegrees(lat2) to Math.toDegrees(lon2)
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }

    private fun addLog(
        level: LogLevel,
        category: LogCategory,
        title: String,
        details: String
    ) {
        val now = System.currentTimeMillis()
        val entry = DiagnosticLogEntry(
            id = logIdGen.getAndIncrement(),
            timestampMillis = now,
            formattedTime = logTimeFormatter.format(Date(now)),
            level = level,
            category = category,
            title = title,
            details = details
        )
        _logs.update { current ->
            (listOf(entry) + current).take(250)
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: CellularMonitorRepository? = null

        fun getInstance(context: Context): CellularMonitorRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: CellularMonitorRepository(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }
    }
}
