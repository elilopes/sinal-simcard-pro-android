package com.example.model

enum class NetworkGeneration(val shortLabel: String, val displayLabel: String) {
    G5("5G", "5G (NR)"),
    G4("4G", "4G (LTE)"),
    G3("3G", "3G (UMTS/HSPA)"),
    G2("2G", "2G (GSM/EDGE)"),
    NONE("Sem Sinal", "Sem Rede Celular"),
    UNKNOWN("Desconhecida", "Tecnologia Desconhecida")
}

enum class PreferredMode(val label: String, val description: String) {
    AUTO("Automático (4G/3G)", "Permite que o aparelho escolha a melhor cobertura disponível."),
    ONLY_4G("Priorizar 4G (LTE)", "Direciona o aparelho para operar preferencialmente em 4G."),
    ONLY_3G("Priorizar 3G (WCDMA)", "Direciona para 3G quando o 4G estiver congestionado ou fraco.")
}

enum class NetworkHealthStatus(val label: String) {
    STABLE("Rede Estável"),
    UNSTABLE("Rede Instável"),
    UNAVAILABLE("Rede Indisponível")
}

enum class FailureOrigin(val label: String) {
    NONE("Operação Normal"),
    CARRIER_TOWER_REGION("Problema na Torre / Região da Operadora"),
    DEVICE_CONFIGURATION("Problema no Aparelho / Configuração"),
    MIXED_OR_INDETERMINATE("Indisponibilidade em Análise")
}

enum class LogLevel(val label: String) {
    INFO("INFO"),
    SUCCESS("OK"),
    WARNING("AVISO"),
    ALERT("ALERTA"),
    ERROR("ERRO")
}

enum class LogCategory(val label: String) {
    SIGNAL("SINAL"),
    MODE_SWITCH("MODO 3G/4G"),
    TOWER_ERB("TORRE/ERB"),
    DEVICE("APARELHO"),
    RECONNECT("RECONEXÃO"),
    GPS_MAP("MAPA/GPS")
}

data class DiagnosticLogEntry(
    val id: Long,
    val timestampMillis: Long,
    val formattedTime: String,
    val level: LogLevel,
    val category: LogCategory,
    val title: String,
    val details: String
)

data class CellTowerInfo(
    val mcc: String,
    val mnc: String,
    val lacOrTac: Int,
    val cellId: Long,
    val pciOrPsc: Int,
    val generation: NetworkGeneration,
    val dbm: Int,
    val asu: Int,
    val timingAdvance: Int?,
    val channelNumber: Int?,
    val bandName: String? = null,
    val frequencyMhz: Int? = null,
    val bandwidthKhz: Int? = null,
    val estimatedDistanceMeters: Double?,
    val isRegistered: Boolean
)

data class RootCauseDiagnosis(
    val origin: FailureOrigin,
    val headline: String,
    val summary: String,
    val evidence: List<String>,
    val recommendedAction: String?
)

data class OnScreenAlert(
    val id: Long,
    val title: String,
    val message: String,
    val isCritical: Boolean,
    val origin: FailureOrigin,
    val timestampMillis: Long,
    val canAutoReconnect: Boolean,
    val needsNetworkSettings: Boolean
)

data class PermissionSnapshot(
    val hasPhoneState: Boolean = false,
    val hasFineLocation: Boolean = false,
    val hasNotifications: Boolean = false
)

enum class PrivilegeBackend(val label: String) {
    NONE("Modo Padrão (Sem Root/Shizuku)"),
    SHIZUKU("Shizuku Ativo"),
    ROOT("Acesso Root (su)")
}

data class PrivilegeState(
    val isChecking: Boolean = true,
    val shizukuRunning: Boolean = false,
    val shizukuGranted: Boolean = false,
    val shizukuServiceBound: Boolean = false,
    val rootBinaryPresent: Boolean = false,
    val rootGranted: Boolean = false,
    val activeBackend: PrivilegeBackend = PrivilegeBackend.NONE,
    val backgroundSwitchingEnabled: Boolean = false,
    val showRootConfirmationDialog: Boolean = false,
    val statusDetail: String = "Verificando Shizuku e acesso Root..."
)

