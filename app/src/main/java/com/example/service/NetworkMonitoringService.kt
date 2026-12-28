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
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.alerts.BackgroundMonitoringManager
import com.example.monitoring.HanMonitoringHolder
import com.example.monitoring.Phase1Formatters
import com.example.monitoring.Phase1MonitoringState
import com.example.overlay.DynamicIslandOverlayController
import com.example.overlay.OverlayPermissionStatus
import com.example.overlay.OverlayPreferences
import com.example.overlay.OverlayStateResolver
import com.example.widget.HanWidgetIntents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Optional, user-initiated foreground service keeping HAN Phase 1 real-time network
 * monitoring active when the app is not visible, and hosting the Phase 11 system-level
 * Dynamic Island floating overlay when enabled and permitted.
 *
 * Uses `specialUse` foregroundServiceType for continuous user-initiated connectivity
 * monitoring, shares the single [HanMonitoringHolder] engine instance to avoid duplicate
 * monitoring loops or duplicate windows, and exposes an explicit Stop action inside both
 * the notification and expanded overlay.
 */
class NetworkMonitoringService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var overlayPrefs: OverlayPreferences
    private lateinit var overlayController: DynamicIslandOverlayController
    private var overlayObserverJob: Job? = null

    @Volatile
    private var lastOverlayAttached: Boolean = false

    @Volatile
    private var isInForeground: Boolean = false

    override fun onCreate() {
        super.onCreate()
        overlayPrefs = OverlayPreferences(applicationContext)
        overlayController = DynamicIslandOverlayController(
            context = applicationContext,
            onStopMonitoringRequested = { stopMonitoringAndSelf() },
            onAttachmentChanged = { attached ->
                if (lastOverlayAttached != attached) {
                    lastOverlayAttached = attached
                    val enabled = overlayPrefs.isOverlayEnabled()
                    val permissionGranted =
                        OverlayStateResolver.checkPermission(applicationContext) == OverlayPermissionStatus.GRANTED
                    HanMonitoringHolder.refreshOverlayState(
                        context = applicationContext,
                        isOverlayEnabled = enabled,
                        isOverlayVisible = attached,
                        isUsingNotificationFallback = enabled && !permissionGranted
                    )
                }
            }
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel(this)
        when (intent?.action) {
            ACTION_STOP -> {
                stopMonitoringAndSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_OVERLAY -> {
                overlayPrefs.setPendingEnableAfterGrant(false)
                overlayPrefs.setUserExplicitlyDisabled(true)
                overlayPrefs.setOverlayEnabled(false)
                if (!BackgroundMonitoringManager.isForegroundServiceRunning) {
                    overlayController.detach()
                    HanMonitoringHolder.refreshOverlayState(
                        context = applicationContext,
                        isOverlayEnabled = false,
                        isOverlayVisible = false,
                        isUsingNotificationFallback = false
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }
                serviceScope.launch(Dispatchers.Main.immediate) {
                    overlayController.detach()
                    HanMonitoringHolder.refreshOverlayState(
                        context = applicationContext,
                        isOverlayEnabled = false,
                        isOverlayVisible = false,
                        isUsingNotificationFallback = false
                    )
                }
                updateNotificationSafely(HanMonitoringHolder.getEngine(applicationContext).state.value)
                return START_STICKY
            }
            ACTION_START_OVERLAY -> {
                overlayPrefs.setPendingEnableAfterGrant(false)
                overlayPrefs.setUserExplicitlyDisabled(false)
                overlayPrefs.setOverlayEnabled(true)
                if (isInForeground) {
                    val engine = HanMonitoringHolder.getEngine(applicationContext)
                    startOverlayObserverIfNeeded()
                    serviceScope.launch {
                        syncOverlayWithSnapshot()
                        engine.start()
                        syncOverlayWithSnapshot()
                    }
                    updateNotificationSafely(engine.state.value)
                    return START_STICKY
                }
            }
            ACTION_REFRESH_OVERLAY -> {
                if (!isInForeground) {
                    syncOverlayStateOnly()
                    stopSelf()
                    return START_NOT_STICKY
                }
                val engine = HanMonitoringHolder.getEngine(applicationContext)
                serviceScope.launch {
                    syncOverlayWithSnapshot()
                }
                updateNotificationSafely(engine.state.value)
                return START_STICKY
            }
        }

        val engine = HanMonitoringHolder.getEngine(applicationContext)
        val usingFallback = isUsingNotificationFallback()
        val initialNotification = buildNotification(this, engine.state.value, usingFallback)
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
        }.getOrElse { error ->
            Log.w(TAG, "Failed to start foreground monitoring service", error)
            false
        }

        val startedAsPlainService = intent?.getBooleanExtra(EXTRA_PLAIN_SERVICE_START, false) == true
        if (!startedForeground && !startedAsPlainService) {
            isInForeground = false
            BackgroundMonitoringManager.isForegroundServiceRunning = false
            stopSelf()
            return START_NOT_STICKY
        }

        isInForeground = startedForeground
        BackgroundMonitoringManager.isForegroundServiceRunning = startedForeground

        HanMonitoringHolder.setNotificationCallback { state ->
            updateNotificationSafely(state)
        }

        startOverlayObserverIfNeeded()
        serviceScope.launch {
            // Attach the floating capsule right away before waiting on engine Room session insert
            syncOverlayWithSnapshot()
            engine.start()
            syncOverlayWithSnapshot()
        }

        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::overlayController.isInitialized) {
            overlayController.repositionOnConfigChange()
        }
    }

    override fun onDestroy() {
        overlayObserverJob?.cancel()
        overlayObserverJob = null
        if (::overlayController.isInitialized) {
            overlayController.detach()
        }
        isInForeground = false
        BackgroundMonitoringManager.isForegroundServiceRunning = false
        HanMonitoringHolder.setNotificationCallback(null)
        if (::overlayPrefs.isInitialized) {
            HanMonitoringHolder.refreshOverlayState(
                context = applicationContext,
                isOverlayEnabled = overlayPrefs.isOverlayEnabled(),
                isOverlayVisible = false,
                isUsingNotificationFallback = false
            )
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startOverlayObserverIfNeeded() {
        if (overlayObserverJob?.isActive == true) return
        val engine = HanMonitoringHolder.getEngine(applicationContext)
        overlayObserverJob = serviceScope.launch {
            combine(
                engine.state,
                HanMonitoringHolder.latestNetworkSnapshot
            ) { _, _ -> Unit }.collect {
                syncOverlayWithSnapshot()
            }
        }
    }

    private suspend fun syncOverlayWithSnapshot() {
        val enabled = overlayPrefs.isOverlayEnabled()
        val permission = OverlayStateResolver.checkPermission(applicationContext)
        val inForeground = HanMonitoringHolder.getEngine(applicationContext).state.value.isAppInForeground
        val shouldShowOverlay = enabled && permission == OverlayPermissionStatus.GRANTED && !inForeground
        val fallback = enabled && permission != OverlayPermissionStatus.GRANTED

        val candidateSnapshot = HanMonitoringHolder.refreshOverlayState(
            context = applicationContext,
            isOverlayEnabled = enabled,
            isOverlayVisible = if (shouldShowOverlay) lastOverlayAttached else false,
            isUsingNotificationFallback = fallback
        )

        withContext(Dispatchers.Main.immediate) {
            val attached = if (shouldShowOverlay) {
                overlayController.attach(candidateSnapshot)
            } else {
                if (overlayController.isShowing()) {
                    overlayController.detach()
                }
                false
            }
            if (shouldShowOverlay && !attached) {
                Log.w(TAG, "Overlay permission granted but capsule failed to attach")
            }
            lastOverlayAttached = attached
            HanMonitoringHolder.refreshOverlayState(
                context = applicationContext,
                isOverlayEnabled = enabled,
                isOverlayVisible = attached,
                isUsingNotificationFallback = fallback
            )
        }

        if (fallback) {
            updateNotificationSafely(HanMonitoringHolder.getEngine(applicationContext).state.value)
        }
    }

    private fun syncOverlayStateOnly() {
        val enabled = overlayPrefs.isOverlayEnabled()
        val permission = OverlayStateResolver.checkPermission(applicationContext)
        HanMonitoringHolder.refreshOverlayState(
            context = applicationContext,
            isOverlayEnabled = enabled,
            isOverlayVisible = false,
            isUsingNotificationFallback = enabled && permission != OverlayPermissionStatus.GRANTED
        )
    }

    private fun isUsingNotificationFallback(): Boolean {
        val enabled = overlayPrefs.isOverlayEnabled()
        val permission = OverlayStateResolver.checkPermission(applicationContext)
        return enabled && permission != OverlayPermissionStatus.GRANTED
    }

    private fun stopMonitoringAndSelf() {
        overlayObserverJob?.cancel()
        overlayObserverJob = null
        overlayPrefs.setPendingEnableAfterGrant(false)
        overlayPrefs.setUserExplicitlyDisabled(true)
        overlayPrefs.setOverlayEnabled(false)
        HanMonitoringHolder.setNotificationCallback(null)
        val engine = HanMonitoringHolder.getEngine(applicationContext)
        serviceScope.launch {
            runCatching { engine.stop() }
                .onFailure { Log.w(TAG, "Error stopping monitoring engine", it) }
            withContext(Dispatchers.Main.immediate) {
                overlayController.detach()
                HanMonitoringHolder.refreshOverlayState(
                    context = applicationContext,
                    isOverlayEnabled = false,
                    isOverlayVisible = false,
                    isUsingNotificationFallback = false
                )
                isInForeground = false
                BackgroundMonitoringManager.isForegroundServiceRunning = false
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    .onFailure { Log.w(TAG, "Failed to stop foreground notification", it) }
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
        val notification = buildNotification(
            applicationContext,
            state,
            overlayFallback = isUsingNotificationFallback()
        )
        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
        }.onFailure {
            Log.w(TAG, "Failed to update monitoring notification", it)
        }
    }

    companion object {
        private const val TAG = "HanMonitoringService"
        const val CHANNEL_ID = "han_live_monitoring_channel"
        const val NOTIFICATION_ID = 4102
        const val ACTION_START = "com.example.han.monitoring.ACTION_START"
        const val ACTION_STOP = "com.example.han.monitoring.ACTION_STOP"
        const val ACTION_START_OVERLAY = "com.example.han.monitoring.ACTION_START_OVERLAY"
        const val ACTION_STOP_OVERLAY = "com.example.han.monitoring.ACTION_STOP_OVERLAY"
        const val ACTION_REFRESH_OVERLAY = "com.example.han.monitoring.ACTION_REFRESH_OVERLAY"
        private const val EXTRA_PLAIN_SERVICE_START = "com.example.han.monitoring.EXTRA_PLAIN_SERVICE_START"

        fun start(context: Context) {
            val intent = Intent(context, NetworkMonitoringService::class.java).apply {
                action = ACTION_START
            }
            if (BackgroundMonitoringManager.isForegroundServiceRunning) {
                val sent = runCatching { context.startService(intent) }
                    .onFailure { Log.w(TAG, "startService failed for running service", it) }
                    .isSuccess
                if (sent) return
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startOverlay(context: Context) {
            val intent = Intent(context, NetworkMonitoringService::class.java).apply {
                action = ACTION_START_OVERLAY
            }
            if (BackgroundMonitoringManager.isForegroundServiceRunning) {
                val sent = runCatching { context.startService(intent) }
                    .onFailure { Log.w(TAG, "startService failed for ACTION_START_OVERLAY", it) }
                    .isSuccess
                if (sent) return
            }
            val startedForeground = runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.onFailure {
                Log.w(TAG, "startForegroundService failed for overlay; trying plain startService", it)
            }.getOrDefault(false)
            if (!startedForeground) {
                intent.putExtra(EXTRA_PLAIN_SERVICE_START, true)
                runCatching { context.startService(intent) }
                    .onFailure { Log.w(TAG, "Fallback startService failed for overlay", it) }
            }
        }

        fun stopOverlay(context: Context) {
            if (!BackgroundMonitoringManager.isForegroundServiceRunning) return
            val intent = Intent(context, NetworkMonitoringService::class.java).apply {
                action = ACTION_STOP_OVERLAY
            }
            runCatching { context.startService(intent) }
        }

        fun refreshOverlay(context: Context) {
            if (!BackgroundMonitoringManager.isForegroundServiceRunning) return
            val intent = Intent(context, NetworkMonitoringService::class.java).apply {
                action = ACTION_REFRESH_OVERLAY
            }
            runCatching { context.startService(intent) }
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

        private fun buildNotification(
            context: Context,
            state: Phase1MonitoringState,
            overlayFallback: Boolean = false
        ): Notification {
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
            val baseTitle = "${conn.networkTypeLabel} • ${conn.internetAvailability.label}"
            val title = if (overlayFallback) "$baseTitle (Fallback)" else baseTitle
            val dl = Phase1Formatters.formatBytesPerSecond(
                state.trafficRate.downloadBytesPerSec,
                state.trafficRate.isDeviceTrafficSupported
            )
            val ul = Phase1Formatters.formatBytesPerSecond(
                state.trafficRate.uploadBytesPerSec,
                state.trafficRate.isDeviceTrafficSupported
            )
            val uptime = Phase1Formatters.formatDurationHms(state.uptime.currentStateDurationMs)
            val content = if (overlayFallback) {
                "↓ $dl  ↑ $ul  •  Grant overlay access for floating capsule"
            } else {
                "↓ $dl  ↑ $ul  •  $uptime"
            }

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
