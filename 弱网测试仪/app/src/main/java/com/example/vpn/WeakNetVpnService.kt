package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WeakNetVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.example.vpn.ACTION_START"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP"
        private const val CHANNEL_ID = "weaknet_vpn_channel"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "WeakNetVpnService"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var notificationUpdateJob: Job? = null
    private var vpnInterface: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_STOP -> {
                stopVpnSession()
                START_NOT_STICKY
            }
            ACTION_START, null -> {
                startVpnSession()
                START_STICKY
            }
            else -> START_NOT_STICKY
        }
    }

    override fun onRevoke() {
        stopVpnSession()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpnSession()
        super.onDestroy()
    }

    private fun startVpnSession() {
        createNotificationChannel()
        val initialNotification = buildNotification("正在初始化本地弱网通道...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        try {
            vpnInterface?.close()
            val config = WeakNetEngine.config.value
            val builder = Builder()
                .setSession(getString(R.string.app_name))
                .setMtu(config.mtu.coerceIn(1200, 1500))
                .addAddress("10.88.0.1", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("8.8.8.8")
                .addDnsServer("1.1.1.1")

            if (config.blockIpv6) {
                runCatching {
                    builder.addAddress("fd00:88::1", 128)
                    builder.addRoute("::", 0)
                }
            }

            if (config.allowedPackages.isNotEmpty()) {
                config.allowedPackages.forEach { pkg ->
                    try {
                        builder.addAllowedApplication(pkg)
                    } catch (e: PackageManager.NameNotFoundException) {
                        Log.w(TAG, "Package not found for allowlist: $pkg")
                    }
                }
            }

            val pfd = builder.establish()
            if (pfd == null) {
                Log.e(TAG, "VpnService.Builder.establish() returned null")
                stopVpnSession()
                return
            }
            vpnInterface = pfd
            WeakNetEngine.start(this, pfd)

            notificationUpdateJob?.cancel()
            notificationUpdateJob = serviceScope.launch {
                val nm = getSystemService(NotificationManager::class.java)
                while (isActive && WeakNetEngine.telemetry.value.isRunning) {
                    val cfg = WeakNetEngine.config.value
                    val stats = WeakNetEngine.telemetry.value
                    val text = "${cfg.profileName} · RTT ~${cfg.estimatedRttMs}ms · 丢包 ${cfg.downlinkLossPercent.toInt()}% · ↓${formatRate(stats.downlinkBytesPerSec)}"
                    nm.notify(NOTIFICATION_ID, buildNotification(text))
                    delay(2000L)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to establish VPN", e)
            stopVpnSession()
        }
    }

    private fun stopVpnSession() {
        notificationUpdateJob?.cancel()
        notificationUpdateJob = null
        WeakNetEngine.stop()
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.vpn_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, WeakNetVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle(getString(R.string.vpn_notif_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.vpn_notif_stop), stopIntent)
            .build()
    }

    private fun formatRate(bytesPerSec: Long): String {
        return when {
            bytesPerSec < 1024 -> "${bytesPerSec}B/s"
            bytesPerSec < 1024 * 1024 -> "${bytesPerSec / 1024}KB/s"
            else -> String.format("%.1fMB/s", bytesPerSec / (1024f * 1024f))
        }
    }
}
