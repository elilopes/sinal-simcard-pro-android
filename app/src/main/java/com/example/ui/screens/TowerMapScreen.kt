package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.CellTowerInfo
import com.example.model.CellularTelemetryState
import com.example.model.GeoSignalSample
import com.example.model.NetworkGeneration
import com.example.model.NetworkHealthStatus
import com.example.model.TowerMapState
import com.example.ui.components.ShizukuRequirementTag
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.SignalCritical
import com.example.ui.theme.SignalHealthy
import com.example.ui.theme.SignalWarning
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TowerMapScreen(
    telemetry: CellularTelemetryState,
    mapState: TowerMapState,
    geoHeatmapSamples: List<GeoSignalSample>,
    onRequestGpsPermission: () -> Unit,
    onRefreshGpsLocation: () -> Unit,
    onOpenExternalMap: (Double, Double, String) -> Unit,
    onClearHeatmap: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSubTab by remember { mutableIntStateOf(0) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 700.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = "Mapa e Cobertura RF",
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = "Radar de distância da torre ERB e mapa de calor geográfico de sinal 4G/3G.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                PrimaryTabRow(selectedTabIndex = selectedSubTab) {
                    Tab(
                        selected = selectedSubTab == 0,
                        onClick = { selectedSubTab = 0 },
                        text = { Text("Radar da Torre") },
                        modifier = Modifier.testTag("map_subtab_radar")
                    )
                    Tab(
                        selected = selectedSubTab == 1,
                        onClick = { selectedSubTab = 1 },
                        text = { Text("Mapa de Calor (${geoHeatmapSamples.size})") },
                        modifier = Modifier.testTag("map_subtab_heatmap")
                    )
                }
            }

            if (!telemetry.permissions.hasFineLocation) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.GpsFixed,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Permissão Opcional de GPS",
                                    style = MaterialTheme.typography.titleLarge
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "O GPS é opcional e utilizado para medir a sua coordenada, calcular a distância até a torre (ERB) e registrar o mapa de calor de quedas entre 4G e 3G.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = onRequestGpsPermission,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("request_gps_permission_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MyLocation,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Autorizar GPS e Localizar Torre")
                            }
                        }
                    }
                }
            } else if (selectedSubTab == 0) {
                // Interactive Radar & Geo Distance Canvas
                item {
                    TowerRadarMapCanvas(
                        telemetry = telemetry,
                        mapState = mapState
                    )
                }

                // Distance & Coordinates Card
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
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Distância até a Torre",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        ShizukuRequirementTag(usesShizuku = false)
                                    }
                                    val distFormatted = mapState.estimatedDistanceMeters?.let { dist ->
                                        if (dist >= 1000.0) "${"%.2f".format(dist / 1000.0)} km"
                                        else "${dist.roundToInt()} metros"
                                    } ?: "Aguardando GPS..."
                                    Text(
                                        text = distFormatted,
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                Button(
                                    onClick = onRefreshGpsLocation,
                                    enabled = !mapState.isLocating,
                                    modifier = Modifier.testTag("refresh_gps_button")
                                ) {
                                    if (mapState.isLocating) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.MyLocation,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (mapState.isLocating) "Buscando..." else "Atualizar GPS")
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = mapState.distanceMethodLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (mapState.locationError != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    color = SignalWarning.copy(alpha = 0.16f),
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = mapState.locationError,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CoordinateBox(
                                    title = "Seu Aparelho (GPS)",
                                    lat = mapState.userLatitude,
                                    lon = mapState.userLongitude,
                                    extra = mapState.locationAccuracyMeters?.let { "Precisão ±${it.roundToInt()} m" },
                                    modifier = Modifier.weight(1f)
                                )
                                CoordinateBox(
                                    title = "Torre ERB Estimada",
                                    lat = mapState.estimatedTowerLatitude,
                                    lon = mapState.estimatedTowerLongitude,
                                    extra = mapState.bearingDegrees?.let { "Azimute ${it.roundToInt()}°" },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            val tLat = mapState.estimatedTowerLatitude
                            val tLon = mapState.estimatedTowerLongitude
                            if (tLat != null && tLon != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = {
                                        onOpenExternalMap(
                                            tLat,
                                            tLon,
                                            "Torre ${telemetry.carrierName} (${telemetry.generation.shortLabel})"
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("open_external_map_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Abrir Coordenada no Aplicativo de Mapas")
                                }
                            }
                        }
                    }
                }

                // Neighboring towers section
                val allCells = listOfNotNull(telemetry.activeTower) + telemetry.neighboringTowers
                if (allCells.isNotEmpty()) {
                    item {
                        Text(
                            text = "Células Detectadas pelo Modem (${allCells.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    items(allCells) { cell ->
                        CellTowerRowCard(cell = cell)
                    }
                }
            } else {
                // Mapa de Calor Tab
                item {
                    HeatmapSummaryCard(
                        samples = geoHeatmapSamples,
                        isLocating = mapState.isLocating,
                        onMarkPointNow = onRefreshGpsLocation,
                        onClearHeatmap = onClearHeatmap
                    )
                }

                item {
                    SignalHeatmapCanvas(samples = geoHeatmapSamples)
                }

                if (geoHeatmapSamples.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "Nenhum ponto geográfico registrado ainda",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Toque em \"Marcar Ponto\" ou caminhe com o monitoramento ativo para mapear onde o 4G cai para 3G ou perde sinal.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    item {
                        Text(
                            text = "Pontos Registrados no Trajeto (${geoHeatmapSamples.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    items(geoHeatmapSamples.asReversed(), key = { it.id }) { sample ->
                        HeatmapSampleRowCard(sample = sample)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeatmapSummaryCard(
    samples: List<GeoSignalSample>,
    isLocating: Boolean,
    onMarkPointNow: () -> Unit,
    onClearHeatmap: () -> Unit
) {
    val strong4g5g = samples.count {
        (it.generation == NetworkGeneration.G4 || it.generation == NetworkGeneration.G5) &&
            it.healthStatus != NetworkHealthStatus.UNAVAILABLE &&
            (it.dbm == null || it.dbm >= -95)
    }
    val drops3g = samples.count {
        it.generation == NetworkGeneration.G3 || it.generation == NetworkGeneration.G2
    }
    val noSignalCount = samples.count {
        it.generation == NetworkGeneration.NONE || it.healthStatus == NetworkHealthStatus.UNAVAILABLE
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Histórico Geográfico de Sinal",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                ShizukuRequirementTag(usesShizuku = false)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Registra automaticamente coordenadas GPS onde o sinal 4G enfraquece, cai para 3G ou fica sem serviço.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeatmapStatBadge(label = "Total", value = "${samples.size}", color = MaterialTheme.colorScheme.primary)
                HeatmapStatBadge(label = "4G/5G Bom", value = "$strong4g5g", color = SignalHealthy)
                HeatmapStatBadge(label = "Quedas 3G/2G", value = "$drops3g", color = SignalWarning)
                HeatmapStatBadge(label = "Sem Sinal", value = "$noSignalCount", color = SignalCritical)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onMarkPointNow,
                    enabled = !isLocating,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("heatmap_mark_point_button")
                ) {
                    if (isLocating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isLocating) "Marcando..." else "Marcar Ponto")
                }

                OutlinedButton(
                    onClick = onClearHeatmap,
                    enabled = samples.isNotEmpty(),
                    modifier = Modifier.testTag("heatmap_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Limpar histórico geográfico",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Limpar")
                }
            }
        }
    }
}

@Composable
private fun HeatmapStatBadge(label: String, value: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        shape = MaterialTheme.shapes.small
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = color
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SignalHeatmapCanvas(samples: List<GeoSignalSample>) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val surfaceBg = MaterialTheme.colorScheme.surface
    val pathStrokeColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = surfaceBg),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MAPA DE CALOR DO TRAJETO (Arraste / Pinça)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${"%.1f".format(zoom)}x",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            zoom = (zoom * gestureZoom).coerceIn(0.6f, 4.0f)
                            panOffset = Offset(
                                x = (panOffset.x + pan.x).coerceIn(-220f, 220f),
                                y = (panOffset.y + pan.y).coerceIn(-220f, 220f)
                            )
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Background grid
                    val cols = 6
                    val rows = 5
                    for (i in 1 until cols) {
                        val x = size.width * (i.toFloat() / cols)
                        drawLine(
                            color = gridColor,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                    for (j in 1 until rows) {
                        val y = size.height * (j.toFloat() / rows)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    if (samples.isEmpty()) return@Canvas

                    val ordered = samples.sortedBy { it.timestampMillis }
                    val minLat = ordered.minOf { it.latitude }
                    val maxLat = ordered.maxOf { it.latitude }
                    val minLon = ordered.minOf { it.longitude }
                    val maxLon = ordered.maxOf { it.longitude }
                    val midLat = (minLat + maxLat) / 2.0
                    val midLon = (minLon + maxLon) / 2.0
                    val spanLat = max(maxLat - minLat, 0.0008)
                    val spanLon = max(maxLon - minLon, 0.0008)

                    val usableW = size.width * 0.72f * zoom
                    val usableH = size.height * 0.72f * zoom
                    val center = Offset(size.width / 2f, size.height / 2f) + panOffset

                    val points = ordered.map { sample ->
                        val nx = ((sample.longitude - midLon) / spanLon).toFloat()
                        val ny = (-(sample.latitude - midLat) / spanLat).toFloat()
                        sample to Offset(
                            x = center.x + nx * usableW,
                            y = center.y + ny * usableH
                        )
                    }

                    if (points.size > 1) {
                        val path = Path().apply {
                            moveTo(points.first().second.x, points.first().second.y)
                            points.drop(1).forEach { (_, pt) ->
                                lineTo(pt.x, pt.y)
                            }
                        }
                        drawPath(
                            path = path,
                            color = pathStrokeColor,
                            style = Stroke(
                                width = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
                            )
                        )
                    }

                    val heatRadius = (24.dp.toPx() * zoom).coerceIn(18.dp.toPx(), 44.dp.toPx())
                    points.forEachIndexed { idx, (sample, pos) ->
                        val color = sampleHeatColor(sample)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    color.copy(alpha = 0.45f),
                                    color.copy(alpha = 0.14f),
                                    Color.Transparent
                                ),
                                center = pos,
                                radius = heatRadius
                            ),
                            radius = heatRadius,
                            center = pos
                        )
                        drawCircle(
                            color = color,
                            radius = 6.dp.toPx(),
                            center = pos
                        )
                        if (idx == points.lastIndex) {
                            drawCircle(
                                color = Color.White,
                                radius = 9.dp.toPx(),
                                center = pos,
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LegendDot(color = SignalHealthy, label = "4G/5G Bom")
                    LegendDot(color = CyanPrimary, label = "4G Fraco")
                    LegendDot(color = SignalWarning, label = "Queda 3G/2G")
                    LegendDot(color = SignalCritical, label = "Sem Sinal")
                }
            }
        }
    }
}

