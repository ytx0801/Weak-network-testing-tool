package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.NetworkProfileEntity
import com.example.model.NetworkConditionConfig
import com.example.model.VpnTelemetryState
import com.example.ui.components.ConditionSliderRow
import com.example.ui.components.NetworkMonitorDashboard
import com.example.ui.components.SavePresetDialog
import com.example.ui.components.formatBandwidthLabel
import com.example.ui.theme.AmberJitter
import com.example.ui.theme.CrimsonLoss
import com.example.ui.theme.EmeraldLink
import com.example.ui.theme.SignalCyan
import kotlin.math.roundToInt

@Composable
fun ConsoleScreen(
    config: NetworkConditionConfig,
    telemetry: VpnTelemetryState,
    profiles: List<NetworkProfileEntity>,
    isCustomModified: Boolean,
    onToggleVpn: () -> Unit,
    onSelectPreset: (NetworkProfileEntity) -> Unit,
    onUpdateCondition: ((NetworkConditionConfig) -> NetworkConditionConfig) -> Unit,
    onResetParameters: () -> Unit,
    onSaveAsPreset: (name: String, description: String, category: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSaveDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Hero VPN Control & Active Profile Banner
            item {
                HeroStatusCard(
                    config = config,
                    telemetry = telemetry,
                    onToggleVpn = onToggleVpn,
                )
            }

            // 2. Quick Scenario Preset Strip (Hot-Swappable!)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "快速切换弱网场景",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (telemetry.isRunning) "支持运行中热切换" else "点击即应用",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(profiles, key = { it.id }) { preset ->
                            val selected = !isCustomModified && config.profileId == preset.id
                            QuickPresetChip(
                                preset = preset,
                                selected = selected,
                                onClick = { onSelectPreset(preset) },
                            )
                        }
                    }
                }
            }

            // 3. Real-Time Network Status Monitoring Dashboard (Line Charts + Loss Stats)
            item {
                NetworkMonitorDashboard(
                    telemetry = telemetry,
                    config = config,
                )
            }

            // 4. Custom Latency / Jitter / Packet Loss / Bandwidth Slider Card
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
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
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = "自定义参数调节",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Column {
                                    Text(
                                        text = "自定义弱网参数调节",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "滑动条实时生效，支持保存为常用预设",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        ConditionSliderRow(
                            title = "下行延迟",
                            subtitle = "服务端响应包到达延迟",
                            valueText = "${config.downlinkDelayMs} ms",
                            value = config.downlinkDelayMs.toFloat(),
                            valueRange = 0f..5000f,
                            stepSize = 25f,
                            accentColor = SignalCyan,
                            testTag = "slider_downlink_delay",
                            onValueChange = { newVal ->
                                onUpdateCondition { it.copy(downlinkDelayMs = newVal.roundToInt()) }
                            },
                        )

                        ConditionSliderRow(
                            title = "上行延迟",
                            subtitle = "客户端请求发出延迟",
                            valueText = "${config.uplinkDelayMs} ms",
                            value = config.uplinkDelayMs.toFloat(),
                            valueRange = 0f..5000f,
                            stepSize = 25f,
                            accentColor = EmeraldLink,
                            testTag = "slider_uplink_delay",
                            onValueChange = { newVal ->
                                onUpdateCondition { it.copy(uplinkDelayMs = newVal.roundToInt()) }
                            },
                        )

                        ConditionSliderRow(
                            title = "网络抖动 (Jitter)",
                            subtitle = "上下行延迟随机波动幅度",
                            valueText = "±${config.jitterMs} ms",
                            value = config.jitterMs.toFloat(),
                            valueRange = 0f..2000f,
                            stepSize = 10f,
                            accentColor = AmberJitter,
                            testTag = "slider_jitter",
                            onValueChange = { newVal ->
                                onUpdateCondition { it.copy(jitterMs = newVal.roundToInt()) }
                            },
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        ConditionSliderRow(
                            title = "下行丢包率",
                            subtitle = "随机丢弃下行数据包比例",
                            valueText = "${config.downlinkLossPercent.roundToInt()}%",
                            value = config.downlinkLossPercent,
                            valueRange = 0f..100f,
                            stepSize = 1f,
                            accentColor = CrimsonLoss,
                            testTag = "slider_downlink_loss",
                            onValueChange = { newVal ->
                                onUpdateCondition {
                                    it.copy(downlinkLossPercent = newVal.roundToInt().toFloat())
                                }
                            },
                        )

                        ConditionSliderRow(
                            title = "上行丢包率",
                            subtitle = "随机丢弃上行数据包比例",
                            valueText = "${config.uplinkLossPercent.roundToInt()}%",
                            value = config.uplinkLossPercent,
                            valueRange = 0f..100f,
                            stepSize = 1f,
                            accentColor = CrimsonLoss,
                            testTag = "slider_uplink_loss",
                            onValueChange = { newVal ->
                                onUpdateCondition {
                                    it.copy(uplinkLossPercent = newVal.roundToInt().toFloat())
                                }
                            },
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        ConditionSliderRow(
                            title = "下行带宽限速",
                            subtitle = "令牌桶流量整形 (0 为不限速)",
                            valueText = formatBandwidthLabel(config.downlinkBandwidthKbps),
                            value = config.downlinkBandwidthKbps.toFloat(),
                            valueRange = 0f..10240f,
                            stepSize = 64f,
                            accentColor = SignalCyan,
                            testTag = "slider_downlink_bw",
                            onValueChange = { newVal ->
                                val raw = newVal.roundToInt()
                                onUpdateCondition {
                                    it.copy(downlinkBandwidthKbps = if (raw < 16) 0 else raw)
                                }
                            },
                        )

                        ConditionSliderRow(
                            title = "上行带宽限速",
                            subtitle = "令牌桶流量整形 (0 为不限速)",
                            valueText = formatBandwidthLabel(config.uplinkBandwidthKbps),
                            value = config.uplinkBandwidthKbps.toFloat(),
                            valueRange = 0f..10240f,
                            stepSize = 64f,
                            accentColor = EmeraldLink,
                            testTag = "slider_uplink_bw",
                            onValueChange = { newVal ->
                                val raw = newVal.roundToInt()
                                onUpdateCondition {
                                    it.copy(uplinkBandwidthKbps = if (raw < 16) 0 else raw)
                                }
                            },
                        )

                        ConditionSliderRow(
                            title = "DNS 额外延迟",
                            subtitle = "针对 UDP 53 域名解析附加延迟",
                            valueText = "+${config.dnsDelayMs} ms",
                            value = config.dnsDelayMs.toFloat(),
                            valueRange = 0f..3000f,
                            stepSize = 50f,
                            accentColor = AmberJitter,
                            testTag = "slider_dns_delay",
                            onValueChange = { newVal ->
                                onUpdateCondition { it.copy(dnsDelayMs = newVal.roundToInt()) }
                            },
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "突发连续丢包模式 (Burst Loss)",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "模拟地铁/电梯信号骤降时的连续簇状丢包",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = config.burstLossEnabled,
                                onCheckedChange = { checked ->
                                    onUpdateCondition { it.copy(burstLossEnabled = checked) }
                                },
                                modifier = Modifier.testTag("switch_burst_loss"),
                            )
                        }

                        // Save & Reset Actions
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onResetParameters,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("reset_parameters_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("重置参数")
                            }

                            Button(
                                onClick = { showSaveDialog = true },
                                modifier = Modifier
                                    .weight(1.35f)
                                    .height(48.dp)
                                    .testTag("save_preset_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BookmarkAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text("保存为预设场景")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        SavePresetDialog(
            currentConfig = config,
            onDismiss = { showSaveDialog = false },
            onSave = { name, desc, category ->
                onSaveAsPreset(name, desc, category)
                showSaveDialog = false
            },
        )
    }
}

@Composable
private fun HeroStatusCard(
    config: NetworkConditionConfig,
    telemetry: VpnTelemetryState,
    onToggleVpn: () -> Unit,
) {
    val active = telemetry.isRunning
    val gradientColors = if (active) {
        listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
            MaterialTheme.colorScheme.surface,
        )
    } else {
        listOf(
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            MaterialTheme.colorScheme.surface,
        )
    }

    Card(
        shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(
            width = 1.dp,
            color = if (active) SignalCyan.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
        ),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(gradientColors))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (active) SignalCyan.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (active) Icons.Rounded.GraphicEq else Icons.Rounded.WifiTethering,
                                contentDescription = "VPN 弱网状态",
                                tint = if (active) SignalCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }

                    Column {
                        Text(
                            text = if (active) "弱网隧道已接管" else "本地弱网通道待命",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "当前场景：${config.profileName}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (active) SignalCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (active) EmeraldLink.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = if (active) "ON" else "OFF",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) EmeraldLink else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }

            // Parameter summary strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SummaryChip(
                    label = "RTT ${config.estimatedRttMs}ms",
                    color = AmberJitter,
                    modifier = Modifier.weight(1f),
                )
                SummaryChip(
                    label = "抖动 ±${config.jitterMs}ms",
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                SummaryChip(
                    label = "丢包 ${maxOf(config.uplinkLossPercent, config.downlinkLossPercent).roundToInt()}%",
                    color = CrimsonLoss,
                    modifier = Modifier.weight(1f),
                )
            }

            Button(
                onClick = onToggleVpn,
                colors = if (active) {
                    ButtonDefaults.buttonColors(
                        containerColor = CrimsonLoss,
                        contentColor = Color.White,
                    )
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    )
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("vpn_toggle_button"),
            ) {
                Icon(
                    imageVector = if (active) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = if (active) "停止弱网模拟" else "启动本地 VPN 弱网模拟",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            AnimatedVisibility(visible = config.allowedPackages.isNotEmpty()) {
                Text(
                    text = "已启用应用分流：仅拦截选中的 ${config.allowedPackages.size} 个应用",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
private fun SummaryChip(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.12f),
    ) {
        Box(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun QuickPresetChip(
    preset: NetworkProfileEntity,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("quick_preset_${preset.id}"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = preset.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "RTT ${preset.uplinkDelayMs + preset.downlinkDelayMs}ms · 丢包 ${preset.downlinkLossPercent.roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
