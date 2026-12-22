package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.monitoring.HanMonitoringHolder
import com.example.monitoring.Phase1Formatters
import com.example.monitoring.Phase1MonitoringState
import com.example.widget.HanWidgetIntents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Optional, user-initiated foreground service keeping HAN Phase 1 real-time network
 * monitoring active when the app is not visible.
 *
 * Uses `specialUse` foregroundServiceType for continuous user-initiated connectivity
 * monitoring, shares the single [HanMonitoringHolder] engine instance to avoid duplicate
 * monitoring loops, and exposes an explicit Stop action inside its notification.
 */
class NetworkMonitoringService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel(this)
        if (intent?.action == ACTION_STOP) {
            stopMonitoringAndSelf()
            return START_NOT_STICKY
        }

        val engine = HanMonitoringHolder.getEngine(applicationContext)
        val initialNotification = buildNotification(this, engine.state.value)
        val startedForeground = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    initialNotification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, initialNotification)
            }
            true
        }.getOrDefault(false)

        if (!startedForeground) {
            stopSelf()
            return START_NOT_STICKY
        }

        HanMonitoringHolder.setNotificationCallback { state ->
            updateNotificationSafely(state)
        }

        com.example.alerts.BackgroundMonitoringManager.isForegroundServiceRunning = true
        serviceScope.launch {
            engine.start()
        }

        return START_STICKY
    }

    override fun onDestroy() {
        com.example.alerts.BackgroundMonitoringManager.isForegroundServiceRunning = false
        HanMonitoringHolder.setNotificationCallback(null)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopMonitoringAndSelf() {
        HanMonitoringHolder.setNotificationCallback(null)
        val engine = HanMonitoringHolder.getEngine(applicationContext)
        serviceScope.launch {
            runCatching { engine.stop() }
            withContext(Dispatchers.Main.immediate) {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf()
            }
        }
    }

    private fun updateNotificationSafely(state: Phase1MonitoringState) {
        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        if (!canNotify) return
        val notification = buildNotification(applicationContext, state)
        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "han_live_monitoring_channel"
        const val NOTIFICATION_ID = 4102
        const val ACTION_START = "com.example.han.monitoring.ACTION_START"
        const val ACTION_STOP = "com.example.han.monitoring.ACTION_STOP"

        fun start(context: Context) {
            val intent = Intent(context, NetworkMonitoringService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, NetworkMonitoringService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
        }

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "HAN Live Network Monitoring",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows live connection status and traffic rates while background monitoring is enabled."
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }

        private fun buildNotification(context: Context, state: Phase1MonitoringState): Notification {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(HanWidgetIntents.EXTRA_NAV_DESTINATION, HanWidgetIntents.DEST_DASHBOARD)
            }
            val openPending = PendingIntent.getActivity(
                context,
                41020,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val stopIntent = Intent(context, NetworkMonitoringService::class.java).apply {
                action = ACTION_STOP
            }
            val stopPending = PendingIntent.getService(
                context,
                41021,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val conn = state.connectionState
            val title = "${conn.networkTypeLabel} • ${conn.internetAvailability.label}"
            val dl = Phase1Formatters.formatBytesPerSecond(
                state.trafficRate.downloadBytesPerSec,
                state.trafficRate.isDeviceTrafficSupported
            )
            val ul = Phase1Formatters.formatBytesPerSecond(
                state.trafficRate.uploadBytesPerSec,
                state.trafficRate.isDeviceTrafficSupported
            )
            val uptime = Phase1Formatters.formatDurationHms(state.uptime.currentStateDurationMs)
            val content = "↓ $dl  ↑ $ul  •  $uptime"

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_han_widget_logo)
                .setContentTitle(title)
                .setContentText(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(openPending)
                .addAction(0, "Stop", stopPending)
                .build()
        }
    }
}
