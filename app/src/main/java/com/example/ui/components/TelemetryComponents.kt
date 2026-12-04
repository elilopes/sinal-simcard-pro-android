package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.NetworkHealthStatus
import com.example.model.OnScreenAlert
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.SignalCritical
import com.example.ui.theme.SignalHealthy
import com.example.ui.theme.SignalWarning

@Composable
fun SignalArcGauge(
    dbm: Int?,
    signalLevel: Int,
    healthStatus: NetworkHealthStatus,
    qualityLabel: String,
    isReconnecting: Boolean,
    modifier: Modifier = Modifier
) {
    val targetFraction = if (dbm == null) {
        0.08f
    } else {
        ((dbm.coerceIn(-130, -50) + 130) / 80f).coerceIn(0.05f, 1f)
    }

    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "signalArc"
    )

    val pulseTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val statusColor = when (healthStatus) {
        NetworkHealthStatus.STABLE -> SignalHealthy
        NetworkHealthStatus.UNSTABLE -> SignalWarning
        NetworkHealthStatus.UNAVAILABLE -> SignalCritical
    }

    val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)

    Box(
        modifier = modifier.size(164.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val strokeWidth = 14.dp.toPx()
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)

            // Background arc
            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            // Active telemetry arc
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        statusColor.copy(alpha = 0.7f),
                        statusColor,
                        statusColor
                    )
                ),
                startAngle = 135f,
                sweepAngle = 270f * animatedFraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round
                )
            )

            // Subtle pulse ring when reconnecting or unstable
            if (isReconnecting || healthStatus != NetworkHealthStatus.STABLE) {
                drawArc(
                    color = statusColor.copy(alpha = pulseAlpha * 0.25f),
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(strokeWidth * 0.1f, strokeWidth * 0.1f),
                    size = Size(size.width - strokeWidth * 0.2f, size.height - strokeWidth * 0.2f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = dbm?.let { "$it" } ?: "--",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "dBm • Nível $signalLevel/4",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = qualityLabel.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = statusColor
            )
        }
    }
}

@Composable
fun SignalSparklineChart(
    samplesDbm: List<Int>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Histórico de Potência RF (últimas ${samplesDbm.size.coerceAtLeast(1)} leituras)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val minMaxText = if (samplesDbm.isNotEmpty()) {
                "${samplesDbm.min()} / ${samplesDbm.max()} dBm"
            } else {
                "Aguardando..."
            }
            Text(
                text = minMaxText,
                style = MaterialTheme.typography.labelSmall,
                color = accentColor
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
        ) {
            val w = size.width
            val h = size.height

            // Horizontal reference lines (-70, -95, -120 dBm)
            listOf(0.2f, 0.5f, 0.8f).forEach { frac ->
                drawLine(
                    color = gridColor,
                    start = Offset(0f, h * frac),
                    end = Offset(w, h * frac),
                    strokeWidth = 1.dp.toPx()
                )
            }

            if (samplesDbm.size < 2) {
                val y = h * 0.5f
                drawLine(
                    color = accentColor.copy(alpha = 0.5f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 2.dp.toPx()
                )
                return@Canvas
            }

            val points = samplesDbm.mapIndexed { idx, value ->
                val x = (idx.toFloat() / (samplesDbm.size - 1).coerceAtLeast(1)) * w
                val norm = ((value.coerceIn(-130, -50) + 130) / 80f).coerceIn(0.02f, 0.98f)
                val y = h - (norm * h)
                Offset(x, y)
            }

            val linePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) {
                    lineTo(points[i].x, points[i].y)
                }
            }

            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(points.last().x, h)
                lineTo(points.first().x, h)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.30f),
                        accentColor.copy(alpha = 0.02f)
                    )
                )
            )
            drawPath(
                path = linePath,
                color = accentColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            val last = points.last()
            drawCircle(
                color = accentColor,
                radius = 4.dp.toPx(),
                center = last
            )
        }
    }
}

