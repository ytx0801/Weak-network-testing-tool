package com.example.data.probe

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class PingSample(
    val sequence: Int,
    val rttMs: Int?,
    val success: Boolean,
    val error: String? = null,
)

data class PingBatchResult(
    val host: String,
    val port: Int,
    val samples: List<PingSample>,
    val avgRttMs: Int,
    val minRttMs: Int,
    val maxRttMs: Int,
    val jitterMs: Int,
    val lossPercent: Float,
)

data class HttpTimingResult(
    val url: String,
    val statusCode: Int?,
    val dnsMs: Long,
    val tcpConnectMs: Long,
    val tlsMs: Long,
    val ttfbMs: Long,
    val downloadMs: Long,
    val totalMs: Long,
    val bytesRead: Long,
    val throughputKbps: Float,
    val error: String? = null,
)

class NetworkProbeRunner {
    suspend fun runTcpPingBatch(
        rawTarget: String,
        rounds: Int = 10,
        timeoutMs: Int = 4000,
        onSample: (PingSample) -> Unit = {},
    ): PingBatchResult = withContext(Dispatchers.IO) {
        val (host, port) = parseHostAndPort(rawTarget)
        val samples = mutableListOf<PingSample>()

        for (seq in 1..rounds) {
            val startNs = System.nanoTime()
            val sample = try {
                val addr = InetAddress.getByName(host)
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(addr, port), timeoutMs)
                }
                val rtt = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
                PingSample(sequence = seq, rttMs = rtt, success = true)
            } catch (e: Exception) {
                PingSample(sequence = seq, rttMs = null, success = false, error = e.message ?: "Timeout")
            }
            samples.add(sample)
            withContext(Dispatchers.Main) { onSample(sample) }
            if (seq < rounds) delay(150L)
        }

        val successfulRtts = samples.mapNotNull { it.rttMs }
        val minRtt = successfulRtts.minOrNull() ?: 0
        val maxRtt = successfulRtts.maxOrNull() ?: 0
        val avgRtt = if (successfulRtts.isEmpty()) 0 else successfulRtts.sum() / successfulRtts.size
        val jitter = if (successfulRtts.size >= 2) {
            val diffs = successfulRtts.zipWithNext { a, b -> abs(a - b) }
            diffs.sum() / diffs.size
        } else {
            0
        }
        val lostCount = samples.count { !it.success }
        val lossPercent = (lostCount.toFloat() / rounds.toFloat()) * 100f

        PingBatchResult(
            host = host,
            port = port,
            samples = samples,
            avgRttMs = avgRtt,
            minRttMs = minRtt,
            maxRttMs = maxRtt,
            jitterMs = jitter,
            lossPercent = lossPercent,
        )
    }

    suspend fun runHttpTimingTest(rawUrl: String): HttpTimingResult = withContext(Dispatchers.IO) {
        val url = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
            rawUrl.trim()
        } else {
            "https://${rawUrl.trim()}"
        }

        var callStartNs = 0L
        var dnsStartNs = 0L
        var dnsEndNs = 0L
        var connectStartNs = 0L
        var connectEndNs = 0L
        var tlsStartNs = 0L
        var tlsEndNs = 0L
        var requestEndNs = 0L
        var responseStartNs = 0L
        var responseEndNs = 0L

        val listener = object : EventListener() {
            override fun callStart(call: Call) { callStartNs = System.nanoTime() }
            override fun dnsStart(call: Call, domainName: String) { dnsStartNs = System.nanoTime() }
            override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
                dnsEndNs = System.nanoTime()
            }
            override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: java.net.Proxy) {
                connectStartNs = System.nanoTime()
            }
            override fun secureConnectStart(call: Call) { tlsStartNs = System.nanoTime() }
            override fun secureConnectEnd(call: Call, handshake: okhttp3.Handshake?) {
                tlsEndNs = System.nanoTime()
            }
            override fun connectEnd(
                call: Call,
                inetSocketAddress: InetSocketAddress,
                proxy: java.net.Proxy,
                protocol: okhttp3.Protocol?,
            ) {
                connectEndNs = System.nanoTime()
            }
            override fun requestHeadersEnd(call: Call, request: Request) { requestEndNs = System.nanoTime() }
            override fun responseHeadersStart(call: Call) { responseStartNs = System.nanoTime() }
            override fun callEnd(call: Call) { responseEndNs = System.nanoTime() }
            override fun callFailed(call: Call, ioe: IOException) { responseEndNs = System.nanoTime() }
        }

        val client = OkHttpClient.Builder()
            .eventListener(listener)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        try {
            val request = Request.Builder()
                .url(url)
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(request).execute().use { response ->
                val bodyBytes = response.body?.bytes() ?: ByteArray(0)
                if (responseEndNs == 0L) responseEndNs = System.nanoTime()

                val dnsMs = elapsedMs(dnsStartNs, dnsEndNs)
                val tlsMs = elapsedMs(tlsStartNs, tlsEndNs)
                val rawConnectMs = elapsedMs(connectStartNs, connectEndNs)
                val tcpConnectMs = maxOf(0L, rawConnectMs - tlsMs)
                val ttfbMs = elapsedMs(requestEndNs, responseStartNs)
                val downloadMs = elapsedMs(responseStartNs, responseEndNs)
                val totalMs = elapsedMs(callStartNs, responseEndNs).coerceAtLeast(1L)
                val kbps = (bodyBytes.size * 8f) / totalMs.toFloat()

                HttpTimingResult(
                    url = url,
                    statusCode = response.code,
                    dnsMs = dnsMs,
                    tcpConnectMs = tcpConnectMs,
                    tlsMs = tlsMs,
                    ttfbMs = ttfbMs,
                    downloadMs = downloadMs,
                    totalMs = totalMs,
                    bytesRead = bodyBytes.size.toLong(),
                    throughputKbps = kbps,
                )
            }
        } catch (e: Exception) {
            val totalMs = if (callStartNs > 0L) elapsedMs(callStartNs, System.nanoTime()) else 0L
            HttpTimingResult(
                url = url,
                statusCode = null,
                dnsMs = elapsedMs(dnsStartNs, dnsEndNs),
                tcpConnectMs = 0L,
                tlsMs = 0L,
                ttfbMs = 0L,
                downloadMs = 0L,
                totalMs = totalMs,
                bytesRead = 0L,
                throughputKbps = 0f,
                error = e.message ?: "请求失败",
            )
        }
    }

    private fun elapsedMs(startNs: Long, endNs: Long): Long {
        if (startNs <= 0L || endNs <= startNs) return 0L
        return (endNs - startNs) / 1_000_000L
    }

    private fun parseHostAndPort(rawTarget: String): Pair<String, Int> {
        val cleaned = rawTarget.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
        val isHttps = rawTarget.trim().startsWith("https://")
        val defaultPort = if (isHttps || !rawTarget.trim().startsWith("http://")) 443 else 80
        return if (cleaned.contains(":")) {
            val parts = cleaned.split(":")
            val host = parts[0].ifBlank { "1.1.1.1" }
            val port = parts.getOrNull(1)?.toIntOrNull() ?: defaultPort
            host to port
        } else {
            cleaned.ifBlank { "1.1.1.1" } to defaultPort
        }
    }
}
