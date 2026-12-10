package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.probe.PingSample
import com.example.model.NetworkConditionConfig
import com.example.model.ThroughputSample
import com.example.model.VpnTelemetryState
import com.example.ui.theme.AmberJitter
import com.example.ui.theme.CrimsonLoss
import com.example.ui.theme.EmeraldLink
import com.example.ui.theme.SignalCyan
import kotlin.math.max

@Composable
fun NetworkMonitorDashboard(
    telemetry: VpnTelemetryState,
    config: NetworkConditionConfig,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("network_monitor_dashboard"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = if (telemetry.isRunning) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MonitorHeart,
                        contentDescription = "实时网络状态监控",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "实时网络状态监控面板",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = if (telemetry.isRunning) {
                        EmeraldLink.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (telemetry.isRunning) EmeraldLink
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                        )
                        Text(
                            text = if (telemetry.isRunning) "实时采样 1Hz" else "待机预览",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (telemetry.isRunning) EmeraldLink else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Chart 1: Upload & Download Speed Line Chart
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "上传 / 下载速率曲线 (Kbps)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SpeedLegendPill(
                            icon = Icons.Rounded.ArrowDownward,
                            label = "↓ ${formatKbps(telemetry.downlinkBytesPerSec * 8f / 1000f)}",
                            color = SignalCyan,
                        )
                        SpeedLegendPill(
                            icon = Icons.Rounded.ArrowUpward,
                            label = "↑ ${formatKbps(telemetry.uplinkBytesPerSec * 8f / 1000f)}",
                            color = EmeraldLink,
                        )
                    }
                }

                DualLineSpeedChart(
                    samples = telemetry.throughputHistory,
                    isRunning = telemetry.isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                            RoundedCornerShape(14.dp),
                        )
                        .padding(10.dp),
                )
            }

            // Chart 2: Latency Fluctuation & Packet Loss Curve
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "延迟波动 (ms) 与丢包率 (%)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LegendDotPill(
                            label = "RTT ${if (telemetry.isRunning) telemetry.effectiveLatencyMs else config.estimatedRttMs}ms",
                            color = AmberJitter,
                        )
                        LegendDotPill(
                            label = "丢包 ${String.format("%.1f", telemetry.currentLossPercent)}%",
                            color = CrimsonLoss,
                        )
                    }
                }

                LatencyAndLossChart(
                    samples = telemetry.throughputHistory,
                    baselineRttMs = config.estimatedRttMs,
                    isRunning = telemetry.isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                            RoundedCornerShape(14.dp),
                        )
                        .padding(10.dp),
                )
            }

            // Packet Loss & Traffic Statistics Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TelemetryStatTile(
                    label = "转发数据包",
                    value = "${telemetry.packetsForwarded}",
                    accent = SignalCyan,
                    modifier = Modifier.weight(1f),
                )
                TelemetryStatTile(
                    label = "丢弃数据包",
                    value = "${telemetry.packetsDropped}",
                    accent = CrimsonLoss,
                    modifier = Modifier.weight(1f),
                )
                TelemetryStatTile(
                    label = "累计流量",
                    value = formatBytes(telemetry.totalDownlinkBytes + telemetry.totalUplinkBytes),
                    accent = EmeraldLink,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DualLineSpeedChart(
    samples: List<ThroughputSample>,
    isRunning: Boolean,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(modifier = modifier) {
        val peakKbps = max(
            100f,
            samples.maxOfOrNull { max(it.downlinkKbps, it.uplinkKbps) } ?: 100f,
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

            // Draw horizontal gridlines
            for (i in 1..3) {
                val y = h * (i / 4f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1f,
                    pathEffect = dashEffect,
                )
            }

            if (samples.size >= 2) {
                drawSmoothSeries(
                    values = samples.map { it.downlinkKbps },
                    maxValue = peakKbps,
                    lineColor = SignalCyan,
                    fillBrush = Brush.verticalGradient(
                        listOf(SignalCyan.copy(alpha = 0.28f), SignalCyan.copy(alpha = 0.02f)),
                    ),
                )
                drawSmoothSeries(
                    values = samples.map { it.uplinkKbps },
                    maxValue = peakKbps,
                    lineColor = EmeraldLink,
                    fillBrush = Brush.verticalGradient(
                        listOf(EmeraldLink.copy(alpha = 0.20f), EmeraldLink.copy(alpha = 0.01f)),
                    ),
                )
            } else {
                // Idle baseline line
                drawLine(
                    color = SignalCyan.copy(alpha = 0.35f),
                    start = Offset(0f, h * 0.85f),
                    end = Offset(w, h * 0.85f),
                    strokeWidth = 2.dp.toPx(),
                )
            }
        }

        Text(
            text = "峰值 ${formatKbps(peakKbps)}",
            style = MaterialTheme.typography.labelSmall,
            color = labelColor,
            modifier = Modifier.align(Alignment.TopEnd),
        )

        if (!isRunning && samples.isEmpty()) {
            Text(
                text = "启动弱网后实时绘制上传 / 下载速率波形",
                style = MaterialTheme.typography.labelSmall,
                color = labelColor.copy(alpha = 0.8f),
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

@Composable
private fun LatencyAndLossChart(
    samples: List<ThroughputSample>,
    baselineRttMs: Int,
    isRunning: Boolean,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(modifier = modifier) {
        val peakLatency = max(
            150f,
            max(
                baselineRttMs.toFloat() * 1.3f,
                samples.maxOfOrNull { it.latencyMs.toFloat() } ?: 150f,
            ),
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

            for (i in 1..2) {
                val y = h * (i / 3f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1f,
                    pathEffect = dashEffect,
                )
            }

            if (samples.size >= 2) {
                // Draw packet loss vertical bars behind latency line
                val count = samples.size
                val barWidth = (w / count.toFloat()) * 0.45f
                samples.forEachIndexed { idx, s ->
                    if (s.lossPercent > 0f) {
                        val xCenter = (idx.toFloat() / (count - 1).coerceAtLeast(1)) * w
                        val barH = ((s.lossPercent / 100f).coerceIn(0f, 1f)) * h * 0.9f
                        drawRect(
                            color = CrimsonLoss.copy(alpha = 0.45f),
                            topLeft = Offset((xCenter - barWidth / 2f).coerceAtLeast(0f), h - barH),
                            size = androidx.compose.ui.geometry.Size(barWidth, barH),
                        )
                    }
                }

                // Draw latency fluctuation line
                drawSmoothSeries(
                    values = samples.map { it.latencyMs.toFloat() },
                    maxValue = peakLatency,
                    lineColor = AmberJitter,
                    fillBrush = Brush.verticalGradient(
                        listOf(AmberJitter.copy(alpha = 0.25f), AmberJitter.copy(alpha = 0.02f)),
                    ),
                )
            } else {
                val baseY = h - ((baselineRttMs.toFloat() / peakLatency).coerceIn(0.05f, 0.9f)) * h
                drawLine(
                    color = AmberJitter.copy(alpha = 0.4f),
                    start = Offset(0f, baseY),
                    end = Offset(w, baseY),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = dashEffect,
                )
            }
        }

        Text(
            text = "上限 ${peakLatency.toInt()}ms",
            style = MaterialTheme.typography.labelSmall,
            color = labelColor,
            modifier = Modifier.align(Alignment.TopEnd),
        )

        if (!isRunning && samples.isEmpty()) {
            Text(
                text = "当前设定基准 RTT ${baselineRttMs}ms · 运行中展示抖动与丢包柱状分布",
                style = MaterialTheme.typography.labelSmall,
                color = labelColor.copy(alpha = 0.8f),
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSmoothSeries(
    values: List<Float>,
    maxValue: Float,
    lineColor: Color,
    fillBrush: Brush,
) {
    if (values.size < 2 || maxValue <= 0f) return
    val w = size.width
    val h = size.height
    val stepX = w / (values.size - 1).toFloat()

    val points = values.mapIndexed { index, v ->
        val norm = (v / maxValue).coerceIn(0f, 1f)
        val x = index * stepX
        val y = h - (norm * h * 0.88f) - h * 0.06f
        Offset(x, y)
    }

    val linePath = Path().apply {
        moveTo(points.first().x, points.first().y)
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val cur = points[i]
            val midX = (prev.x + cur.x) / 2f
            cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
        }
    }

    val fillPath = Path().apply {
        addPath(linePath)
        lineTo(points.last().x, h)
        lineTo(points.first().x, h)
        close()
    }

    drawPath(path = fillPath, brush = fillBrush)
    drawPath(
        path = linePath,
        color = lineColor,
        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )

    // Highlight latest point
    val lastPt = points.last()
    drawCircle(color = lineColor, radius = 3.5.dp.toPx(), center = lastPt)
}

@Composable
fun PingRttChart(
    samples: List<PingSample>,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                RoundedCornerShape(14.dp),
            )
            .padding(12.dp),
    ) {
        val maxRtt = max(100, samples.mapNotNull { it.rttMs }.maxOrNull() ?: 100)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

            for (i in 1..2) {
                val y = h * (i / 3f)
                drawLine(gridColor, Offset(0f, y), Offset(w, y), 1f, pathEffect = dashEffect)
            }

            if (samples.isNotEmpty()) {
                val slotCount = max(10, samples.size)
                val slotWidth = w / slotCount.toFloat()
                val barWidth = slotWidth * 0.56f

                samples.forEachIndexed { index, sample ->
                    val x = index * slotWidth + (slotWidth - barWidth) / 2f
                    if (sample.success && sample.rttMs != null) {
                        val barH = ((sample.rttMs.toFloat() / maxRtt.toFloat()).coerceIn(0.08f, 1f)) * (h * 0.85f)
                        val barColor = when {
                            sample.rttMs > 600 -> CrimsonLoss
                            sample.rttMs > 200 -> AmberJitter
                            else -> SignalCyan
                        }
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(x, h - barH),
                            size = androidx.compose.ui.geometry.Size(barWidth, barH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                        )
                    } else {
                        drawRoundRect(
                            color = CrimsonLoss.copy(alpha = 0.4f),
                            topLeft = Offset(x, h * 0.15f),
                            size = androidx.compose.ui.geometry.Size(barWidth, h * 0.85f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                        )
                    }
                }
            }
        }

        if (samples.isEmpty()) {
            Text(
                text = "点击「TCP Ping 测速」绘制 10 次往返延迟柱状图",
                style = MaterialTheme.typography.labelSmall,
                color = labelColor,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            Text(
                text = "峰值 ${maxRtt}ms",
                style = MaterialTheme.typography.labelSmall,
                color = labelColor,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }
}

@Composable
private fun SpeedLegendPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    color: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
private fun LegendDotPill(
    label: String,
    color: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
private fun TelemetryStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = accent,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

fun formatKbps(kbps: Float): String {
    return when {
        kbps <= 0.1f -> "0 Kbps"
        kbps < 1000f -> "${kbps.toInt()} Kbps"
        else -> String.format("%.1f Mbps", kbps / 1000f)
    }
}

fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024L -> "${bytes} B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format("%.1f MB", bytes / (1024f * 1024f))
    }
}
