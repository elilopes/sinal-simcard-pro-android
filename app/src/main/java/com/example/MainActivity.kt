package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.data.NotificationHelper
import com.example.model.PrivilegeBackend
import com.example.ui.AppTab
import com.example.ui.SinalProViewModel
import com.example.ui.components.PrivilegeLedBadge
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticLogsScreen
import com.example.ui.screens.TowerMapScreen
import com.example.ui.theme.SignalCritical
import com.example.ui.theme.SinalProTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: SinalProViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)
        handleNotificationIntent(intent)

        lifecycleScope.launch {
            viewModel.shutdownEvents.collect {
                finishAndRemoveTask()
            }
        }

        setContent {
            SinalProTheme {
                SinalProRootScreen(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onPermissionsUpdated()
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent?.action == NotificationHelper.ACTION_RECONNECT_NOW) {
            viewModel.triggerReconnect()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SinalProRootScreen(viewModel: SinalProViewModel) {
    val context = LocalContext.current
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val towerMapState by viewModel.towerMapState.collectAsStateWithLifecycle()
    val geoHeatmapSamples by viewModel.geoHeatmapSamples.collectAsStateWithLifecycle()
    val rawRadioLogs by viewModel.rawRadioLogs.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val filteredLogs by viewModel.filteredLogs.collectAsStateWithLifecycle()
    val totalLogsCount by viewModel.totalLogsCount.collectAsStateWithLifecycle()
    val logCategory by viewModel.logFilterCategory.collectAsStateWithLifecycle()
    val logLevel by viewModel.logFilterLevel.collectAsStateWithLifecycle()

    val corePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsUpdated()
    }

    val gpsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        viewModel.onPermissionsUpdated()
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            viewModel.refreshTowerGpsDistance()
        }
    }

    val requestCorePermissions = {
        val perms = buildList {
            add(Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        corePermissionsLauncher.launch(perms)
    }

    val requestGpsPermissions = {
        gpsPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    LaunchedEffect(telemetry.permissions.hasNotifications, telemetry.realtimeNotificationEnabled) {
        viewModel.startForegroundMonitorServiceIfPermitted()
    }

    if (telemetry.privilegeState.showRootConfirmationDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissRootDialog,
            title = { Text("Acesso Root Detectado") },
            text = {
                Text(
                    "O sistema detectou acesso Root disponível neste aparelho. Deseja autorizar o SinalPro a ativar a alteração automática entre 3G e 4G em segundo plano?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::requestRootPermission,
                    modifier = Modifier.testTag("confirm_root_dialog_button")
                ) {
                    Text("Autorizar Root")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissRootDialog,
                    modifier = Modifier.testTag("dismiss_root_dialog_button")
                ) {
                    Text("Agora não")
                }
            }
        )
    }

    // BackHandler returns to Dashboard from secondary tabs
    BackHandler(enabled = selectedTab != AppTab.DASHBOARD) {
        viewModel.selectTab(AppTab.DASHBOARD)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedWidth = maxWidth >= 840.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Text(
                                text = "SinalPro",
                                style = MaterialTheme.typography.titleLarge
                            )
                        },
                        actions = {
                            val priv = telemetry.privilegeState
                            val isPrivOn = priv.activeBackend != PrivilegeBackend.NONE
                            val ledLabel = when (priv.activeBackend) {
                                PrivilegeBackend.SHIZUKU -> "SHIZUKU"
                                PrivilegeBackend.ROOT -> "ROOT"
                                PrivilegeBackend.NONE -> "SHIZUKU/ROOT"
                            }
                            PrivilegeLedBadge(
                                isOn = isPrivOn,
                                label = ledLabel,
                                modifier = Modifier.padding(end = 12.dp)
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground
                        )
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Algumas funções deste app não necessitam ter o shizuku ativado ou ter o acesso root liberado para funcionarem.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = viewModel::closeAppCompletely,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = SignalCritical
                                ),
                                border = BorderStroke(1.dp, SignalCritical.copy(alpha = 0.7f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("header_close_app_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PowerSettingsNew,
                                    contentDescription = "Fechar aplicativo por completo",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Fechar App",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!isExpandedWidth) {
                    NavigationBar {
                        AppTab.entries.forEach { tab ->
                            val isSelected = selectedTab == tab
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = {
                                    viewModel.selectTab(tab)
                                    if (tab == AppTab.TOWER_MAP && telemetry.permissions.hasFineLocation) {
                                        viewModel.refreshTowerGpsDistance()
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, isSelected),
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpandedWidth) {
                    NavigationRail {
                        AppTab.entries.forEach { tab ->
                            val isSelected = selectedTab == tab
                            NavigationRailItem(
                                selected = isSelected,
                                onClick = {
                                    viewModel.selectTab(tab)
                                    if (tab == AppTab.TOWER_MAP && telemetry.permissions.hasFineLocation) {
                                        viewModel.refreshTowerGpsDistance()
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, isSelected),
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                when (selectedTab) {
                    AppTab.DASHBOARD -> {
                        DashboardScreen(
                            state = telemetry,
                            onRequestCorePermissions = requestCorePermissions,
                            onSelectPreferredMode = viewModel::setPreferredMode,
                            onOpenMobileNetworkSettings = {
                                runCatching {
                                    context.startActivity(viewModel.buildMobileNetworkSettingsIntent())
                                }
                            },
                            onTriggerReconnect = viewModel::triggerReconnect,
                            onRunManualCheck = viewModel::runManualCheck,
                            onToggleAutoReconnect = viewModel::setAutoReconnect,
                            onToggleRealtimeNotifications = viewModel::setRealtimeNotification,
                            onDismissAlert = viewModel::dismissAlert,
                            onOpenTowerMap = {
                                viewModel.selectTab(AppTab.TOWER_MAP)
                                if (telemetry.permissions.hasFineLocation) {
                                    viewModel.refreshTowerGpsDistance()
                                } else {
                                    requestGpsPermissions()
                                }
                            },
                            onRequestShizukuPermission = viewModel::requestShizukuPermission,
                            onRequestRootPermission = viewModel::requestRootPermission,
                            onToggleBackgroundSwitching = viewModel::setBackgroundSwitchingEnabled,
                            onRecheckPrivileges = viewModel::recheckPrivileges,
                            onRunSpeedTest = viewModel::runCellularSpeedTest,
                            onSelectLteBandLock = viewModel::selectLteBandLock,
                            onRestartRadioModem = viewModel::restartRadioModem,
                            onCloseApp = viewModel::closeAppCompletely,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppTab.LOGS -> {
                        DiagnosticLogsScreen(
                            logs = filteredLogs,
                            totalLogsCount = totalLogsCount,
                            selectedCategory = logCategory,
                            selectedLevel = logLevel,
                            rawRadioLogs = rawRadioLogs,
                            privilegeState = telemetry.privilegeState,
                            onSelectCategory = viewModel::setLogCategoryFilter,
                            onSelectLevel = viewModel::setLogLevelFilter,
                            onShareLogs = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Relatório de Diagnóstico SinalPro")
                                    putExtra(Intent.EXTRA_TEXT, viewModel.buildLogsShareText())
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Compartilhar Logs"))
                            },
                            onClearLogs = viewModel::clearLogs,
                            onRefreshRawRadioLogs = viewModel::refreshRawRadioLogs,
                            onRequestShizukuPermission = viewModel::requestShizukuPermission,
                            onRequestRootPermission = viewModel::requestRootPermission,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppTab.TOWER_MAP -> {
                        TowerMapScreen(
                            telemetry = telemetry,
                            mapState = towerMapState,
                            geoHeatmapSamples = geoHeatmapSamples,
                            onRequestGpsPermission = requestGpsPermissions,
                            onRefreshGpsLocation = viewModel::refreshTowerGpsDistance,
                            onOpenExternalMap = { lat, lon, label ->
                                runCatching {
                                    context.startActivity(viewModel.buildExternalMapIntent(lat, lon, label))
                                }
                            },
                            onClearHeatmap = viewModel::clearHeatmapSamples,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.DASHBOARD -> if (selected) Icons.Filled.CellTower else Icons.Outlined.CellTower
    AppTab.LOGS -> if (selected) Icons.Filled.Terminal else Icons.Outlined.Terminal
    AppTab.TOWER_MAP -> if (selected) Icons.Filled.Map else Icons.Outlined.Map
}
