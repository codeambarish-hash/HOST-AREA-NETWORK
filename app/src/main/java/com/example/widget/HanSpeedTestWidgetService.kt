package com.example.widget

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Short-lived user-initiated foreground service (dataSync type) that runs the genuine
 * 8-second download + 8-second upload speed test directly from a home screen widget tap
 * without keeping any permanent background service running.
 *
 * Immediately stops itself once the measurement finishes and Room + widgets are updated.
 */
class HanSpeedTestWidgetService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = HanWidgetNotificationHelper.buildOngoingSpeedTestNotification(
            context = this,
            statusText = "Measuring network speed…"
        )
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    HanWidgetNotificationHelper.NOTIFICATION_ID_SPEED_TEST,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(
                    HanWidgetNotificationHelper.NOTIFICATION_ID_SPEED_TEST,
                    notification
                )
            }
        }

        if (!isRunning.compareAndSet(false, true)) {
            return START_NOT_STICKY
        }

        serviceScope.launch {
            try {
                HanWidgetSpeedTestRunner.executeAndPersist(
                    context = applicationContext,
                    showToast = true,
                    onPhaseUpdate = { phaseText ->
                        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            ContextCompat.checkSelfPermission(
                                applicationContext,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                        if (canNotify) {
                            val updated = HanWidgetNotificationHelper.buildOngoingSpeedTestNotification(
                                applicationContext,
                                phaseText
                            )
                            runCatching {
                                NotificationManagerCompat.from(applicationContext).notify(
                                    HanWidgetNotificationHelper.NOTIFICATION_ID_SPEED_TEST,
                                    updated
                                )
                            }
                        }
                    }
                )
            } finally {
                isRunning.set(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        HanWidgetPreferences(applicationContext).apply {
            isSpeedTestRunning = false
            lastSpeedTestStatusMessage = "Test interrupted"
        }
        isRunning.set(false)
        serviceScope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private val isRunning = AtomicBoolean(false)
    }
}
