package com.example.vpn

import com.example.model.NetworkConditionConfig
import java.util.concurrent.Delayed
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.random.Random

class TokenBucket(
    private val clockNanos: () -> Long = { System.nanoTime() },
) {
    private var availableTokensBytes: Double = 0.0
    private var lastRefillNanos: Long = clockNanos()
    private var lastRateKbps: Int = 0

    @Synchronized
    fun reserveDelayMs(packetBytes: Int, bandwidthKbps: Int): Long {
        if (bandwidthKbps <= 0) {
            lastRateKbps = 0
            return 0L
        }
        val now = clockNanos()
        val bytesPerSec = bandwidthKbps * 1000.0 / 8.0
        val burstCapacity = max(packetBytes.toDouble() * 2.0, bytesPerSec * 0.25)

        if (lastRateKbps != bandwidthKbps) {
            availableTokensBytes = burstCapacity
            lastRateKbps = bandwidthKbps
            lastRefillNanos = now
        } else {
            val elapsedSec = max(0.0, (now - lastRefillNanos) / 1_000_000_000.0)
            availableTokensBytes = minOf(burstCapacity, availableTokensBytes + elapsedSec * bytesPerSec)
            lastRefillNanos = now
        }

        availableTokensBytes -= packetBytes.toDouble()
        return if (availableTokensBytes >= 0.0) {
            0L
        } else {
            val deficitBytes = -availableTokensBytes
            val waitSeconds = deficitBytes / bytesPerSec
            (waitSeconds * 1000.0).toLong().coerceIn(0L, 15_000L)
        }
    }

    @Synchronized
    fun reset() {
        availableTokensBytes = 0.0
        lastRateKbps = 0
        lastRefillNanos = clockNanos()
    }
}

class DelayedAction(
    private val executeAtNanos: Long,
    val sequence: Long,
    val action: () -> Unit,
) : Delayed {
    override fun getDelay(unit: TimeUnit): Long {
        val diff = executeAtNanos - System.nanoTime()
        return unit.convert(diff, TimeUnit.NANOSECONDS)
    }

    override fun compareTo(other: Delayed): Int {
        if (other is DelayedAction) {
            val cmp = executeAtNanos.compareTo(other.executeAtNanos)
            return if (cmp != 0) cmp else sequence.compareTo(other.sequence)
        }
        return getDelay(TimeUnit.NANOSECONDS).compareTo(other.getDelay(TimeUnit.NANOSECONDS))
    }
}

class TrafficConditioner(
    private val random: Random = Random.Default,
) {
    private val uplinkBucket = TokenBucket()
    private val downlinkBucket = TokenBucket()

    // Gilbert-Elliott burst-loss states
    @Volatile
    private var uplinkInBurstLoss = false

    @Volatile
    private var downlinkInBurstLoss = false

    fun reset() {
        uplinkBucket.reset()
        downlinkBucket.reset()
        uplinkInBurstLoss = false
        downlinkInBurstLoss = false
    }

    fun shouldDrop(config: NetworkConditionConfig, isUplink: Boolean): Boolean {
        val lossPercent = if (isUplink) config.uplinkLossPercent else config.downlinkLossPercent
        if (lossPercent <= 0f) {
            if (isUplink) uplinkInBurstLoss = false else downlinkInBurstLoss = false
            return false
        }
        if (lossPercent >= 100f) return true

        val p = (lossPercent / 100.0).coerceIn(0.0, 1.0)
        if (!config.burstLossEnabled) {
            return random.nextDouble() < p
        }

        // Gilbert-Elliott 2-state Markov chain:
        // In bad state: drop probability = 0.75, recovery probability r = 0.35
        // Transition from good -> bad calibrated so steady-state loss approximates p
        val dropInBad = 0.75
        val r = 0.35
        val targetBadProb = (p / dropInBad).coerceIn(0.0, 0.99)
        val enterBadProb = ((targetBadProb * r) / max(0.01, 1.0 - targetBadProb)).coerceIn(0.0, 1.0)

        val currentlyBad = if (isUplink) uplinkInBurstLoss else downlinkInBurstLoss
        val nextBad = if (currentlyBad) {
            random.nextDouble() >= r
        } else {
            random.nextDouble() < enterBadProb
        }
        if (isUplink) uplinkInBurstLoss = nextBad else downlinkInBurstLoss = nextBad

        return if (nextBad) random.nextDouble() < dropInBad else false
    }

    fun computeDelayMs(
        config: NetworkConditionConfig,
        isUplink: Boolean,
        packetBytes: Int,
        isDns: Boolean,
    ): Long {
        val baseDelay = if (isUplink) config.uplinkDelayMs else config.downlinkDelayMs
        val jitterComponent = if (config.jitterMs > 0) {
            // Triangular-ish distribution centered near 0 for realistic jitter
            val sample = (random.nextDouble() + random.nextDouble() - 1.0) * config.jitterMs
            sample.toLong()
        } else {
            0L
        }
        val dnsExtra = if (isDns) config.dnsDelayMs.toLong() else 0L
        val rateLimitDelay = if (isUplink) {
            uplinkBucket.reserveDelayMs(packetBytes, config.uplinkBandwidthKbps)
        } else {
            downlinkBucket.reserveDelayMs(packetBytes, config.downlinkBandwidthKbps)
        }

        return max(0L, baseDelay + jitterComponent + dnsExtra + rateLimitDelay)
    }
}