private fun sampleHeatColor(sample: GeoSignalSample): Color {
    return when {
        sample.generation == NetworkGeneration.NONE || sample.healthStatus == NetworkHealthStatus.UNAVAILABLE -> SignalCritical
        sample.generation == NetworkGeneration.G3 || sample.generation == NetworkGeneration.G2 -> SignalWarning
        sample.healthStatus == NetworkHealthStatus.UNSTABLE || (sample.dbm != null && sample.dbm < -95) -> CyanPrimary
        else -> SignalHealthy
    }
}

@Composable
private fun HeatmapSampleRowCard(sample: GeoSignalSample) {
    val dotColor = sampleHeatColor(sample)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.45f)),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Canvas(modifier = Modifier.size(10.dp)) {
                    drawCircle(color = dotColor)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = buildString {
                            append(sample.generation.shortLabel)
                            if (!sample.bandLabel.isNullOrBlank()) {
                                append(" • ${sample.bandLabel}")
                            }
                            append(" • ${sample.healthStatus.label}")
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${sample.formattedTime} • ${"%.5f".format(sample.latitude)}, ${"%.5f".format(sample.longitude)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = sample.dbm?.let { "$it dBm" } ?: "--",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = dotColor
            )
        }
    }
}

@Composable
private fun TowerRadarMapCanvas(
    telemetry: CellularTelemetryState,
    mapState: TowerMapState
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
    val surfaceBg = MaterialTheme.colorScheme.surface
    val accentCyan = CyanPrimary
    val towerColor = SignalWarning
    val userColor = SignalHealthy

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = surfaceBg),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RADAR TOPOGRÁFICO RF (Arraste / Pinça para Zoom)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${"%.1f".format(zoom)}x",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            zoom = (zoom * gestureZoom).coerceIn(0.6f, 3.0f)
                            panOffset = Offset(
                                x = (panOffset.x + pan.x).coerceIn(-160f, 160f),
                                y = (panOffset.y + pan.y).coerceIn(-160f, 160f)
                            )
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f) + panOffset
                    val maxRadius = (minOf(size.width, size.height) * 0.44f) * zoom

                    // Background radial glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentCyan.copy(alpha = 0.12f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = maxRadius * 1.15f
                        ),
                        radius = maxRadius * 1.15f,
                        center = center
                    )

                    // Crosshair lines
                    drawLine(
                        color = gridColor,
                        start = Offset(center.x - maxRadius, center.y),
                        end = Offset(center.x + maxRadius, center.y),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = gridColor,
                        start = Offset(center.x, center.y - maxRadius),
                        end = Offset(center.x, center.y + maxRadius),
                        strokeWidth = 1.dp.toPx()
                    )

                    // Concentric distance rings
                    listOf(0.33f, 0.66f, 1.0f).forEach { factor ->
                        drawCircle(
                            color = gridColor,
                            radius = maxRadius * factor,
                            center = center,
                            style = Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                            )
                        )
                    }

                    // Plot serving tower
                    val dist = mapState.estimatedDistanceMeters
                    val bearingDeg = mapState.bearingDegrees ?: 45f
                    if (dist != null) {
                        val normDist = ((dist / 3000.0).coerceIn(0.22, 0.92)).toFloat()
                        val towerRadius = maxRadius * normDist
                        val angleRad = Math.toRadians((bearingDeg - 90f).toDouble())
                        val towerPos = Offset(
                            x = center.x + (towerRadius * cos(angleRad)).toFloat(),
                            y = center.y + (towerRadius * sin(angleRad)).toFloat()
                        )

                        // Coverage sector cone from tower toward device
                        val coneStartAngle = (bearingDeg + 90f - 30f)
                        drawArc(
                            color = towerColor.copy(alpha = 0.14f),
                            startAngle = coneStartAngle,
                            sweepAngle = 60f,
                            useCenter = true,
                            topLeft = Offset(towerPos.x - towerRadius * 0.7f, towerPos.y - towerRadius * 0.7f),
                            size = Size(towerRadius * 1.4f, towerRadius * 1.4f)
                        )

                        // Link vector line
                        drawLine(
                            color = accentCyan,
                            start = center,
                            end = towerPos,
                            strokeWidth = 2.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                        )

                        // Tower marker
                        drawCircle(
                            color = towerColor.copy(alpha = 0.25f),
                            radius = 18.dp.toPx(),
                            center = towerPos
                        )
                        drawCircle(
                            color = towerColor,
                            radius = 8.dp.toPx(),
                            center = towerPos
                        )
                    }

                    // Plot neighboring cells lightly
                    telemetry.neighboringTowers.take(5).forEachIndexed { idx, neighbor ->
                        val nAngle = Math.toRadians(((idx * 72 + 25) - 90).toDouble())
                        val nDist = maxRadius * (0.45f + (idx % 3) * 0.18f)
                        val nPos = Offset(
                            x = center.x + (nDist * cos(nAngle)).toFloat(),
                            y = center.y + (nDist * sin(nAngle)).toFloat()
                        )
                        drawCircle(
                            color = accentCyan.copy(alpha = 0.55f),
                            radius = 4.5.dp.toPx(),
                            center = nPos
                        )
                    }

                    // User GPS marker at center
                    drawCircle(
                        color = userColor.copy(alpha = 0.22f),
                        radius = 18.dp.toPx(),
                        center = center
                    )
                    drawCircle(
                        color = userColor,
                        radius = 7.dp.toPx(),
                        center = center
                    )
                }

                // Legend overlay
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LegendDot(color = userColor, label = "Seu Aparelho")
                    LegendDot(color = towerColor, label = "Torre ERB Ativa")
                    LegendDot(color = accentCyan, label = "Vizinhas")
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.size(8.dp)) {
            drawCircle(color = color)
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CoordinateBox(
    title: String,
    lat: Double?,
    lon: Double?,
    extra: String?,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (lat != null && lon != null) "${"%.5f".format(lat)},\n${"%.5f".format(lon)}" else "--",
                style = MaterialTheme.typography.labelMedium
            )
            if (extra != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = extra,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CellTowerRowCard(cell: CellTowerInfo) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (cell.isRegistered) SignalHealthy.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        ),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.CellTower,
                    contentDescription = null,
                    tint = if (cell.isRegistered) SignalHealthy else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = buildString {
                            append("${cell.generation.shortLabel} • PCI ${cell.pciOrPsc} • ID ${cell.cellId}")
                            if (!cell.bandName.isNullOrBlank()) {
                                append(" • ${cell.bandName}")
                            }
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = buildString {
                            append(if (cell.isRegistered) "Torre Conectada" else "Célula Vizinha")
                            append(" • TAC/LAC ${cell.lacOrTac}")
                            if (cell.frequencyMhz != null) {
                                append(" • ${cell.frequencyMhz} MHz")
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${cell.dbm} dBm",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (cell.isRegistered) SignalHealthy else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = cell.estimatedDistanceMeters?.let {
                        if (it >= 1000) "${"%.1f".format(it / 1000.0)} km" else "${it.toInt()} m"
                    } ?: "--",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
