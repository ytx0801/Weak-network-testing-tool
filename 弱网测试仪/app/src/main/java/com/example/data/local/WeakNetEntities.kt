package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.NetworkConditionConfig

@Entity(tableName = "network_profiles")
data class NetworkProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String,
    val category: String,
    val isBuiltIn: Boolean = false,
    val uplinkDelayMs: Int = 0,
    val downlinkDelayMs: Int = 0,
    val jitterMs: Int = 0,
    val uplinkLossPercent: Float = 0f,
    val downlinkLossPercent: Float = 0f,
    val uplinkBandwidthKbps: Int = 0,
    val downlinkBandwidthKbps: Int = 0,
    val burstLossEnabled: Boolean = false,
    val dnsDelayMs: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis(),
) {
    fun toConditionConfig(
        mtu: Int = 1500,
        blockIpv6: Boolean = true,
        allowedPackages: List<String> = emptyList(),
    ): NetworkConditionConfig = NetworkConditionConfig(
        profileId = id,
        profileName = name,
        uplinkDelayMs = uplinkDelayMs,
        downlinkDelayMs = downlinkDelayMs,
        jitterMs = jitterMs,
        uplinkLossPercent = uplinkLossPercent,
        downlinkLossPercent = downlinkLossPercent,
        uplinkBandwidthKbps = uplinkBandwidthKbps,
        downlinkBandwidthKbps = downlinkBandwidthKbps,
        burstLossEnabled = burstLossEnabled,
        dnsDelayMs = dnsDelayMs,
        mtu = mtu,
        blockIpv6 = blockIpv6,
        allowedPackages = allowedPackages,
    )
}

@Entity(tableName = "probe_history")
data class ProbeHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val targetHost: String,
    val profileName: String,
    val probeType: String,
    val avgRttMs: Int,
    val minRttMs: Int,
    val maxRttMs: Int,
    val lossPercent: Float,
    val httpStatusCode: Int?,
    val totalDurationMs: Long,
    val bytesTransferred: Long,
    val timestampMillis: Long = System.currentTimeMillis(),
)
