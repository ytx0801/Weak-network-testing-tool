package com.example.vpn

import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import com.example.model.NetworkConditionConfig
import com.example.model.PacketFlowEntry
import com.example.model.ThroughputSample
import com.example.model.VpnTelemetryState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.DelayQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

object WeakNetEngine {
    private const val TAG = "WeakNetEngine"
    private const val MAX_FLOW_ENTRIES = 60
    private const val MAX_HISTORY_SAMPLES = 36
    private const val SESSION_IDLE_TIMEOUT_MS = 120_000L

    private val _config = MutableStateFlow(NetworkConditionConfig())
    val config: StateFlow<NetworkConditionConfig> = _config.asStateFlow()

    private val _telemetry = MutableStateFlow(VpnTelemetryState())
    val telemetry: StateFlow<VpnTelemetryState> = _telemetry.asStateFlow()

    private val running = AtomicBoolean(false)
    private val conditioner = TrafficConditioner()
    private val actionSequence = AtomicLong(0L)
    private val flowIdGenerator = AtomicLong(0L)
    private val ipIdGenerator = AtomicInteger(1)

    // Counters for telemetry
    private val uplinkBytesCounter = AtomicLong(0L)
    private val downlinkBytesCounter = AtomicLong(0L)
    private val packetsForwardedCounter = AtomicLong(0L)
    private val packetsDroppedCounter = AtomicLong(0L)
    private val intervalDelaySumMs = AtomicLong(0L)
    private val intervalDelaySamples = AtomicLong(0L)

    // Recent flow ring buffer
    private val flowLock = Any()
    private val recentFlowsBuffer = ArrayDeque<PacketFlowEntry>(MAX_FLOW_ENTRIES)

    private var engineScope: CoroutineScope? = null
    private var telemetryJob: Job? = null

    private var tunPfd: ParcelFileDescriptor? = null
    private var tunOutput: FileOutputStream? = null
    private var selector: Selector? = null

    private val uplinkQueue = DelayQueue<DelayedAction>()
    private val downlinkQueue = DelayQueue<DelayedAction>()

    private data class SessionKey(
        val protocol: Int,
        val srcIp: String,
        val srcPort: Int,
        val dstIp: String,
        val dstPort: Int,
    )

    private class UdpSession(
        val key: SessionKey,
        val srcIpBytes: ByteArray,
        val dstIpBytes: ByteArray,
        val channel: DatagramChannel,
        @Volatile var lastActiveMs: Long = System.currentTimeMillis(),
    )

    private enum class TcpState { CONNECTING, ESTABLISHED, FIN_WAIT, CLOSED }

    private class TcpSession(
        val key: SessionKey,
        val srcIpBytes: ByteArray,
        val dstIpBytes: ByteArray,
        val channel: SocketChannel,
        @Volatile var state: TcpState,
        var clientNextSeq: Long,
        var serverSeq: Long,
        var clientWindow: Int,
        @Volatile var lastActiveMs: Long = System.currentTimeMillis(),
        val pendingWrites: ArrayDeque<ByteBuffer> = ArrayDeque(),
    )

    private val udpSessions = ConcurrentHashMap<SessionKey, UdpSession>()
    private val tcpSessions = ConcurrentHashMap<SessionKey, TcpSession>()
    private val pendingSelectorTasks = ArrayDeque<() -> Unit>()
    private val selectorTaskLock = Any()

    fun updateConfig(newConfig: NetworkConditionConfig) {
        _config.value = newConfig
        _telemetry.update { state ->
            if (state.isRunning) {
                state.copy(
                    activeProfileName = newConfig.profileName,
                    effectiveLatencyMs = newConfig.estimatedRttMs,
                )
            } else {
                state
            }
        }
    }

