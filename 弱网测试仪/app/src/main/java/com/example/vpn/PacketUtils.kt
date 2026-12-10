package com.example.vpn

import java.nio.ByteBuffer
import kotlin.math.min

object PacketUtils {
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17

    const val TCP_FIN = 0x01
    const val TCP_SYN = 0x02
    const val TCP_RST = 0x04
    const val TCP_PSH = 0x08
    const val TCP_ACK = 0x10

    data class Ip4Header(
        val version: Int,
        val headerLength: Int,
        val totalLength: Int,
        val identification: Int,
        val protocol: Int,
        val srcIp: ByteArray,
        val dstIp: ByteArray,
    ) {
        val srcIpString: String get() = ipToString(srcIp)
        val dstIpString: String get() = ipToString(dstIp)
    }

    data class UdpHeader(
        val srcPort: Int,
        val dstPort: Int,
        val length: Int,
        val payloadOffset: Int,
        val payloadLength: Int,
    )

    data class TcpHeader(
        val srcPort: Int,
        val dstPort: Int,
        val seqNumber: Long,
        val ackNumber: Long,
        val headerLength: Int,
        val flags: Int,
        val windowSize: Int,
        val payloadOffset: Int,
        val payloadLength: Int,
    ) {
        val isSyn: Boolean get() = (flags and TCP_SYN) != 0
        val isAck: Boolean get() = (flags and TCP_ACK) != 0
        val isFin: Boolean get() = (flags and TCP_FIN) != 0
        val isRst: Boolean get() = (flags and TCP_RST) != 0
        val isPsh: Boolean get() = (flags and TCP_PSH) != 0
    }

    fun getIpVersion(packet: ByteArray, length: Int): Int {
        if (length < 1) return -1
        return (packet[0].toInt() ushr 4) and 0x0F
    }

    fun parseIp4Header(packet: ByteArray, length: Int): Ip4Header? {
        if (length < 20) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl) return null

        val totalLength = ((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF)
        val effectiveLen = min(length, totalLength)
        if (effectiveLen < ihl) return null

        val identification = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
        val protocol = packet[9].toInt() and 0xFF
        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)

