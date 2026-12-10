package com.example

import com.example.model.NetworkConditionConfig
import com.example.vpn.PacketUtils
import com.example.vpn.TokenBucket
import com.example.vpn.TrafficConditioner
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class WeakNetEngineUnitTest {

    @Test
    fun `build and parse udp packet preserves headers and checksums`() {
        val srcIp = byteArrayOf(10, 88, 0, 1)
        val dstIp = byteArrayOf(8, 8, 8, 8)
        val payload = "hello-dns".toByteArray()

        val packet = PacketUtils.buildUdpPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = 54321,
            dstPort = 53,
            payload = payload,
            identification = 42,
        )

        val ipHeader = PacketUtils.parseIp4Header(packet, packet.size)
        assertNotNull(ipHeader)
        assertEquals(PacketUtils.PROTO_UDP, ipHeader!!.protocol)
        assertArrayEquals(srcIp, ipHeader.srcIp)
        assertArrayEquals(dstIp, ipHeader.dstIp)
        assertEquals(0, PacketUtils.computeChecksum(packet, 0, ipHeader.headerLength))

        val udpHeader = PacketUtils.parseUdpHeader(packet, ipHeader)
        assertNotNull(udpHeader)
        assertEquals(54321, udpHeader!!.srcPort)
        assertEquals(53, udpHeader.dstPort)
        assertEquals(payload.size, udpHeader.payloadLength)
        assertTrue(
            PacketUtils.verifyTransportChecksum(
                srcIp,
                dstIp,
                PacketUtils.PROTO_UDP,
                packet,
                ipHeader.headerLength,
                udpHeader.length,
            ),
        )
    }

    @Test
    fun `build and parse tcp syn ack packet preserves sequence and flags`() {
        val srcIp = byteArrayOf(1, 1, 1, 1)
        val dstIp = byteArrayOf(10, 88, 0, 1)
        val payload = "HTTP/1.1 200 OK".toByteArray()

        val packet = PacketUtils.buildTcpPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = 443,
            dstPort = 49152,
            seqNumber = 1000L,
            ackNumber = 2001L,
            flags = PacketUtils.TCP_PSH or PacketUtils.TCP_ACK,
            payload = payload,
        )

        val ipHeader = PacketUtils.parseIp4Header(packet, packet.size)!!
        val tcpHeader = PacketUtils.parseTcpHeader(packet, ipHeader)!!
        assertEquals(443, tcpHeader.srcPort)
        assertEquals(49152, tcpHeader.dstPort)
        assertEquals(1000L, tcpHeader.seqNumber)
        assertEquals(2001L, tcpHeader.ackNumber)
        assertTrue(tcpHeader.isAck)
        assertTrue(tcpHeader.isPsh)
        assertFalse(tcpHeader.isSyn)
        assertEquals(payload.size, tcpHeader.payloadLength)
        assertTrue(
            PacketUtils.verifyTransportChecksum(
                srcIp,
                dstIp,
                PacketUtils.PROTO_TCP,
                packet,
                ipHeader.headerLength,
                packet.size - ipHeader.headerLength,
            ),
        )
    }

    @Test
    fun `traffic conditioner enforces loss boundaries and delay jitter`() {
        val conditioner = TrafficConditioner(Random(1234))
        val zeroLoss = NetworkConditionConfig(uplinkLossPercent = 0f, downlinkLossPercent = 0f)
        val fullLoss = NetworkConditionConfig(uplinkLossPercent = 100f, downlinkLossPercent = 100f)

        repeat(50) {
            assertFalse(conditioner.shouldDrop(zeroLoss, isUplink = true))
            assertTrue(conditioner.shouldDrop(fullLoss, isUplink = false))
        }

        val delayCfg = NetworkConditionConfig(
            downlinkDelayMs = 200,
            jitterMs = 50,
            dnsDelayMs = 100,
        )
        repeat(30) {
            val d = conditioner.computeDelayMs(delayCfg, isUplink = false, packetBytes = 100, isDns = true)
            assertTrue("Expected delay within [250, 350], got $d", d in 250L..350L)
        }
    }

    @Test
    fun `token bucket rate limiter delays bursts exceeding capacity`() {
        val fakeTimeNs = 0L
        val bucket = TokenBucket { fakeTimeNs }
        // 80 Kbps = 10,000 bytes/sec, burst capacity = max(2*1500, 2500) = 3000 bytes
        val firstWait = bucket.reserveDelayMs(packetBytes = 1500, bandwidthKbps = 80)
        assertEquals(0L, firstWait)
        val secondWait = bucket.reserveDelayMs(packetBytes = 1500, bandwidthKbps = 80)
        assertEquals(0L, secondWait)

        // Third 1500B packet exceeds 3000B burst capacity and requires ~150ms throttling delay
        val thirdWait = bucket.reserveDelayMs(packetBytes = 1500, bandwidthKbps = 80)
        assertTrue("Expected positive throttling wait, got $thirdWait", thirdWait >= 140L)
    }
}
