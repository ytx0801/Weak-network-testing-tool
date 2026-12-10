package com.example.model

data class NetworkConditionConfig(
    val profileId: Long = 0L,
    val profileName: String = "正常网络",
    val uplinkDelayMs: Int = 0,
    val downlinkDelayMs: Int = 0,
    val jitterMs: Int = 0,
    val uplinkLossPercent: Float = 0f,
    val downlinkLossPercent: Float = 0f,
    val uplinkBandwidthKbps: Int = 0,
    val downlinkBandwidthKbps: Int = 0,
    val burstLossEnabled: Boolean = false,
    val dnsDelayMs: Int = 0,
    val mtu: Int = 1500,
    val blockIpv6: Boolean = true,
    val allowedPackages: List<String> = emptyList(),
) {
    val hasImpairment: Boolean
        get() = uplinkDelayMs > 0 ||
            downlinkDelayMs > 0 ||
            jitterMs > 0 ||
            uplinkLossPercent > 0f ||
            downlinkLossPercent > 0f ||
            uplinkBandwidthKbps > 0 ||
            downlinkBandwidthKbps > 0 ||
            dnsDelayMs > 0

    val averageOneWayDelayMs: Int
        get() = (uplinkDelayMs + downlinkDelayMs) / 2

    val estimatedRttMs: Int
        get() = uplinkDelayMs + downlinkDelayMs
}

data class ThroughputSample(
    val timestampMillis: Long,
    val uplinkKbps: Float,
    val downlinkKbps: Float,
    val latencyMs: Int,
    val lossPercent: Float,
)

data class PacketFlowEntry(
    val id: Long,
    val timestampMillis: Long,
    val protocol: String,
    val direction: String,
    val endpoint: String,
    val sizeBytes: Int,
    val injectedDelayMs: Int,
    val dropped: Boolean,
)

data class VpnTelemetryState(
    val isRunning: Boolean = false,
    val startedAtMillis: Long = 0L,
    val activeProfileName: String = "未启动",
    val uplinkBytesPerSec: Long = 0L,
    val downlinkBytesPerSec: Long = 0L,
    val totalUplinkBytes: Long = 0L,
    val totalDownlinkBytes: Long = 0L,
    val packetsForwarded: Long = 0L,
    val packetsDropped: Long = 0L,
    val currentLossPercent: Float = 0f,
    val effectiveLatencyMs: Int = 0,
    val throughputHistory: List<ThroughputSample> = emptyList(),
    val recentFlows: List<PacketFlowEntry> = emptyList(),
    val errorMessage: String? = null,
)
