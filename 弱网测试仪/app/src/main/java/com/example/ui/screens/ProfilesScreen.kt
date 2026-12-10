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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.NetworkProfileEntity
import com.example.ui.components.ProfileEditorDialog
import com.example.ui.components.formatBandwidthLabel
import com.example.ui.theme.AmberJitter
import com.example.ui.theme.CrimsonLoss
import com.example.ui.theme.EmeraldLink
import com.example.ui.theme.SignalCyan
import kotlin.math.roundToInt

@Composable
fun ProfilesScreen(
    profiles: List<NetworkProfileEntity>,
    activeProfileId: Long,
    isVpnRunning: Boolean,
    onApplyProfile: (NetworkProfileEntity) -> Unit,
    onApplyAndStart: (NetworkProfileEntity) -> Unit,
    onSaveProfile: (NetworkProfileEntity) -> Unit,
    onDuplicateProfile: (NetworkProfileEntity) -> Unit,
    onDeleteProfile: (NetworkProfileEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val categories = listOf("全部", "移动制式", "真实场景", "专项压测", "自定义")
    var selectedCategory by remember { mutableStateOf("全部") }
    var editingProfile by remember { mutableStateOf<NetworkProfileEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val filteredProfiles = remember(profiles, selectedCategory) {
        if (selectedCategory == "全部") profiles
        else profiles.filter { it.category == selectedCategory || (!it.isBuiltIn && selectedCategory == "自定义") }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(categories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) },
                    )
                }
            }

            if (filteredProfiles.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "暂无该分类的预设场景",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "点击右下角按钮创建自定义弱网参数场景",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(filteredProfiles, key = { it.id }) { profile ->
                        ProfileCard(
                            profile = profile,
                            isSelected = profile.id == activeProfileId,
                            isVpnRunning = isVpnRunning,
                            onApply = { onApplyProfile(profile) },
                            onApplyAndStart = { onApplyAndStart(profile) },
                            onEdit = { editingProfile = profile },
                            onDuplicate = { onDuplicateProfile(profile) },
                            onDelete = { onDeleteProfile(profile) },
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("create_profile_fab"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "新建弱网场景",
            )
        }
    }

    if (showCreateDialog) {
        ProfileEditorDialog(
            initialProfile = null,
            onDismiss = { showCreateDialog = false },
            onSave = { entity ->
                onSaveProfile(entity)
                showCreateDialog = false
            },
        )
    }

    editingProfile?.let { target ->
        ProfileEditorDialog(
            initialProfile = target,
            onDismiss = { editingProfile = null },
            onSave = { updated ->
                onSaveProfile(updated)
                editingProfile = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileCard(
    profile: NetworkProfileEntity,
    isSelected: Boolean,
    isVpnRunning: Boolean,
    onApply: () -> Unit,
    onApplyAndStart: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val totalRtt = profile.uplinkDelayMs + profile.downlinkDelayMs
    val maxLoss = maxOf(profile.uplinkLossPercent, profile.downlinkLossPercent)
    val severityColor = when {
        maxLoss >= 35f || totalRtt >= 1500 -> CrimsonLoss
        maxLoss >= 8f || totalRtt >= 400 -> AmberJitter
        totalRtt > 0 || maxLoss > 0f -> SignalCyan
        else -> EmeraldLink
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
        ),
        modifier = Modifier.testTag("profile_card_${profile.id}"),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(severityColor),
                    )
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = if (profile.isBuiltIn) profile.category else "自定义",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "当前已选中",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Text(
                text = profile.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MetricBadge("上行 ${profile.uplinkDelayMs}ms / 下行 ${profile.downlinkDelayMs}ms", SignalCyan)
                MetricBadge("抖动 ±${profile.jitterMs}ms", AmberJitter)
                MetricBadge("丢包 ${profile.uplinkLossPercent.roundToInt()}% / ${profile.downlinkLossPercent.roundToInt()}%", CrimsonLoss)
                MetricBadge("下行 ${formatBandwidthLabel(profile.downlinkBandwidthKbps)}", EmeraldLink)
                if (profile.burstLossEnabled) {
                    MetricBadge("突发丢包", CrimsonLoss)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = onDuplicate,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制为自定义场景",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!profile.isBuiltIn) {
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "编辑场景",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除场景",
                                tint = CrimsonLoss,
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onApply,
                        modifier = Modifier.height(44.dp),
                    ) {
                        Text("仅应用")
                    }
                    Button(
                        onClick = onApplyAndStart,
                        modifier = Modifier.height(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(if (isVpnRunning) "热切换" else "启动")
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.12f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
