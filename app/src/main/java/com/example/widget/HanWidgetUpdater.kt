package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.widget.RemoteViews
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.MainActivity
import com.example.data.local.room.HanDatabase
import com.example.data.telemetry.AndroidNetworkMonitor
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

object HanWidgetIntents {
    const val EXTRA_NAV_DESTINATION = "han_nav_destination"
    const val DEST_DASHBOARD = "dashboard"
    const val DEST_WIFI = "wifi"
    const val DEST_HISTORY = "history"
    const val DEST_ALERTS = "alerts"
    const val DEST_WIFI_SECURITY = "wifi_security"

    const val ACTION_REFRESH_WIDGETS = "com.example.han.widget.ACTION_REFRESH"
    const val ACTION_START_SPEED_TEST = "com.example.han.widget.ACTION_START_SPEED_TEST"

    fun openScreenPendingIntent(
        context: Context,
        destination: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, destination)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun refreshWidgetsPendingIntent(context: Context, requestCode: Int = 7100): PendingIntent {
        val intent = Intent(context, HanWidgetSystemReceiver::class.java).apply {
            action = ACTION_REFRESH_WIDGETS
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun startSpeedTestPendingIntent(context: Context, requestCode: Int = 7200): PendingIntent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceIntent = Intent(context, HanSpeedTestWidgetService::class.java).apply {
                action = ACTION_START_SPEED_TEST
            }
            PendingIntent.getForegroundService(
                context,
                requestCode,
                serviceIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            val broadcastIntent = Intent(context, HanWidgetSystemReceiver::class.java).apply {
                action = ACTION_START_SPEED_TEST
            }
            PendingIntent.getBroadcast(
                context,
                requestCode,
                broadcastIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}

object HanWidgetUpdater {

    private const val PERIODIC_REFRESH_WORK = "han_widget_periodic_refresh"
    private const val ONE_TIME_REFRESH_WORK = "han_widget_one_time_refresh"
    private const val ONE_TIME_SPEED_TEST_WORK = "han_widget_speed_test_work"
    const val KEY_MEASURE_DELTA = "measure_delta"

    fun hasAnyWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return listOf(
            HanMiniWidgetProvider::class.java,
            HanNetworkMonitorWidgetProvider::class.java,
            HanSpeedTestWidgetProvider::class.java,
            HanSpeedometerWidgetProvider::class.java
        ).any { cls ->
            manager.getAppWidgetIds(ComponentName(context, cls)).isNotEmpty()
        }
    }

    /**
     * Schedules battery-efficient periodic updates (minimum Android interval: 15 minutes).
     * Uses ExistingPeriodicWorkPolicy.KEEP so AppWidgetProvider.onUpdate never creates duplicate work or loops.
     */
    fun schedulePeriodicRefresh(context: Context) {
        val request = PeriodicWorkRequestBuilder<HanWidgetRefreshWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.NONE)
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_REFRESH_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }

    fun cancelPeriodicRefresh(context: Context) {
        if (hasAnyWidgets(context)) return
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(PERIODIC_REFRESH_WORK)
        }
    }

    /**
     * Enqueues a single targeted refresh from user taps, boot completed, or network changes.
     */
    fun enqueueOneTimeRefresh(context: Context, measureFreshDelta: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<HanWidgetRefreshWorker>()
            .setInputData(workDataOf(KEY_MEASURE_DELTA to measureFreshDelta))
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                ONE_TIME_REFRESH_WORK,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    fun enqueueSpeedTestWorkerFallback(context: Context) {
        val request = OneTimeWorkRequestBuilder<HanWidgetSpeedTestWorker>().build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                ONE_TIME_SPEED_TEST_WORK,
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }

    fun isDarkTheme(context: Context): Boolean {
        val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMode == Configuration.UI_MODE_NIGHT_YES
    }

    /**
     * Captures genuine network metrics, TrafficStats delta rate, and Room database history,
     * then pushes updated RemoteViews to every placed HAN widget.
     */
    suspend fun updateAllWidgets(
        context: Context,
        measureFreshDelta: Boolean = false,
        overrideStatusMessage: String? = null
    ) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val miniIds = manager.getAppWidgetIds(ComponentName(appContext, HanMiniWidgetProvider::class.java))
        val monitorIds = manager.getAppWidgetIds(ComponentName(appContext, HanNetworkMonitorWidgetProvider::class.java))
        val speedTestIds = manager.getAppWidgetIds(ComponentName(appContext, HanSpeedTestWidgetProvider::class.java))
        val speedometerIds = manager.getAppWidgetIds(ComponentName(appContext, HanSpeedometerWidgetProvider::class.java))

        if (miniIds.isEmpty() && monitorIds.isEmpty() && speedTestIds.isEmpty() && speedometerIds.isEmpty()) {
            return
        }

        val state = loadWidgetState(
            context = appContext,
            measureFreshDelta = measureFreshDelta,
            overrideStatusMessage = overrideStatusMessage
        )

        val dark = isDarkTheme(appContext)

        if (miniIds.isNotEmpty()) {
            val views = buildMiniRemoteViews(appContext, state)
            miniIds.forEach { manager.updateAppWidget(it, views) }
        }
        if (monitorIds.isNotEmpty()) {
            val views = buildNetworkMonitorRemoteViews(appContext, state)
            monitorIds.forEach { manager.updateAppWidget(it, views) }
        }
        if (speedTestIds.isNotEmpty()) {
            val views = buildSpeedTestRemoteViews(appContext, state)
            speedTestIds.forEach { manager.updateAppWidget(it, views) }
        }
        if (speedometerIds.isNotEmpty()) {
            speedometerIds.forEach { appWidgetId ->
                val options = manager.getAppWidgetOptions(appWidgetId)
                val views = buildSpeedometerRemoteViews(appContext, state, options, dark)
                // Always call full updateAppWidget when pushing Bitmap images
                manager.updateAppWidget(appWidgetId, views)
            }
        }
    }

    suspend fun loadWidgetState(
        context: Context,
        measureFreshDelta: Boolean = false,
        overrideStatusMessage: String? = null
    ): HanWidgetState {
        val monitor = AndroidNetworkMonitor(context)
        val snapshot = monitor.captureSnapshot()
        val prefs = HanWidgetPreferences(context)
        val tracker = TrafficRateTracker(context)

        var rate = tracker.sampleNow(isConnected = snapshot.isOnline)
        if (measureFreshDelta && snapshot.isOnline && rate.downloadMbps == null && rate.isSupported) {
            val start = tracker.captureBaseline()
            if (start != null) {
                delay(450L)
                val end = tracker.captureBaseline()
                if (end != null) {
                    rate = TrafficRateCalculator.calculate(start, end)
                    tracker.saveBaseline(end)
                }
            }
        }

        // Update persisted peak for smooth auto-scaling of Speedometer gauge
        val currentPeak = maxOf(rate.downloadMbps ?: 0.0, 0.0)
        val prevMax = prefs.observedMaxMbps
        val nextMax = if (currentPeak > prevMax) {
            currentPeak
        } else if (prevMax > 0.0) {
            // Gentle decay so the dial rescales down naturally over time
            (prevMax * 0.92).coerceAtLeast(currentPeak)
        } else {
            0.0
        }
        prefs.observedMaxMbps = nextMax

        // Read latest genuine Room records (append-only local DB, no cloud)
        val db = HanDatabase.getInstance(context)
        val latestSpeedTest = runCatching { db.speedTestDao().getLatestSnapshot() }.getOrNull()
        val latestDiagnostic = runCatching { db.signalDiagnosticDao().getLatestSnapshot() }.getOrNull()
        val recentPing = latestSpeedTest?.pingMs ?: latestDiagnostic?.pingMs

        val status = WidgetStatusFormatter.evaluateStatus(
            snapshot = snapshot,
            isSpeedTestRunning = prefs.isSpeedTestRunning
        )
        // Keep widget condition alerts routed safely through Phase 7 rules
        val rules = com.example.alerts.AlertRuleRepository(context).getRules()
        if (rules.alertsMasterEnabled && !com.example.alerts.QuietHoursEvaluator.shouldSuppressNotification(rules, com.example.alerts.AlertSeverity.MEDIUM)) {
            HanWidgetNotificationHelper.notifyIfConditionChanged(context, status, snapshot.isOnline)
        }

        val testMessage = overrideStatusMessage ?: prefs.lastSpeedTestStatusMessage
        return HanWidgetState(
            status = status,
            isOnline = snapshot.isOnline,
            isValidated = snapshot.isValidated,
            networkTypeLabel = WidgetStatusFormatter.buildNetworkTypeLabel(snapshot),
            networkName = snapshot.primaryNetworkName,
            liveDownloadMbps = rate.downloadMbps,
            liveUploadMbps = rate.uploadMbps,
            isTrafficSupported = rate.isSupported,
            wifiSignalDbm = snapshot.wifiRssiDbm,
            cellularSignalLabel = WidgetStatusFormatter.buildCellularLabel(snapshot),
            cellularSignalDbm = snapshot.primaryCellularDbm,
            primarySignalText = WidgetStatusFormatter.buildPrimarySignalText(snapshot),
            recentPingMs = recentPing,
            lastTestDownloadMbps = latestSpeedTest?.downloadAverageMbps,
            lastTestUploadMbps = latestSpeedTest?.uploadAverageMbps,
            lastTestPingMs = latestSpeedTest?.pingMs,
            lastTestTimestampMillis = latestSpeedTest?.timestamp,
            lastTestNetworkType = latestSpeedTest?.networkType,
            speedTestStatusMessage = testMessage,
            isSpeedTestRunning = prefs.isSpeedTestRunning,
            observedMaxMbps = nextMax,
            lastUpdatedMillis = System.currentTimeMillis()
        )
    }
}