    fun start(vpnService: VpnService, pfd: ParcelFileDescriptor) {
        if (!running.compareAndSet(false, true)) {
            stop()
            running.set(true)
        }

        tunPfd = pfd
        tunOutput = FileOutputStream(pfd.fileDescriptor)
        conditioner.reset()
        uplinkQueue.clear()
        downlinkQueue.clear()
        uplinkBytesCounter.set(0L)
        downlinkBytesCounter.set(0L)
        packetsForwardedCounter.set(0L)
        packetsDroppedCounter.set(0L)
        intervalDelaySumMs.set(0L)
        intervalDelaySamples.set(0L)
        synchronized(flowLock) { recentFlowsBuffer.clear() }

        val currentCfg = _config.value
        _telemetry.value = VpnTelemetryState(
            isRunning = true,
            startedAtMillis = System.currentTimeMillis(),
            activeProfileName = currentCfg.profileName,
            effectiveLatencyMs = currentCfg.estimatedRttMs,
            throughputHistory = emptyList(),
            recentFlows = emptyList(),
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        engineScope = scope

        try {
            selector = Selector.open()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open Selector", e)
            _telemetry.update { it.copy(isRunning = false, errorMessage = e.message) }
            stop()
            return
        }

        // Thread 1: TUN Reader
        Thread({ runTunReader(vpnService, pfd) }, "WeakNet-TunReader").apply {
            isDaemon = true
            start()
        }

        // Thread 2: Uplink Delay Dispatcher
        Thread({ runDelayWorker(uplinkQueue) }, "WeakNet-UplinkDelay").apply {
            isDaemon = true
            start()
        }

        // Thread 3: Downlink Delay Dispatcher (writes conditioned packets back to TUN)
        Thread({ runDelayWorker(downlinkQueue) }, "WeakNet-DownlinkDelay").apply {
            isDaemon = true
            start()
        }

        // Thread 4: Non-blocking NIO Selector Loop
        Thread({ runNioSelectorLoop(vpnService) }, "WeakNet-NioSelector").apply {
            isDaemon = true
            start()
        }

        // Coroutine: 1Hz Telemetry & Cleanup
        telemetryJob = scope.launch {
            var prevUp = 0L
            var prevDown = 0L
            var prevForwarded = 0L
            var prevDropped = 0L
            while (isActive && running.get()) {
                delay(1000L)
                val upTotal = uplinkBytesCounter.get()
                val downTotal = downlinkBytesCounter.get()
                val fwdTotal = packetsForwardedCounter.get()
                val dropTotal = packetsDroppedCounter.get()

                val upRate = maxOf(0L, upTotal - prevUp)
                val downRate = maxOf(0L, downTotal - prevDown)
                val intervalFwd = maxOf(0L, fwdTotal - prevForwarded)
                val intervalDrop = maxOf(0L, dropTotal - prevDropped)

                prevUp = upTotal
                prevDown = downTotal
                prevForwarded = fwdTotal
                prevDropped = dropTotal

                val delayCount = intervalDelaySamples.getAndSet(0L)
                val delaySum = intervalDelaySumMs.getAndSet(0L)

                val cfg = _config.value
                val observedLatency = if (delayCount > 0L) {
                    ((delaySum.toFloat() / delayCount.toFloat()) * 2f).toInt()
                } else {
                    val jitterDelta = if (cfg.jitterMs > 0) {
                        kotlin.random.Random.nextInt(-cfg.jitterMs / 2, cfg.jitterMs / 2 + 1)
                    } else {
                        0
                    }
                    maxOf(0, cfg.estimatedRttMs + jitterDelta)
                }

                val intervalTotalPkts = intervalFwd + intervalDrop
                val intervalLoss = if (intervalTotalPkts > 0L) {
                    (intervalDrop.toFloat() / intervalTotalPkts.toFloat()) * 100f
                } else {
                    ((cfg.uplinkLossPercent + cfg.downlinkLossPercent) / 2f).coerceIn(0f, 100f)
                }

                val cumulativeTotal = fwdTotal + dropTotal
                val cumulativeLoss = if (cumulativeTotal > 0L) {
                    (dropTotal.toFloat() / cumulativeTotal.toFloat()) * 100f
                } else {
                    0f
                }

                val sample = ThroughputSample(
                    timestampMillis = System.currentTimeMillis(),
                    uplinkKbps = upRate * 8f / 1000f,
                    downlinkKbps = downRate * 8f / 1000f,
                    latencyMs = observedLatency,
                    lossPercent = intervalLoss,
                )

                val flowsSnapshot = synchronized(flowLock) { recentFlowsBuffer.toList() }

                _telemetry.update { prev ->
                    val nextHistory = (prev.throughputHistory + sample).takeLast(MAX_HISTORY_SAMPLES)
                    prev.copy(
                        isRunning = running.get(),
                        activeProfileName = cfg.profileName,
                        uplinkBytesPerSec = upRate,
                        downlinkBytesPerSec = downRate,
                        totalUplinkBytes = upTotal,
                        totalDownlinkBytes = downTotal,
                        packetsForwarded = fwdTotal,
                        packetsDropped = dropTotal,
                        currentLossPercent = cumulativeLoss,
                        effectiveLatencyMs = observedLatency,
                        throughputHistory = nextHistory,
                        recentFlows = flowsSnapshot,
                    )
                }

                cleanupIdleSessions()
            }
        }
    }

    fun stop() {
        running.set(false)
        telemetryJob?.cancel()
        telemetryJob = null
        engineScope = null

        uplinkQueue.clear()
        downlinkQueue.clear()

        udpSessions.values.forEach { runCatching { it.channel.close() } }
        udpSessions.clear()
        tcpSessions.values.forEach { runCatching { it.channel.close() } }
        tcpSessions.clear()

        runCatching { selector?.wakeup() }
        runCatching { selector?.close() }
        selector = null

        runCatching { tunOutput?.close() }
        tunOutput = null
        runCatching { tunPfd?.close() }
        tunPfd = null

        _telemetry.update {
            it.copy(
                isRunning = false,
                uplinkBytesPerSec = 0L,
                downlinkBytesPerSec = 0L,
                activeProfileName = "未启动",
            )
        }
    }

    private fun runTunReader(vpnService: VpnService, pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val buffer = ByteArray(32768)
        try {
            while (running.get()) {
                val len = input.read(buffer)
                if (len <= 0) {
                    if (!running.get()) break
                    Thread.sleep(5)
                    continue
                }
                val ipVer = PacketUtils.getIpVersion(buffer, len)
                if (ipVer != 4) {
                    // Drop IPv6 or unsupported packets cleanly when blockIpv6 is active
                    continue
                }
                val packet = buffer.copyOf(len)
                handleUplinkPacket(vpnService, packet)
            }
        } catch (e: Exception) {
            if (running.get()) {
                Log.w(TAG, "TUN reader stopped: ${e.message}")
            }
        }
    }

    private fun handleUplinkPacket(vpnService: VpnService, packet: ByteArray) {
        val ipHeader = PacketUtils.parseIp4Header(packet, packet.size) ?: return
        val cfg = _config.value

        when (ipHeader.protocol) {
            PacketUtils.PROTO_UDP -> {
                val udp = PacketUtils.parseUdpHeader(packet, ipHeader) ?: return
                val isDns = udp.dstPort == 53
                val endpoint = "${ipHeader.dstIpString}:${udp.dstPort}"

                if (conditioner.shouldDrop(cfg, isUplink = true)) {
                    packetsDroppedCounter.incrementAndGet()
                    recordFlow("UDP", "UP", endpoint, packet.size, 0, dropped = true)
                    return
                }

                val delayMs = conditioner.computeDelayMs(cfg, isUplink = true, packetBytes = packet.size, isDns = isDns)
                uplinkBytesCounter.addAndGet(packet.size.toLong())
                packetsForwardedCounter.incrementAndGet()
                recordFlow("UDP", "UP", endpoint, packet.size, delayMs.toInt(), dropped = false)

                val key = SessionKey(
                    PacketUtils.PROTO_UDP,
                    ipHeader.srcIpString,
                    udp.srcPort,
                    ipHeader.dstIpString,
                    udp.dstPort,
                )
                val payload = packet.copyOfRange(udp.payloadOffset, udp.payloadOffset + udp.payloadLength)

                scheduleOnQueue(uplinkQueue, delayMs) {
                    enqueueSelectorTask {
                        forwardUdpUplink(vpnService, key, ipHeader.srcIp, ipHeader.dstIp, payload)
                    }
                }
            }

            PacketUtils.PROTO_TCP -> {
                val tcp = PacketUtils.parseTcpHeader(packet, ipHeader) ?: return
                val endpoint = "${ipHeader.dstIpString}:${tcp.dstPort}"

                // Allow RST/FIN control packets or apply loss check to SYN & data
                val shouldCheckLoss = tcp.isSyn || tcp.payloadLength > 0
                if (shouldCheckLoss && conditioner.shouldDrop(cfg, isUplink = true)) {
                    packetsDroppedCounter.incrementAndGet()
                    recordFlow("TCP", "UP", endpoint, packet.size, 0, dropped = true)
                    return
                }

                val delayMs = conditioner.computeDelayMs(cfg, isUplink = true, packetBytes = packet.size, isDns = false)
                uplinkBytesCounter.addAndGet(packet.size.toLong())
                packetsForwardedCounter.incrementAndGet()
                if (tcp.payloadLength > 0 || tcp.isSyn) {
                    recordFlow("TCP", "UP", endpoint, packet.size, delayMs.toInt(), dropped = false)
                }

                val key = SessionKey(
                    PacketUtils.PROTO_TCP,
                    ipHeader.srcIpString,
                    tcp.srcPort,
                    ipHeader.dstIpString,
                    tcp.dstPort,
                )
                val payload = if (tcp.payloadLength > 0) {
                    packet.copyOfRange(tcp.payloadOffset, tcp.payloadOffset + tcp.payloadLength)
                } else {
                    ByteArray(0)
                }

                scheduleOnQueue(uplinkQueue, delayMs) {
                    enqueueSelectorTask {
                        forwardTcpUplink(vpnService, key, ipHeader.srcIp, ipHeader.dstIp, tcp, payload)
                    }
                }
            }
        }
    }

    private fun forwardUdpUplink(
        vpnService: VpnService,
        key: SessionKey,
        srcIp: ByteArray,
        dstIp: ByteArray,
        payload: ByteArray,
    ) {
        if (!running.get()) return
        try {
            var session = udpSessions[key]
            if (session == null) {
                val channel = DatagramChannel.open()
                channel.configureBlocking(false)
                if (!vpnService.protect(channel.socket())) {
                    channel.close()
                    return
                }
                channel.connect(InetSocketAddress(InetAddress.getByAddress(dstIp), key.dstPort))
                session = UdpSession(key, srcIp, dstIp, channel)
                udpSessions[key] = session
                selector?.let { sel ->
                    channel.register(sel, SelectionKey.OP_READ, session)
                }
            }
            session.lastActiveMs = System.currentTimeMillis()
            if (payload.isNotEmpty()) {
                session.channel.write(ByteBuffer.wrap(payload))
            }
        } catch (e: Exception) {
            Log.d(TAG, "UDP forward error for ${key.dstIp}:${key.dstPort}: ${e.message}")
            closeUdpSession(key)
        }
    }

    private fun forwardTcpUplink(
        vpnService: VpnService,
        key: SessionKey,
        srcIp: ByteArray,
        dstIp: ByteArray,
        tcp: PacketUtils.TcpHeader,
        payload: ByteArray,
    ) {
        if (!running.get()) return
        try {
            if (tcp.isRst) {
                closeTcpSession(key)
                return
            }

            var session = tcpSessions[key]
            if (tcp.isSyn && !tcp.isAck) {
                if (session != null) {
                    closeTcpSession(key)
                }
                val channel = SocketChannel.open()
                channel.configureBlocking(false)
                if (!vpnService.protect(channel.socket())) {
                    channel.close()
                    sendTcpResetToTun(srcIp, dstIp, key.srcPort, key.dstPort, 0L, tcp.seqNumber + 1)
                    return
                }
                val initialServerSeq = (System.nanoTime() and 0x7FFFFFFFL)
                val newSession = TcpSession(
                    key = key,
                    srcIpBytes = srcIp,
                    dstIpBytes = dstIp,
                    channel = channel,
                    state = TcpState.CONNECTING,
                    clientNextSeq = (tcp.seqNumber + 1) and 0xFFFFFFFFL,
                    serverSeq = initialServerSeq,
                    clientWindow = tcp.windowSize.coerceAtLeast(16384),
                )
                tcpSessions[key] = newSession
                val connected = channel.connect(InetSocketAddress(InetAddress.getByAddress(dstIp), key.dstPort))
                selector?.let { sel ->
                    if (connected) {
                        newSession.state = TcpState.ESTABLISHED
                        channel.register(sel, SelectionKey.OP_READ, newSession)
                        sendTcpSynAckToTun(newSession)
                    } else {
                        channel.register(sel, SelectionKey.OP_CONNECT, newSession)
                    }
                }
                return
            }

            session = session ?: return
            session.lastActiveMs = System.currentTimeMillis()
            session.clientWindow = tcp.windowSize.coerceAtLeast(4096)

            if (payload.isNotEmpty()) {
                // Only advance clientNextSeq if sequence matches expected or ahead
                val expectedSeq = session.clientNextSeq
                if (tcp.seqNumber == expectedSeq) {
                    session.clientNextSeq = (tcp.seqNumber + payload.size) and 0xFFFFFFFFL
                    synchronized(session.pendingWrites) {
                        session.pendingWrites.addLast(ByteBuffer.wrap(payload))
                    }
                    updateTcpInterestOps(session)
                    // Acknowledge received uplink bytes back to Android TCP stack
                    sendTcpAckToTun(session)
                } else {
                    // Duplicate/out-of-order segment: re-ACK expected sequence
                    sendTcpAckToTun(session)
                }
            }

            if (tcp.isFin) {
                session.clientNextSeq = (session.clientNextSeq + 1) and 0xFFFFFFFFL
                session.state = TcpState.FIN_WAIT
                sendTcpFinAckToTun(session)
                closeTcpSession(key)
            }
        } catch (e: Exception) {
            Log.d(TAG, "TCP forward error for ${key.dstIp}:${key.dstPort}: ${e.message}")
            sendTcpResetToTun(srcIp, dstIp, key.srcPort, key.dstPort, 0L, tcp.seqNumber + 1)
            closeTcpSession(key)
        }
    }

    private fun runNioSelectorLoop(vpnService: VpnService) {
        val readBuf = ByteBuffer.allocate(32768)
        while (running.get()) {
            val sel = selector ?: break
            try {
                // Drain pending registration/write tasks
                while (true) {
                    val task = synchronized(selectorTaskLock) {
                        if (pendingSelectorTasks.isEmpty()) null else pendingSelectorTasks.removeFirst()
                    } ?: break
                    task()
                }

                sel.select(25L)
                if (!running.get()) break

                val iter = sel.selectedKeys().iterator()
                while (iter.hasNext()) {
                    val sk = iter.next()
                    iter.remove()
                    if (!sk.isValid) continue

                    val attachment = sk.attachment()
                    when (attachment) {
                        is UdpSession -> handleUdpSelection(sk, attachment, readBuf)
                        is TcpSession -> handleTcpSelection(sk, attachment, readBuf)
                    }
                }
            } catch (e: Exception) {
                if (running.get()) {
                    Log.w(TAG, "Selector loop warning: ${e.message}")
                }
            }
        }
    }

    private fun handleUdpSelection(sk: SelectionKey, session: UdpSession, readBuf: ByteBuffer) {
        if (!sk.isReadable) return
        try {
            readBuf.clear()
            val bytesRead = session.channel.read(readBuf)
            if (bytesRead <= 0) return
            session.lastActiveMs = System.currentTimeMillis()

            val payload = ByteArray(bytesRead)
            readBuf.flip()
            readBuf.get(payload)

            val responsePacket = PacketUtils.buildUdpPacket(
                srcIp = session.dstIpBytes,
                dstIp = session.srcIpBytes,
                srcPort = session.key.dstPort,
                dstPort = session.key.srcPort,
                payload = payload,
                identification = ipIdGenerator.getAndIncrement() and 0xFFFF,
            )

            val cfg = _config.value
            val isDns = session.key.dstPort == 53
            val endpoint = "${session.key.dstIp}:${session.key.dstPort}"

            if (conditioner.shouldDrop(cfg, isUplink = false)) {
                packetsDroppedCounter.incrementAndGet()
                recordFlow("UDP", "DOWN", endpoint, responsePacket.size, 0, dropped = true)
                return
            }

            val delayMs = conditioner.computeDelayMs(cfg, isUplink = false, packetBytes = responsePacket.size, isDns = isDns)
            downlinkBytesCounter.addAndGet(responsePacket.size.toLong())
            packetsForwardedCounter.incrementAndGet()
            recordFlow("UDP", "DOWN", endpoint, responsePacket.size, delayMs.toInt(), dropped = false)

            scheduleDownlinkWrite(responsePacket, delayMs)
        } catch (e: Exception) {
            closeUdpSession(session.key)
        }
    }

    private fun handleTcpSelection(sk: SelectionKey, session: TcpSession, readBuf: ByteBuffer) {
        try {
            if (sk.isConnectable) {
                if (session.channel.finishConnect()) {
                    session.state = TcpState.ESTABLISHED
                    sk.interestOps(SelectionKey.OP_READ)
                    sendTcpSynAckToTun(session)
                }
                return
            }

            if (sk.isWritable) {
                synchronized(session.pendingWrites) {
                    while (session.pendingWrites.isNotEmpty()) {
                        val buf = session.pendingWrites.first()
                        session.channel.write(buf)
                        if (buf.hasRemaining()) {
                            break
                        } else {
                            session.pendingWrites.removeFirst()
                        }
                    }
                    if (session.pendingWrites.isEmpty()) {
                        sk.interestOps(sk.interestOps() and SelectionKey.OP_WRITE.inv())
                    }
                }
            }

            if (sk.isReadable) {
                val cfg = _config.value
                val mss = (cfg.mtu - 40).coerceIn(512, 1460)
                readBuf.clear()
                readBuf.limit(mss)
                val bytesRead = session.channel.read(readBuf)
                if (bytesRead == -1) {
                    sendTcpFinAckToTun(session)
                    closeTcpSession(session.key)
                    return
                }
                if (bytesRead > 0) {
                    session.lastActiveMs = System.currentTimeMillis()
                    val payload = ByteArray(bytesRead)
                    readBuf.flip()
                    readBuf.get(payload)

                    val seq = session.serverSeq
                    session.serverSeq = (session.serverSeq + bytesRead) and 0xFFFFFFFFL

                    val packet = PacketUtils.buildTcpPacket(
                        srcIp = session.dstIpBytes,
                        dstIp = session.srcIpBytes,
                        srcPort = session.key.dstPort,
                        dstPort = session.key.srcPort,
                        seqNumber = seq,
                        ackNumber = session.clientNextSeq,
                        flags = PacketUtils.TCP_PSH or PacketUtils.TCP_ACK,
                        payload = payload,
                        identification = ipIdGenerator.getAndIncrement() and 0xFFFF,
                    )

                    val endpoint = "${session.key.dstIp}:${session.key.dstPort}"
                    if (conditioner.shouldDrop(cfg, isUplink = false)) {
                        packetsDroppedCounter.incrementAndGet()
                        recordFlow("TCP", "DOWN", endpoint, packet.size, 0, dropped = true)
                        return
                    }

                    val delayMs = conditioner.computeDelayMs(cfg, isUplink = false, packetBytes = packet.size, isDns = false)
                    downlinkBytesCounter.addAndGet(packet.size.toLong())
                    packetsForwardedCounter.incrementAndGet()
                    recordFlow("TCP", "DOWN", endpoint, packet.size, delayMs.toInt(), dropped = false)

                    scheduleDownlinkWrite(packet, delayMs)
                }
            }
        } catch (e: Exception) {
            sendTcpResetToTun(
                session.srcIpBytes,
                session.dstIpBytes,
                session.key.srcPort,
                session.key.dstPort,
                session.serverSeq,
                session.clientNextSeq,
            )
            closeTcpSession(session.key)
        }
    }

    private fun updateTcpInterestOps(session: TcpSession) {
        val sel = selector ?: return
        val sk = session.channel.keyFor(sel) ?: return
        if (!sk.isValid) return
        val hasWrites = synchronized(session.pendingWrites) { session.pendingWrites.isNotEmpty() }
        if (hasWrites) {
            sk.interestOps(sk.interestOps() or SelectionKey.OP_WRITE)
        }
    }

    private fun sendTcpSynAckToTun(session: TcpSession) {
        val cfg = _config.value
        val delayMs = conditioner.computeDelayMs(cfg, isUplink = false, packetBytes = 40, isDns = false)
        val seq = session.serverSeq
        session.serverSeq = (session.serverSeq + 1) and 0xFFFFFFFFL
        val packet = PacketUtils.buildTcpPacket(
            srcIp = session.dstIpBytes,
            dstIp = session.srcIpBytes,
            srcPort = session.key.dstPort,
            dstPort = session.key.srcPort,
            seqNumber = seq,
            ackNumber = session.clientNextSeq,
            flags = PacketUtils.TCP_SYN or PacketUtils.TCP_ACK,
            identification = ipIdGenerator.getAndIncrement() and 0xFFFF,
        )
        scheduleDownlinkWrite(packet, delayMs)
    }

    private fun sendTcpAckToTun(session: TcpSession) {
        val cfg = _config.value
        val delayMs = conditioner.computeDelayMs(cfg, isUplink = false, packetBytes = 40, isDns = false)
        val packet = PacketUtils.buildTcpPacket(
            srcIp = session.dstIpBytes,
            dstIp = session.srcIpBytes,
            srcPort = session.key.dstPort,
            dstPort = session.key.srcPort,
            seqNumber = session.serverSeq,
            ackNumber = session.clientNextSeq,
            flags = PacketUtils.TCP_ACK,
            identification = ipIdGenerator.getAndIncrement() and 0xFFFF,
        )
        scheduleDownlinkWrite(packet, delayMs)
    }

    private fun sendTcpFinAckToTun(session: TcpSession) {
        val seq = session.serverSeq
        session.serverSeq = (session.serverSeq + 1) and 0xFFFFFFFFL
        val packet = PacketUtils.buildTcpPacket(
            srcIp = session.dstIpBytes,
            dstIp = session.srcIpBytes,
            srcPort = session.key.dstPort,
            dstPort = session.key.srcPort,
            seqNumber = seq,
            ackNumber = session.clientNextSeq,
            flags = PacketUtils.TCP_FIN or PacketUtils.TCP_ACK,
            identification = ipIdGenerator.getAndIncrement() and 0xFFFF,
        )
        scheduleDownlinkWrite(packet, 0L)
    }

    private fun sendTcpResetToTun(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        seq: Long,
        ack: Long,
    ) {
        val packet = PacketUtils.buildTcpPacket(
            srcIp = dstIp,
            dstIp = srcIp,
            srcPort = dstPort,
            dstPort = srcPort,
            seqNumber = seq,
            ackNumber = ack,
            flags = PacketUtils.TCP_RST or PacketUtils.TCP_ACK,
            identification = ipIdGenerator.getAndIncrement() and 0xFFFF,
        )
        scheduleDownlinkWrite(packet, 0L)
    }

    private fun scheduleDownlinkWrite(packet: ByteArray, delayMs: Long) {
        scheduleOnQueue(downlinkQueue, delayMs) {
            writeToTun(packet)
        }
    }

    @Synchronized
    private fun writeToTun(packet: ByteArray) {
        if (!running.get()) return
        try {
            tunOutput?.write(packet)
        } catch (e: Exception) {
            if (running.get()) {
                Log.w(TAG, "TUN write error: ${e.message}")
            }
        }
    }

    private fun scheduleOnQueue(queue: DelayQueue<DelayedAction>, delayMs: Long, action: () -> Unit) {
        if (delayMs <= 0L) {
            action()
        } else {
            val targetNanos = System.nanoTime() + delayMs * 1_000_000L
            queue.offer(DelayedAction(targetNanos, actionSequence.incrementAndGet(), action))
        }
    }

    private fun runDelayWorker(queue: DelayQueue<DelayedAction>) {
        while (running.get()) {
            try {
                val item = queue.poll(50L, java.util.concurrent.TimeUnit.MILLISECONDS)
                item?.action?.invoke()
            } catch (_: InterruptedException) {
                if (!running.get()) break
            } catch (e: Exception) {
                Log.w(TAG, "Delay worker error: ${e.message}")
            }
        }
    }

    private fun enqueueSelectorTask(task: () -> Unit) {
        synchronized(selectorTaskLock) {
            pendingSelectorTasks.addLast(task)
        }
        selector?.wakeup()
    }

    private fun closeUdpSession(key: SessionKey) {
        udpSessions.remove(key)?.let { session ->
            runCatching { session.channel.close() }
        }
    }

    private fun closeTcpSession(key: SessionKey) {
        tcpSessions.remove(key)?.let { session ->
            runCatching { session.channel.close() }
        }
    }

    private fun cleanupIdleSessions() {
        val now = System.currentTimeMillis()
        udpSessions.entries.removeIf { (key, session) ->
            val expired = now - session.lastActiveMs > SESSION_IDLE_TIMEOUT_MS
            if (expired) runCatching { session.channel.close() }
            expired
        }
        tcpSessions.entries.removeIf { (key, session) ->
            val expired = now - session.lastActiveMs > SESSION_IDLE_TIMEOUT_MS
            if (expired) runCatching { session.channel.close() }
            expired
        }
    }

    private fun recordFlow(
        protocol: String,
        direction: String,
        endpoint: String,
        sizeBytes: Int,
        injectedDelayMs: Int,
        dropped: Boolean,
    ) {
        if (!dropped) {
            intervalDelaySumMs.addAndGet(injectedDelayMs.toLong())
            intervalDelaySamples.incrementAndGet()
        }
        val entry = PacketFlowEntry(
            id = flowIdGenerator.incrementAndGet(),
            timestampMillis = System.currentTimeMillis(),
            protocol = protocol,
            direction = direction,
            endpoint = endpoint,
            sizeBytes = sizeBytes,
            injectedDelayMs = injectedDelayMs,
            dropped = dropped,
        )
        synchronized(flowLock) {
            if (recentFlowsBuffer.size >= MAX_FLOW_ENTRIES) {
                recentFlowsBuffer.removeFirst()
            }
            recentFlowsBuffer.addLast(entry)
        }
    }
}
