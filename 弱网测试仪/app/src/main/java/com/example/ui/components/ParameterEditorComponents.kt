package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.example.data.local.NetworkProfileEntity
import com.example.model.NetworkConditionConfig
import kotlin.math.roundToInt

@Composable
fun ConditionSliderRow(
    title: String,
    subtitle: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    stepSize: Float,
    accentColor: Color,
    testTag: String,
    onValueChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accentColor.copy(alpha = 0.14f),
            ) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelLarge,
                    color = accentColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = {
                    val next = (value - stepSize).coerceIn(valueRange.start, valueRange.endInclusive)
                    onValueChange(next)
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "减少$title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Slider(
                value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = onValueChange,
                valueRange = valueRange,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = accentColor.copy(alpha = 0.2f),
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag(testTag),
            )

            IconButton(
                onClick = {
                    val next = (value + stepSize).coerceIn(valueRange.start, valueRange.endInclusive)
                    onValueChange(next)
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "增加$title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SavePresetDialog(
    currentConfig: NetworkConditionConfig,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, category: String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("自定义") }
    val categories = listOf("自定义", "移动制式", "真实场景", "专项压测")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "保存为弱网预设场景",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        text = "当前参数：上行 ${currentConfig.uplinkDelayMs}ms / 下行 ${currentConfig.downlinkDelayMs}ms · 抖动 ${currentConfig.jitterMs}ms · 丢包 ${currentConfig.uplinkLossPercent.roundToInt()}%/${currentConfig.downlinkLossPercent.roundToInt()}% · 限速 ${formatBandwidthLabel(currentConfig.downlinkBandwidthKbps)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("场景名称") },
                    placeholder = { Text("例如：弱网支付压测") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_preset_name_input"),
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("场景说明 (可选)") },
                    placeholder = { Text("例如：模拟信号不稳定时的重试表现") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "场景分类",
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, description, category) },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("confirm_save_preset_button"),
            ) {
                Text("保存场景")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileEditorDialog(
    initialProfile: NetworkProfileEntity?,
    onDismiss: () -> Unit,
    onSave: (NetworkProfileEntity) -> Unit,
) {
    var name by remember { mutableStateOf(initialProfile?.name ?: "") }
    var description by remember { mutableStateOf(initialProfile?.description ?: "") }
    var category by remember { mutableStateOf(initialProfile?.category ?: "自定义") }

    var uplinkDelay by remember { mutableIntStateOf(initialProfile?.uplinkDelayMs ?: 100) }
    var downlinkDelay by remember { mutableIntStateOf(initialProfile?.downlinkDelayMs ?: 150) }
    var jitter by remember { mutableIntStateOf(initialProfile?.jitterMs ?: 40) }
    var uplinkLoss by remember { mutableFloatStateOf(initialProfile?.uplinkLossPercent ?: 3f) }
    var downlinkLoss by remember { mutableFloatStateOf(initialProfile?.downlinkLossPercent ?: 5f) }
    var uplinkBw by remember { mutableIntStateOf(initialProfile?.uplinkBandwidthKbps ?: 512) }
    var downlinkBw by remember { mutableIntStateOf(initialProfile?.downlinkBandwidthKbps ?: 1024) }
    var dnsDelay by remember { mutableIntStateOf(initialProfile?.dnsDelayMs ?: 0) }
    var burstLoss by remember { mutableStateOf(initialProfile?.burstLossEnabled ?: false) }

    val categories = listOf("自定义", "移动制式", "真实场景", "专项压测")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialProfile == null) "新建弱网场景" else "编辑弱网场景",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("场景名称") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_profile_name_input"),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("场景说明") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) },
                        )
                    }
                }

                ConditionSliderRow(
                    title = "下行延迟",
                    subtitle = "服务端返回延迟",
                    valueText = "${downlinkDelay} ms",
                    value = downlinkDelay.toFloat(),
                    valueRange = 0f..3000f,
                    stepSize = 20f,
                    accentColor = MaterialTheme.colorScheme.primary,
                    testTag = "editor_down_delay_slider",
                    onValueChange = { downlinkDelay = it.roundToInt() },
                )
                ConditionSliderRow(
                    title = "上行延迟",
                    subtitle = "请求发送延迟",
                    valueText = "${uplinkDelay} ms",
                    value = uplinkDelay.toFloat(),
                    valueRange = 0f..3000f,
                    stepSize = 20f,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    testTag = "editor_up_delay_slider",
                    onValueChange = { uplinkDelay = it.roundToInt() },
                )
                ConditionSliderRow(
                    title = "延迟抖动",
                    subtitle = "随机波动幅度",
                    valueText = "±${jitter} ms",
                    value = jitter.toFloat(),
                    valueRange = 0f..1500f,
                    stepSize = 10f,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    testTag = "editor_jitter_slider",
                    onValueChange = { jitter = it.roundToInt() },
                )
                ConditionSliderRow(
                    title = "下行丢包率",
                    subtitle = "接收丢包比例",
                    valueText = "${downlinkLoss.roundToInt()}%",
                    value = downlinkLoss,
                    valueRange = 0f..100f,
                    stepSize = 1f,
                    accentColor = MaterialTheme.colorScheme.error,
                    testTag = "editor_down_loss_slider",
                    onValueChange = { downlinkLoss = it.roundToInt().toFloat() },
                )
                ConditionSliderRow(
                    title = "上行丢包率",
                    subtitle = "发送丢包比例",
                    valueText = "${uplinkLoss.roundToInt()}%",
                    value = uplinkLoss,
                    valueRange = 0f..100f,
                    stepSize = 1f,
                    accentColor = MaterialTheme.colorScheme.error,
                    testTag = "editor_up_loss_slider",
                    onValueChange = { uplinkLoss = it.roundToInt().toFloat() },
                )
                ConditionSliderRow(
                    title = "下行限速",
                    subtitle = "0 表示不限速",
                    valueText = formatBandwidthLabel(downlinkBw),
                    value = downlinkBw.toFloat(),
                    valueRange = 0f..10240f,
                    stepSize = 64f,
                    accentColor = MaterialTheme.colorScheme.primary,
                    testTag = "editor_down_bw_slider",
                    onValueChange = {
                        val raw = it.roundToInt()
                        downlinkBw = if (raw < 16) 0 else raw
                    },
                )
                ConditionSliderRow(
                    title = "上行限速",
                    subtitle = "0 表示不限速",
                    valueText = formatBandwidthLabel(uplinkBw),
                    value = uplinkBw.toFloat(),
                    valueRange = 0f..10240f,
                    stepSize = 64f,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    testTag = "editor_up_bw_slider",
                    onValueChange = {
                        val raw = it.roundToInt()
                        uplinkBw = if (raw < 16) 0 else raw
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("突发连续丢包 (Markov)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = burstLoss, onCheckedChange = { burstLoss = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val entity = NetworkProfileEntity(
                        id = initialProfile?.id ?: 0L,
                        name = name.trim(),
                        description = description.ifBlank { "自定义弱网配置" },
                        category = category,
                        isBuiltIn = false,
                        uplinkDelayMs = uplinkDelay,
                        downlinkDelayMs = downlinkDelay,
                        jitterMs = jitter,
                        uplinkLossPercent = uplinkLoss,
                        downlinkLossPercent = downlinkLoss,
                        uplinkBandwidthKbps = uplinkBw,
                        downlinkBandwidthKbps = downlinkBw,
                        burstLossEnabled = burstLoss,
                        dnsDelayMs = dnsDelay,
                        createdAtMillis = initialProfile?.createdAtMillis ?: System.currentTimeMillis(),
                    )
                    onSave(entity)
                },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("editor_save_button"),
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

fun formatBandwidthLabel(kbps: Int): String {
    return when {
        kbps <= 0 -> "不限速"
        kbps < 1024 -> "$kbps Kbps"
        else -> String.format("%.1f Mbps", kbps / 1024f)
    }
}