@Composable
fun OnScreenAlertBanner(
    alert: OnScreenAlert?,
    isReconnecting: Boolean,
    onReconnect: () -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onDismiss: () -> Unit,
    onCloseApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = alert != null,
        enter = fadeIn(tween(220)) + expandVertically(),
        exit = fadeOut(tween(180)) + shrinkVertically(),
        modifier = modifier
    ) {
        if (alert != null) {
            val containerColor = if (alert.isCritical) {
                SignalCritical.copy(alpha = 0.16f)
            } else {
                SignalWarning.copy(alpha = 0.16f)
            }
            val borderColor = if (alert.isCritical) SignalCritical else SignalWarning

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("on_screen_alert_banner"),
                colors = CardDefaults.cardColors(containerColor = containerColor),
                border = BorderStroke(1.5.dp, borderColor),
                shape = MaterialTheme.shapes.medium
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Alerta de rede",
                            tint = borderColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = alert.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("dismiss_alert_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Fechar alerta",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text(
                        text = alert.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (alert.canAutoReconnect) {
                            FilledTonalButton(
                                onClick = onReconnect,
                                enabled = !isReconnecting,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = borderColor.copy(alpha = 0.25f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("alert_reconnect_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isReconnecting) "Reconectando..." else "Reconectar")
                            }
                        }

                        if (alert.needsNetworkSettings) {
                            OutlinedButton(
                                onClick = onOpenNetworkSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("alert_network_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Config. 3G/4G")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onCloseApp,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = SignalCritical
                        ),
                        border = BorderStroke(1.dp, SignalCritical.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("alert_close_app_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PowerSettingsNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Fechar App por Completo")
                    }
                }
            }
        }
    }
}

@Composable
fun PrivilegeLedBadge(
    isOn: Boolean,
    label: String,
    modifier: Modifier = Modifier
) {
    val ledColor = if (isOn) SignalHealthy else SignalCritical
    val statusText = if (isOn) "ON" else "OFF"

    val pulseTransition = rememberInfiniteTransition(label = "ledPulse")
    val glowAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ledGlowAlpha"
    )

    Surface(
        color = ledColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, ledColor.copy(alpha = 0.65f)),
        shape = MaterialTheme.shapes.small,
        modifier = modifier.testTag("privilege_led_badge")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier.size(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    // Outer glowing halo
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ledColor.copy(alpha = if (isOn) glowAlpha else 0.45f),
                                ledColor.copy(alpha = 0f)
                            ),
                            center = center,
                            radius = size.minDimension / 2f
                        ),
                        radius = size.minDimension / 2f,
                        center = center
                    )
                    // Solid LED core
                    drawCircle(
                        color = ledColor,
                        radius = 4.dp.toPx(),
                        center = center
                    )
                    // Specular highlight dot
                    drawCircle(
                        color = Color.White.copy(alpha = 0.7f),
                        radius = 1.3.dp.toPx(),
                        center = Offset(center.x - 1.2.dp.toPx(), center.y - 1.2.dp.toPx())
                    )
                }
            }

            Text(
                text = "$label $statusText",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = ledColor
            )
        }
    }
}

@Composable
fun ShizukuRequirementTag(
    usesShizuku: Boolean,
    modifier: Modifier = Modifier
) {
    val tagColor = if (usesShizuku) SignalWarning else CyanPrimary
    val label = if (usesShizuku) "Usa Shizuku" else "Sem Shizuku"
    val icon = if (usesShizuku) Icons.Default.AdminPanelSettings else Icons.Default.CheckCircle

    Surface(
        color = tagColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tagColor.copy(alpha = 0.55f)),
        shape = MaterialTheme.shapes.small,
        modifier = modifier.testTag(if (usesShizuku) "tag_usa_shizuku" else "tag_sem_shizuku")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tagColor,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = tagColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}