enum class LteBandOption(val bandNumber: Int?, val label: String, val freqDesc: String) {
    AUTO(null, "Todas (Auto)", "Seleção automática da operadora"),
    B28(28, "B28 • 700 MHz", "Maior alcance e penetração rural"),
    B5(5, "B5 • 850 MHz", "Alcance estendido 3G/4G"),
    B3(3, "B3 • 1800 MHz", "Equilíbrio alcance e velocidade"),
    B1(1, "B1 • 2100 MHz", "Capacidade urbana padrão"),
    B7(7, "B7 • 2600 MHz", "Alta velocidade urbana")
}

data class SpeedTestState(
    val isRunning: Boolean = false,
    val phaseLabel: String = "Pronto para testar na rede celular",
    val progress: Float = 0f,
    val pingMs: Long? = null,
    val jitterMs: Double? = null,
    val packetLossPercent: Double? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val testedViaCellularOnly: Boolean = false,
    val conclusion: String? = null,
    val errorMessage: String? = null,
    val lastTestedFormatted: String? = null
)

data class GeoSignalSample(
    val id: Long,
    val latitude: Double,
    val longitude: Double,
    val dbm: Int?,
    val generation: NetworkGeneration,
    val healthStatus: NetworkHealthStatus,
    val bandLabel: String?,
    val timestampMillis: Long,
    val formattedTime: String
)

data class RawRadioLogLine(
    val id: Long,
    val rawText: String,
    val tag: String,
    val isAlertOrError: Boolean
)

data class CellularTelemetryState(
    val carrierName: String = "Verificando operadora...",
    val simOperatorName: String = "",
    val simStateLabel: String = "Desconhecido",
    val isSimReady: Boolean = false,
    val isAirplaneModeOn: Boolean = false,
    val isDataEnabled: Boolean = true,
    val serviceStateCode: Int = -1,
    val serviceStateLabel: String = "Consultando rádio...",
    val generation: NetworkGeneration = NetworkGeneration.UNKNOWN,
    val networkTypeName: String = "Desconhecido",
    val activeBandLabel: String? = null,
    val activeFrequencyMhz: Int? = null,
    val activeBandwidthMhz: Double? = null,
    val isCarrierAggregation: Boolean = false,
    val aggregatedCarriersCount: Int = 1,
    val selectedBandLock: LteBandOption = LteBandOption.AUTO,
    val isRadioResetting: Boolean = false,
    val signalLevel: Int = 0, // 0..4
    val signalDbm: Int? = null,
    val signalAsu: Int? = null,
    val rsrpDbm: Int? = null,
    val rsrqDb: Int? = null,
    val rssnrDb: Int? = null,
    val signalQualityLabel: String = "Sem leitura",
    val isCellularTransportActive: Boolean = false,
    val isInternetValidated: Boolean = false,
    val probeLatencyMs: Long? = null,
    val probeSucceeded: Boolean? = null,
    val healthStatus: NetworkHealthStatus = NetworkHealthStatus.UNAVAILABLE,
    val rootCause: RootCauseDiagnosis = RootCauseDiagnosis(
        origin = FailureOrigin.MIXED_OR_INDETERMINATE,
        headline = "Iniciando diagnóstico da rede...",
        summary = "Coletando métricas do modem celular e conectividade da operadora.",
        evidence = emptyList(),
        recommendedAction = null
    ),
    val preferredMode: PreferredMode = PreferredMode.AUTO,
    val autoReconnectEnabled: Boolean = true,
    val realtimeNotificationEnabled: Boolean = true,
    val isReconnecting: Boolean = false,
    val reconnectAttempts: Int = 0,
    val lastReconnectMessage: String? = null,
    val recentModeSwitchesInMinute: Int = 0,
    val activeTower: CellTowerInfo? = null,
    val neighboringTowers: List<CellTowerInfo> = emptyList(),
    val signalHistoryDbm: List<Int> = emptyList(),
    val activeAlert: OnScreenAlert? = null,
    val permissions: PermissionSnapshot = PermissionSnapshot(),
    val privilegeState: PrivilegeState = PrivilegeState(),
    val speedTestState: SpeedTestState = SpeedTestState(),
    val lastUpdatedFormatted: String = "--:--:--"
)

data class TowerMapState(
    val userLatitude: Double? = null,
    val userLongitude: Double? = null,
    val locationAccuracyMeters: Float? = null,
    val estimatedTowerLatitude: Double? = null,
    val estimatedTowerLongitude: Double? = null,
    val estimatedDistanceMeters: Double? = null,
    val distanceMethodLabel: String = "Aguardando leitura GPS e torre...",
    val bearingDegrees: Float? = null,
    val isLocating: Boolean = false,
    val locationError: String? = null
)
