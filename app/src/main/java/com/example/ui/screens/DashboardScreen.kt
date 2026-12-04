package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WifiTetheringError
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.CellularTelemetryState
import com.example.model.FailureOrigin
import com.example.model.LteBandOption
import com.example.model.NetworkGeneration
import com.example.model.NetworkHealthStatus
import com.example.model.PreferredMode
import com.example.model.PrivilegeBackend
import com.example.model.PrivilegeState
import com.example.model.SpeedTestState
import com.example.ui.components.OnScreenAlertBanner
import com.example.ui.components.PrivilegeLedBadge
import com.example.ui.components.ShizukuRequirementTag
import com.example.ui.components.SignalArcGauge
import com.example.ui.components.SignalSparklineChart
import com.example.ui.theme.SignalCritical
import com.example.ui.theme.SignalHealthy
import com.example.ui.theme.SignalWarning

@Composable
fun DashboardScreen(
    state: CellularTelemetryState,
    onRequestCorePermissions: () -> Unit,
    onSelectPreferredMode: (PreferredMode) -> Unit,
    onOpenMobileNetworkSettings: () -> Unit,
    onTriggerReconnect: () -> Unit,
    onRunManualCheck: () -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onToggleRealtimeNotifications: (Boolean) -> Unit,
    onDismissAlert: () -> Unit,
    onOpenTowerMap: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onRequestRootPermission: () -> Unit,
    onToggleBackgroundSwitching: (Boolean) -> Unit,
    onRecheckPrivileges: () -> Unit,
    onRunSpeedTest: () -> Unit,
    onSelectLteBandLock: (LteBandOption) -> Unit,
    onRestartRadioModem: () -> Unit,
    onCloseApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val healthColor = when (state.healthStatus) {
        NetworkHealthStatus.STABLE -> SignalHealthy
        NetworkHealthStatus.UNSTABLE -> SignalWarning
        NetworkHealthStatus.UNAVAILABLE -> SignalCritical
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Missing permissions card if READ_PHONE_STATE or POST_NOTIFICATIONS missing
            if (!state.permissions.hasPhoneState || !state.permissions.hasNotifications) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Permissões necessárias para diagnóstico",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Autorize Telefone (para ler 3G/4G e operadora) e Notificações (para alertas em tempo real na barra).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = onRequestCorePermissions,
                                modifier = Modifier.testTag("grant_core_permissions_button")
                            ) {
                                Text("Conceder Permissões")
                            }
                        }
                    }
                }
            }

            // 2. Real-time On-Screen Alert Banner
            if (state.activeAlert != null) {
                item {
                    OnScreenAlertBanner(
                        alert = state.activeAlert,
                        isReconnecting = state.isReconnecting,
                        onReconnect = onTriggerReconnect,
                        onOpenNetworkSettings = onOpenMobileNetworkSettings,
                        onDismiss = onDismissAlert,
                        onCloseApp = onCloseApp
                    )
                }
            }

            // 3. Hero Signal & Carrier Telemetry Card
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hero_signal_card"),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                ShizukuRequirementTag(usesShizuku = false)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = state.carrierName,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${state.serviceStateLabel} • ${state.simStateLabel}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))
                            GenerationBadge(generation = state.generation)
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Surface(
                            color = healthColor.copy(alpha = 0.14f),
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, healthColor.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = when (state.healthStatus) {
                                            NetworkHealthStatus.STABLE -> Icons.Default.CheckCircle
                                            NetworkHealthStatus.UNSTABLE -> Icons.Default.WifiTetheringError
                                            NetworkHealthStatus.UNAVAILABLE -> Icons.Default.ErrorOutline
                                        },
                                        contentDescription = null,
                                        tint = healthColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = state.healthStatus.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = healthColor
                                    )
                                }
                                Text(
                                    text = "Atualizado ${state.lastUpdatedFormatted}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SignalArcGauge(
                                dbm = state.signalDbm,
                                signalLevel = state.signalLevel,
                                healthStatus = state.healthStatus,
                                qualityLabel = state.signalQualityLabel,
                                isReconnecting = state.isReconnecting
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TelemetryMetricRow("Tecnologia", state.networkTypeName)
                                val bandText = state.activeBandLabel?.let { b ->
                                    state.activeFrequencyMhz?.let { f -> "$b • $f MHz" } ?: b
                                } ?: "--"
                                TelemetryMetricRow("Banda / Freq.", bandText)
                                TelemetryMetricRow(
                                    "Agregação",
                                    if (state.isCarrierAggregation) "4G+ CA (${state.aggregatedCarriersCount}x)"
                                    else state.activeBandwidthMhz?.let { "${"%.0f".format(it)} MHz" } ?: "Portadora Única"
                                )
                                TelemetryMetricRow("RSRP", state.rsrpDbm?.let { "$it dBm" } ?: "--")
                                TelemetryMetricRow("RSRQ / SNR", "${state.rsrqDb ?: "--"} / ${state.rssnrDb ?: "--"} dB")
                                TelemetryMetricRow(
                                    "Latência Rede",
                                    state.probeLatencyMs?.let { "${it} ms" }
                                        ?: if (state.probeSucceeded == false) "Sem resposta" else "--"
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        SignalSparklineChart(
                            samplesDbm = state.signalHistoryDbm,
                            accentColor = healthColor
                        )
                    }
                }
            }

            // 4. Root Cause Diagnosis Card: Tower vs Device
            item {
                RootCauseCard(state = state)
            }

            // 4b. Cellular Speed, Jitter & Packet Loss Test Card
            item {
                SpeedTestCard(
                    speedState = state.speedTestState,
                    onRunSpeedTest = onRunSpeedTest
                )
            }

            // 5. 3G / 4G Mode Control & Automatic Reconnection Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapHoriz,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Modo 3G / 4G e Reconexão",
                                    style = MaterialTheme.typography.titleLarge
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            ShizukuRequirementTag(usesShizuku = false)
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        PrivilegeStatusBanner(
                            privilege = state.privilegeState,
                            onRequestShizuku = onRequestShizukuPermission,
                            onRequestRoot = onRequestRootPermission,
                            onToggleBackgroundSwitching = onToggleBackgroundSwitching,
                            onRecheck = onRecheckPrivileges
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (state.privilegeState.backgroundSwitchingEnabled) {
                                "Alteração em 2º plano ativa (${state.privilegeState.activeBackend.label}): tocar em Auto, 4G ou 3G aplica o modo automaticamente e exibe um alerta."
                            } else {
                                "Escolha o modo alvo para monitoramento e reconexão. Para fixar a banda sem Shizuku/Root, use o atalho oficial das Configurações de Rede Móvel."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PreferredMode.entries.forEach { mode ->
                                val selected = state.preferredMode == mode
                                val shortName = when (mode) {
                                    PreferredMode.AUTO -> "Auto"
                                    PreferredMode.ONLY_4G -> "4G LTE"
                                    PreferredMode.ONLY_3G -> "3G WCDMA"
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectPreferredMode(mode) },
                                    label = {
                                        Text(
                                            text = shortName,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("mode_chip_${mode.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onTriggerReconnect,
                                enabled = !state.isReconnecting,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reconnect_now_button")
                            ) {
                                if (state.isReconnecting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (state.isReconnecting) "Reconectando..." else "Reconectar")
                            }

                            OutlinedButton(
                                onClick = onOpenMobileNetworkSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("open_network_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Alternar 3G/4G")
                            }
                        }

                        if (!state.lastReconnectMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = state.lastReconnectMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        Spacer(modifier = Modifier.height(10.dp))

                        // Privileged Shizuku/Root Band Locking & Fast Radio Reset
                        val hasPriv = state.privilegeState.activeBackend != PrivilegeBackend.NONE
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = if (hasPriv) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Trava de Banda LTE",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            ShizukuRequirementTag(usesShizuku = true)
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(LteBandOption.entries) { band ->
                                FilterChip(
                                    selected = state.selectedBandLock == band,
                                    enabled = hasPriv,
                                    onClick = { onSelectLteBandLock(band) },
                                    label = { Text(band.label) },
                                    modifier = Modifier.testTag("band_lock_chip_${band.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Reinício Rápido do Rádio/Modem",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            ShizukuRequirementTag(usesShizuku = true)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = onRestartRadioModem,
                            enabled = hasPriv && !state.isRadioResetting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("restart_radio_modem_button")
                        ) {
                            if (state.isRadioResetting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.RestartAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (state.isRadioResetting) "Reiniciando Rádio/Modem..."
                                else "Reiniciar Rádio/Modem (Modo Avião Rápido)"
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Reconexão automática (3G/4G)",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    ShizukuRequirementTag(usesShizuku = false)
                                }
                                Text(
                                    text = "Tenta renovar a conexão celular automaticamente se a rede cair ou oscilar.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.autoReconnectEnabled,
                                onCheckedChange = onToggleAutoReconnect,
                                modifier = Modifier.testTag("auto_reconnect_switch")
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.NotificationsActive,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Alertas na barra",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    ShizukuRequirementTag(usesShizuku = false)
                                }
                                Text(
                                    text = "Notifica em tempo real quedas, instabilidade e troca 4G ↔ 3G.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.realtimeNotificationEnabled,
                                onCheckedChange = onToggleRealtimeNotifications,
                                modifier = Modifier.testTag("realtime_notif_switch")
                            )
                        }
                    }
                }
            }

            // 6. Serving Cell Tower + Optional GPS Map Button Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CellTower,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "Torre da Operadora (ERB)",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    ShizukuRequirementTag(usesShizuku = false)
                                }
                            }

                            OutlinedButton(
                                onClick = onRunManualCheck,
                                modifier = Modifier.testTag("manual_scan_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SignalCellularAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Verificar")
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        val tower = state.activeTower
                        if (tower != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TelemetryMetricRow("MCC / MNC", "${tower.mcc} / ${tower.mnc}")
                                    TelemetryMetricRow("TAC / LAC", "${tower.lacOrTac}")
                                    TelemetryMetricRow("Cell ID", "${tower.cellId}")
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TelemetryMetricRow("PCI / PSC", "${tower.pciOrPsc}")
                                    TelemetryMetricRow("Canal RF", tower.channelNumber?.toString() ?: "--")
                                    TelemetryMetricRow(
                                        "Distância Est.",
                                        tower.estimatedDistanceMeters?.let {
                                            if (it >= 1000) "${"%.2f".format(it / 1000.0)} km" else "${it.toInt()} m"
                                        } ?: "--"
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = if (state.permissions.hasFineLocation) {
                                    "Aguardando resposta de CellInfo do modem para exibir ID da torre."
                                } else {
                                    "Os IDs da torre ERB (Cell ID, TAC, PCI) e o mapa de distância ficam disponíveis ao autorizar o GPS opcional."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Button(
                            onClick = onOpenTowerMap,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("open_tower_map_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Map,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Ver Mapa e Distância da Torre (GPS)")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RootCauseCard(state: CellularTelemetryState) {
    val diag = state.rootCause
    val originColor = when (diag.origin) {
        FailureOrigin.NONE -> SignalHealthy
        FailureOrigin.CARRIER_TOWER_REGION -> SignalWarning
        FailureOrigin.DEVICE_CONFIGURATION -> SignalCritical
        FailureOrigin.MIXED_OR_INDETERMINATE -> MaterialTheme.colorScheme.primary
    }
    val originIcon = when (diag.origin) {
        FailureOrigin.NONE -> Icons.Default.CheckCircle
        FailureOrigin.CARRIER_TOWER_REGION -> Icons.Default.CellTower
        FailureOrigin.DEVICE_CONFIGURATION -> Icons.Default.PhoneAndroid
        FailureOrigin.MIXED_OR_INDETERMINATE -> Icons.Default.SignalCellularAlt
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("root_cause_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.2.dp, originColor.copy(alpha = 0.65f)),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = originColor.copy(alpha = 0.16f),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Icon(
                            imageVector = originIcon,
                            contentDescription = null,
                            tint = originColor,
                            modifier = Modifier.padding(8.dp).size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "DIAGNÓSTICO: TORRE VS. APARELHO",
                            style = MaterialTheme.typography.labelSmall,
                            color = originColor
                        )
                        Text(
                            text = diag.origin.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                ShizukuRequirementTag(usesShizuku = false)
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = diag.headline,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = diag.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (diag.evidence.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                diag.evidence.forEach { item ->
                    Text(
                        text = "• $item",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }

            if (!diag.recommendedAction.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = originColor.copy(alpha = 0.12f),
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = "Recomendação: ${diag.recommendedAction}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GenerationBadge(generation: NetworkGeneration) {
    val badgeColor = when (generation) {
        NetworkGeneration.G5 -> Color(0xFF00E5FF)
        NetworkGeneration.G4 -> Color(0xFF00E676)
        NetworkGeneration.G3 -> Color(0xFFFFB300)
        NetworkGeneration.G2 -> Color(0xFFFF7043)
        NetworkGeneration.NONE -> SignalCritical
        NetworkGeneration.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = badgeColor.copy(alpha = 0.18f),
        border = BorderStroke(1.5.dp, badgeColor),
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = generation.shortLabel,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = badgeColor,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun TelemetryMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun PrivilegeStatusBanner(
    privilege: PrivilegeState,
    onRequestShizuku: () -> Unit,
    onRequestRoot: () -> Unit,
    onToggleBackgroundSwitching: (Boolean) -> Unit,
    onRecheck: () -> Unit
) {
    val active = privilege.activeBackend != PrivilegeBackend.NONE
    val accent = when (privilege.activeBackend) {
        PrivilegeBackend.SHIZUKU -> SignalHealthy
        PrivilegeBackend.ROOT -> SignalHealthy
        PrivilegeBackend.NONE -> if (privilege.shizukuRunning || privilege.rootBinaryPresent) {
            SignalWarning
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    Surface(
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("privilege_status_banner")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    PrivilegeLedBadge(
                        isOn = active,
                        label = when (privilege.activeBackend) {
                            PrivilegeBackend.SHIZUKU -> "SHIZUKU"
                            PrivilegeBackend.ROOT -> "ROOT"
                            PrivilegeBackend.NONE -> "SHIZUKU/ROOT"
                        }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    ShizukuRequirementTag(usesShizuku = true)
                }

                OutlinedButton(
                    onClick = onRecheck,
                    modifier = Modifier.testTag("recheck_privileges_button")
                ) {
                    Text("Reverificar", style = MaterialTheme.typography.labelSmall)
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = privilege.statusDetail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if ((privilege.shizukuRunning && !privilege.shizukuGranted) ||
                (privilege.rootBinaryPresent && !privilege.rootGranted)
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (privilege.shizukuRunning && !privilege.shizukuGranted) {
                        Button(
                            onClick = onRequestShizuku,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("authorize_shizuku_button")
                        ) {
                            Text("Autorizar Shizuku")
                        }
                    }
                    if (privilege.rootBinaryPresent && !privilege.rootGranted) {
                        Button(
                            onClick = onRequestRoot,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("authorize_root_button")
                        ) {
                            Text("Autorizar Root")
                        }
                    }
                }
            }

            if (active) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Alteração 3G/4G em segundo plano",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Switch(
                        checked = privilege.backgroundSwitchingEnabled,
                        onCheckedChange = onToggleBackgroundSwitching,
                        modifier = Modifier.testTag("background_switching_switch")
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedTestCard(
    speedState: SpeedTestState,
    onRunSpeedTest: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("speed_test_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Teste Celular (Ping/Jitter/Velocidade)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = speedState.phaseLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                ShizukuRequirementTag(usesShizuku = false)
            }

            if (speedState.isRunning) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { speedState.progress },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpeedMetricTile(
                    label = "Ping",
                    value = speedState.pingMs?.let { "$it ms" } ?: "--",
                    modifier = Modifier.weight(1f)
                )
                SpeedMetricTile(
                    label = "Jitter",
                    value = speedState.jitterMs?.let { "${"%.1f".format(it)} ms" } ?: "--",
                    modifier = Modifier.weight(1f)
                )
                SpeedMetricTile(
                    label = "Perda",
                    value = speedState.packetLossPercent?.let { "${"%.0f".format(it)}%" } ?: "--",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpeedMetricTile(
                    label = "Download",
                    value = speedState.downloadMbps?.let { "${"%.2f".format(it)} Mbps" } ?: "--",
                    modifier = Modifier.weight(1f)
                )
                SpeedMetricTile(
                    label = "Upload",
                    value = speedState.uploadMbps?.let { "${"%.2f".format(it)} Mbps" } ?: "--",
                    modifier = Modifier.weight(1f)
                )
            }

            val feedback = speedState.errorMessage ?: speedState.conclusion
            if (!feedback.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = feedback,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onRunSpeedTest,
                enabled = !speedState.isRunning,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("run_speed_test_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Speed,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (speedState.isRunning) "Testando rede celular..." else "Testar Velocidade e Perda de Pacotes")
            }
        }
    }
}

@Composable
private fun SpeedMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = MaterialTheme.shapes.small
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}


