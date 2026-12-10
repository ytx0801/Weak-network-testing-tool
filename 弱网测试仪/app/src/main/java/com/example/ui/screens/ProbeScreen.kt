package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.probe.HttpTimingResult
import com.example.data.probe.PingBatchResult
import com.example.model.PacketFlowEntry
import com.example.model.VpnTelemetryState
import com.example.ui.ProbeUiState
import com.example.ui.components.PingRttChart
import com.example.ui.components.formatBytes
import com.example.ui.components.formatKbps
import com.example.ui.theme.AmberJitter
import com.example.ui.theme.CrimsonLoss
import com.example.ui.theme.EmeraldLink
import com.example.ui.theme.SignalCyan
import kotlin.math.max

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProbeScreen(
    probeState: ProbeUiState,
    telemetry: VpnTelemetryState,
    onTargetChange: (String) -> Unit,
    onRunPing: () -> Unit,
    onRunHttp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val quickTargets = listOf(
        "https://www.baidu.com",
        "https://httpbin.org/get",
        "1.1.1.1:443",
        "8.8.8.8:53",
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Target & Action Card
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Radar,
                                contentDescription = "网络诊断探针",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column {
                                Text(
                                    text = "弱网诊断探针",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = if (telemetry.isRunning) {
                                        "当前探针请求将经过「${telemetry.activeProfileName}」弱网隧道"
                                    } else {
                                        "当前未开启弱网，可用于测量基准直连延迟"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (telemetry.isRunning) SignalCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        OutlinedTextField(
                            value = probeState.targetInput,
                            onValueChange = onTargetChange,
                            label = { Text("测试目标 (URL / Host:Port)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("probe_target_input"),
                        )

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            quickTargets.forEach { target ->
                                AssistChip(
                                    onClick = { onTargetChange(target) },
                                    label = { Text(target, style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onRunPing,
                                enabled = !probeState.isRunningPing,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("run_ping_button"),
                            ) {
                                if (probeState.isRunningPing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.NetworkCheck,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("TCP Ping 测速")
                            }

                            FilledTonalButton(
                                onClick = onRunHttp,
                                enabled = !probeState.isRunningHttp,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("run_http_button"),
                            ) {
                                if (probeState.isRunningHttp) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Http,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("HTTP 耗时分析")
                            }
                        }

                        probeState.statusNote?.let { note ->
                            Text(
                                text = note,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            // 2. TCP Ping Results & Chart
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "TCP 往返延迟分布 (10次采样)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        PingRttChart(
                            samples = probeState.livePingSamples,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp),
                        )
                        probeState.pingResult?.let { ping ->
                            PingSummaryRow(ping)
                        }
                    }
                }
            }

            // 3. HTTP Waterfall Timing Breakdown
            probeState.httpResult?.let { http ->
                item {
                    HttpTimingCard(http)
                }
            }

            // 4. Live Conditioned Packet Stream
            item {
                Text(
                    text = "实时数据包调理明细 (最近 ${telemetry.recentFlows.size} 条)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (telemetry.recentFlows.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "启动弱网隧道并产生网络请求后，此处将实时展示每条 TCP/UDP 报文注入的延迟与丢包状态",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(telemetry.recentFlows.asReversed().take(25), key = { it.id }) { flow ->
                    PacketFlowRow(flow)
                }
            }
        }
    }
}

@Composable
private fun PingSummaryRow(ping: PingBatchResult) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MiniStatBox("平均 RTT", "${ping.avgRttMs} ms", SignalCyan, Modifier.weight(1f))
        MiniStatBox("最小/最大", "${ping.minRttMs}/${ping.maxRttMs}", EmeraldLink, Modifier.weight(1f))
        MiniStatBox("实测抖动", "${ping.jitterMs} ms", AmberJitter, Modifier.weight(1f))
        MiniStatBox("丢包率", "${ping.lossPercent.toInt()}%", CrimsonLoss, Modifier.weight(1f))
    }
}

@Composable
private fun HttpTimingCard(http: HttpTimingResult) {
    val total = max(1L, http.totalMs)
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "HTTP 请求阶段耗时拆解",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (http.error == null) EmeraldLink.copy(alpha = 0.16f) else CrimsonLoss.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = if (http.error == null) "HTTP ${http.statusCode} · ${http.totalMs}ms" else "请求失败",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (http.error == null) EmeraldLink else CrimsonLoss,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            if (http.error != null) {
                Text(
                    text = http.error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CrimsonLoss,
                )
            } else {
                TimingBarRow("DNS 解析", http.dnsMs, total, SignalCyan)
                TimingBarRow("TCP 建连", http.tcpConnectMs, total, EmeraldLink)
                TimingBarRow("TLS 握手", http.tlsMs, total, AmberJitter)
                TimingBarRow("TTFB 首包", http.ttfbMs, total, MaterialTheme.colorScheme.primary)
                TimingBarRow("报文下载", http.downloadMs, total, EmeraldLink)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "载荷大小：${formatBytes(http.bytesRead)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "吞吐速率：${formatKbps(http.throughputKbps)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = SignalCyan,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimingBarRow(
    label: String,
    durationMs: Long,
    totalMs: Long,
    color: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(text = "${durationMs} ms", style = MaterialTheme.typography.labelMedium, color = color)
        }
        LinearProgressIndicator(
            progress = { (durationMs.toFloat() / totalMs.toFloat()).coerceIn(0.02f, 1f) },
            color = color,
            trackColor = color.copy(alpha = 0.15f),
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp)),
        )
    }
}

@Composable
private fun PacketFlowRow(flow: PacketFlowEntry) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (flow.dropped) CrimsonLoss.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (flow.direction == "UP") EmeraldLink.copy(alpha = 0.15f) else SignalCyan.copy(alpha = 0.15f),
                ) {
                    Text(
                        text = "${flow.protocol} ${flow.direction}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (flow.direction == "UP") EmeraldLink else SignalCyan,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
                Text(
                    text = flow.endpoint,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${flow.sizeBytes}B",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (flow.dropped) CrimsonLoss.copy(alpha = 0.18f) else AmberJitter.copy(alpha = 0.15f),
                ) {
                    Text(
                        text = if (flow.dropped) "已丢弃" else "+${flow.injectedDelayMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (flow.dropped) CrimsonLoss else AmberJitter,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniStatBox(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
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
                color = color,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
