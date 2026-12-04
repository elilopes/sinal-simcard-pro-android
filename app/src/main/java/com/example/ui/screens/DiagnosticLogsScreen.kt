package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.DiagnosticLogEntry
import com.example.model.LogCategory
import com.example.model.LogLevel
import com.example.model.PrivilegeBackend
import com.example.model.PrivilegeState
import com.example.model.RawRadioLogLine
import com.example.ui.components.ShizukuRequirementTag
import com.example.ui.theme.SignalCritical
import com.example.ui.theme.SignalHealthy
import com.example.ui.theme.SignalWarning

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticLogsScreen(
    logs: List<DiagnosticLogEntry>,
    totalLogsCount: Int,
    selectedCategory: LogCategory?,
    selectedLevel: LogLevel?,
    rawRadioLogs: List<RawRadioLogLine>,
    privilegeState: PrivilegeState,
    onSelectCategory: (LogCategory?) -> Unit,
    onSelectLevel: (LogLevel?) -> Unit,
    onShareLogs: () -> Unit,
    onClearLogs: () -> Unit,
    onRefreshRawRadioLogs: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onRequestRootPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSubTab by remember { mutableIntStateOf(0) }
    var filterRadioErrorsOnly by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Logs de Diagnóstico",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (selectedSubTab == 0) {
                            "${logs.size} de $totalLogsCount eventos registrados"
                        } else {
                            "${rawRadioLogs.size} linhas capturadas de logcat -b radio"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    ShizukuRequirementTag(usesShizuku = selectedSubTab == 1)
                }

                if (selectedSubTab == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = onShareLogs,
                            modifier = Modifier.testTag("share_logs_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Exportar logs",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = onClearLogs,
                            modifier = Modifier.testTag("clear_logs_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Limpar logs",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else if (privilegeState.activeBackend != PrivilegeBackend.NONE) {
                    IconButton(
                        onClick = onRefreshRawRadioLogs,
                        modifier = Modifier.testTag("refresh_ril_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Atualizar logs RIL",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            PrimaryTabRow(selectedTabIndex = selectedSubTab) {
                Tab(
                    selected = selectedSubTab == 0,
                    onClick = { selectedSubTab = 0 },
                    text = { Text("Diagnóstico") },
                    modifier = Modifier.testTag("logs_subtab_diag")
                )
                Tab(
                    selected = selectedSubTab == 1,
                    onClick = {
                        selectedSubTab = 1
                        if (privilegeState.activeBackend != PrivilegeBackend.NONE && rawRadioLogs.isEmpty()) {
                            onRefreshRawRadioLogs()
                        }
                    },
                    text = { Text("Rádio Bruto (RIL)") },
                    modifier = Modifier.testTag("logs_subtab_ril")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (selectedSubTab == 0) {
                // Category filters
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { onSelectCategory(null) },
                            label = { Text("Todos") }
                        )
                    }
                    items(LogCategory.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = {
                                onSelectCategory(if (selectedCategory == cat) null else cat)
                            },
                            label = { Text(cat.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Severity filters
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        FilterChip(
                            selected = selectedLevel == null,
                            onClick = { onSelectLevel(null) },
                            label = { Text("Nível: Todos") }
                        )
                    }
                    items(LogLevel.entries) { lvl ->
                        FilterChip(
                            selected = selectedLevel == lvl,
                            onClick = {
                                onSelectLevel(if (selectedLevel == lvl) null else lvl)
                            },
                            label = { Text(lvl.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (logs.isEmpty()) {
                    EmptyLogPlaceholder("Nenhum evento corresponde ao filtro atual.")
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("diagnostic_logs_list"),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(logs, key = { it.id }) { entry ->
                            LogEntryCard(entry = entry)
                        }
                    }
                }
            } else {
                // Raw RIL radio logcat view
                if (privilegeState.activeBackend == PrivilegeBackend.NONE) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(1.dp, SignalWarning.copy(alpha = 0.55f)),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Leitura de logcat -b radio",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                ShizukuRequirementTag(usesShizuku = true)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Os logs internos do modem RIL (rejeições EMM/ESM, handovers e falhas de chamada de dados) ficam no buffer protegido de rádio do Android.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (privilegeState.shizukuRunning || privilegeState.rootBinaryPresent) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        if (privilegeState.shizukuRunning) onRequestShizukuPermission()
                                        else onRequestRootPermission()
                                    },
                                    modifier = Modifier.testTag("ril_authorize_button")
                                ) {
                                    Text(if (privilegeState.shizukuRunning) "Autorizar Shizuku" else "Autorizar Root")
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onRefreshRawRadioLogs,
                            modifier = Modifier.testTag("capture_ril_logs_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Capturar Rádio")
                        }
                        FilterChip(
                            selected = filterRadioErrorsOnly,
                            onClick = { filterRadioErrorsOnly = !filterRadioErrorsOnly },
                            label = { Text("Alertas / EMM / Handover") }
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    val visibleLines = if (filterRadioErrorsOnly) {
                        rawRadioLogs.filter { it.isAlertOrError }
                    } else {
                        rawRadioLogs
                    }

                    if (visibleLines.isEmpty()) {
                        EmptyLogPlaceholder("Toque em 'Capturar Rádio' para ler o buffer RIL do modem.")
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("raw_ril_logs_list"),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(visibleLines, key = { it.id }) { line ->
                                Surface(
                                    color = if (line.isAlertOrError) {
                                        SignalCritical.copy(alpha = 0.12f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (line.isAlertOrError) SignalCritical.copy(alpha = 0.55f)
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                    ),
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = line.rawText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (line.isAlertOrError) SignalCritical else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyLogPlaceholder(message: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Terminal,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LogEntryCard(entry: DiagnosticLogEntry) {
    val levelColor = when (entry.level) {
        LogLevel.INFO -> MaterialTheme.colorScheme.primary
        LogLevel.SUCCESS -> SignalHealthy
        LogLevel.WARNING -> SignalWarning
        LogLevel.ALERT -> Color(0xFFFF8F00)
        LogLevel.ERROR -> SignalCritical
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(levelColor)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = levelColor.copy(alpha = 0.16f),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = entry.level.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = levelColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = entry.category.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = entry.formattedTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = entry.details,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