        return Ip4Header(
            version = version,
            headerLength = ihl,
            totalLength = effectiveLen,
            identification = identification,
            protocol = protocol,
            srcIp = srcIp,
            dstIp = dstIp,
        )
    }

    fun parseUdpHeader(packet: ByteArray, ipHeader: Ip4Header): UdpHeader? {
        val offset = ipHeader.headerLength
        if (ipHeader.totalLength < offset + 8) return null
        val srcPort = ((packet[offset].toInt() and 0xFF) shl 8) or (packet[offset + 1].toInt() and 0xFF)
        val dstPort = ((packet[offset + 2].toInt() and 0xFF) shl 8) or (packet[offset + 3].toInt() and 0xFF)
        val udpLen = ((packet[offset + 4].toInt() and 0xFF) shl 8) or (packet[offset + 5].toInt() and 0xFF)
        val payloadOffset = offset + 8
        val payloadLength = min(ipHeader.totalLength - payloadOffset, maxOf(0, udpLen - 8))
        return UdpHeader(
            srcPort = srcPort,
            dstPort = dstPort,
            length = udpLen,
            payloadOffset = payloadOffset,
            payloadLength = payloadLength,
        )
    }

    fun parseTcpHeader(packet: ByteArray, ipHeader: Ip4Header): TcpHeader? {
        val offset = ipHeader.headerLength
        if (ipHeader.totalLength < offset + 20) return null

        val srcPort = ((packet[offset].toInt() and 0xFF) shl 8) or (packet[offset + 1].toInt() and 0xFF)
        val dstPort = ((packet[offset + 2].toInt() and 0xFF) shl 8) or (packet[offset + 3].toInt() and 0xFF)
        val seq = readUnsignedInt(packet, offset + 4)
        val ack = readUnsignedInt(packet, offset + 8)
        val dataOffset = ((packet[offset + 12].toInt() ushr 4) and 0x0F) * 4
        if (dataOffset < 20 || ipHeader.totalLength < offset + dataOffset) return null

        val flags = packet[offset + 13].toInt() and 0x3F
        val window = ((packet[offset + 14].toInt() and 0xFF) shl 8) or (packet[offset + 15].toInt() and 0xFF)
        val payloadOffset = offset + dataOffset
        val payloadLength = maxOf(0, ipHeader.totalLength - payloadOffset)

        return TcpHeader(
            srcPort = srcPort,
            dstPort = dstPort,
            seqNumber = seq,
            ackNumber = ack,
            headerLength = dataOffset,
            flags = flags,
            windowSize = window,
            payloadOffset = payloadOffset,
            payloadLength = payloadLength,
        )
    }

    fun buildUdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
        payloadLength: Int = payload.size,
        identification: Int = 1,
    ): ByteArray {
        val ipLen = 20
        val udpLen = 8 + payloadLength
        val totalLen = ipLen + udpLen
        val packet = ByteArray(totalLen)
        val buf = ByteBuffer.wrap(packet)

        // IPv4 header
        buf.put(0x45.toByte())
        buf.put(0x00.toByte())
        buf.putShort(totalLen.toShort())
        buf.putShort(identification.toShort())
        buf.putShort(0x4000.toShort()) // Don't fragment
        buf.put(64.toByte()) // TTL
        buf.put(PROTO_UDP.toByte())
        buf.putShort(0.toShort()) // IP checksum placeholder
        buf.put(srcIp, 0, 4)
        buf.put(dstIp, 0, 4)

        // UDP header
        buf.putShort(srcPort.toShort())
        buf.putShort(dstPort.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0.toShort()) // UDP checksum placeholder
        if (payloadLength > 0) {
            buf.put(payload, 0, payloadLength)
        }

        val ipChecksum = computeChecksum(packet, 0, ipLen)
        packet[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        packet[11] = (ipChecksum and 0xFF).toByte()

        val udpChecksum = computeTransportChecksum(srcIp, dstIp, PROTO_UDP, packet, ipLen, udpLen)
        packet[ipLen + 6] = ((udpChecksum ushr 8) and 0xFF).toByte()
        packet[ipLen + 7] = (udpChecksum and 0xFF).toByte()

        return packet
    }

    fun buildTcpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        seqNumber: Long,
        ackNumber: Long,
        flags: Int,
        windowSize: Int = 65535,
        payload: ByteArray = ByteArray(0),
        payloadLength: Int = payload.size,
        identification: Int = 1,
    ): ByteArray {
        val ipLen = 20
        val tcpLen = 20 + payloadLength
        val totalLen = ipLen + tcpLen
        val packet = ByteArray(totalLen)
        val buf = ByteBuffer.wrap(packet)

        // IPv4 header
        buf.put(0x45.toByte())
        buf.put(0x00.toByte())
        buf.putShort(totalLen.toShort())
        buf.putShort(identification.toShort())
        buf.putShort(0x4000.toShort()) // Don't fragment
        buf.put(64.toByte())
        buf.put(PROTO_TCP.toByte())
        buf.putShort(0.toShort())
        buf.put(srcIp, 0, 4)
        buf.put(dstIp, 0, 4)

        // TCP header (20 bytes)
        buf.putShort(srcPort.toShort())
        buf.putShort(dstPort.toShort())
        buf.putInt((seqNumber and 0xFFFFFFFFL).toInt())
        buf.putInt((ackNumber and 0xFFFFFFFFL).toInt())
        buf.put((5 shl 4).toByte()) // Data offset = 5 (20 bytes)
        buf.put((flags and 0x3F).toByte())
        buf.putShort((windowSize and 0xFFFF).toShort())
        buf.putShort(0.toShort()) // TCP checksum placeholder
        buf.putShort(0.toShort()) // Urgent pointer

        if (payloadLength > 0) {
            buf.put(payload, 0, payloadLength)
        }

        val ipChecksum = computeChecksum(packet, 0, ipLen)
        packet[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        packet[11] = (ipChecksum and 0xFF).toByte()

        val tcpChecksum = computeTransportChecksum(srcIp, dstIp, PROTO_TCP, packet, ipLen, tcpLen)
        packet[ipLen + 16] = ((tcpChecksum ushr 8) and 0xFF).toByte()
        packet[ipLen + 17] = (tcpChecksum and 0xFF).toByte()

        return packet
    }

    fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFFL).toInt()
    }

    fun computeTransportChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        protocol: Int,
        packet: ByteArray,
        transportOffset: Int,
        transportLength: Int,
    ): Int {
        var sum = 0L
        // Pseudo-header: srcIp (4), dstIp (4), zero+proto (2), length (2)
        sum += ((srcIp[0].toInt() and 0xFF) shl 8) or (srcIp[1].toInt() and 0xFF)
        sum += ((srcIp[2].toInt() and 0xFF) shl 8) or (srcIp[3].toInt() and 0xFF)
        sum += ((dstIp[0].toInt() and 0xFF) shl 8) or (dstIp[1].toInt() and 0xFF)
        sum += ((dstIp[2].toInt() and 0xFF) shl 8) or (dstIp[3].toInt() and 0xFF)
        sum += protocol and 0xFF
        sum += transportLength and 0xFFFF

        var i = transportOffset
        val end = transportOffset + transportLength
        while (i + 1 < end) {
            val word = ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (packet[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        val result = (sum.inv() and 0xFFFFL).toInt()
        return if (protocol == PROTO_UDP && result == 0) 0xFFFF else result
    }

    fun verifyTransportChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        protocol: Int,
        packet: ByteArray,
        transportOffset: Int,
        transportLength: Int,
    ): Boolean {
        val computed = computeTransportChecksum(
            srcIp = srcIp,
            dstIp = dstIp,
            protocol = protocol,
            packet = packet,
            transportOffset = transportOffset,
            transportLength = transportLength,
        )
        return computed == 0 || (protocol == PROTO_UDP && computed == 0xFFFF)
    }

    fun ipToString(ip: ByteArray): String {
        if (ip.size < 4) return "0.0.0.0"
        return "${ip[0].toInt() and 0xFF}.${ip[1].toInt() and 0xFF}.${ip[2].toInt() and 0xFF}.${ip[3].toInt() and 0xFF}"
    }

    private fun readUnsignedInt(data: ByteArray, offset: Int): Long {
        return ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)
    }
}
