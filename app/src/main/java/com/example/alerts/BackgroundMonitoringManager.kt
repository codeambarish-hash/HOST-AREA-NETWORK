package com.example.alerts

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.room.HanDatabase
import com.example.data.telemetry.AndroidNetworkMonitor
import com.example.service.NetworkMonitoringService
import com.example.usage.UsageAnalyticsEngine
import com.example.usage.UsageLimitEvaluator
import com.example.usage.UsageNetworkFilter
import com.example.usage.UsagePeriod
import com.example.usage.UsageRepository
import com.example.widget.HanWidgetUpdater
import java.util.concurrent.TimeUnit

/**
 * Coordinates Phase 7 background monitoring, periodic battery-conscious alert checks,
 * and safe boot restoration without duplicating services or workers.
 */
object BackgroundMonitoringManager {

    private const val PERIODIC_ALERT_WORK = "han_phase7_periodic_alert_check"

    @Volatile
    private var sharedEngine: NetworkAlertEngine? = null

    @Volatile
    var isForegroundServiceRunning: Boolean = false
        internal set

    fun getAlertEngine(): NetworkAlertEngine {
        return sharedEngine ?: synchronized(this) {
            sharedEngine ?: NetworkAlertEngine().also { sharedEngine = it }
        }
    }

    /**
     * Evaluates current real telemetry + Room records against user alert rules,
     * records active/resolved alerts in Room, and posts notifications honoring quiet hours.
     */
    suspend fun evaluateAndDispatchAlerts(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): List<EvaluatedAlertEvent> {
        val appContext = context.applicationContext
        val ruleRepo = AlertRuleRepository(appContext)
        val rules = ruleRepo.getRules()
        if (!rules.alertsMasterEnabled || rules.monitoringPaused) return emptyList()

        val monitor = AndroidNetworkMonitor(appContext)
        val snapshot = monitor.captureSnapshot()
        val db = HanDatabase.getInstance(appContext)
        val cutoff = nowMillis - 24L * 60L * 60L * 1000L

        val recentDiags = runCatching {
            db.diagnosticSessionDao().getSince(cutoff).sortedByDescending { it.timestamp }.take(5)
        }.getOrDefault(emptyList())
        val recentDns = runCatching { db.dnsDiagnosticDao().getSince(cutoff) }.getOrDefault(emptyList())
        val recentEvents = runCatching {
            db.networkEventDao().getAllSnapshot().filter { it.timestamp >= cutoff }
        }.getOrDefault(emptyList())
        val recentSpeedTests = runCatching { db.speedTestDao().getAllSnapshot().take(5) }.getOrDefault(emptyList())

        val evaluated = getAlertEngine().evaluate(
            snapshot = snapshot,
            rules = rules,
            recentDiagnostics = recentDiags,
            recentDns = recentDns,
            recentEvents = recentEvents,
            recentSpeedTests = recentSpeedTests,
            nowMillis = nowMillis
        )

        // Phase 8: Piggyback battery-conscious usage sampling & advisory limit evaluation
        val usageAlerts = runCatching {
            val usageRepo = UsageRepository(appContext)
            usageRepo.sampleAndRecord(
                activeTransport = snapshot.transport,
                nowMillis = nowMillis
            )
            val allBuckets = usageRepo.getAllBucketsSnapshot()
            val today = UsageAnalyticsEngine.buildSummary(UsagePeriod.DAILY, allBuckets, UsageNetworkFilter.ALL, nowMillis).totals
            val week = UsageAnalyticsEngine.buildSummary(UsagePeriod.WEEKLY, allBuckets, UsageNetworkFilter.ALL, nowMillis).totals
            val monthSummary = UsageAnalyticsEngine.buildSummary(UsagePeriod.MONTHLY, allBuckets, UsageNetworkFilter.ALL, nowMillis)
            val limitSettings = usageRepo.limitRepo.getSettings()
            val progress = UsageLimitEvaluator.buildProgress(
                settings = limitSettings,
                todayTotals = today,
                weekTotals = week,
                monthTotals = monthSummary.totals,
                monthWifiTotals = monthSummary.wifiTotals,
                monthMobileTotals = monthSummary.mobileTotals,
                nowMillis = nowMillis
            )
            UsageLimitEvaluator.evaluateAlerts(
                settings = limitSettings,
                progressList = progress,
                hasFired = { scope, key, threshold -> usageRepo.limitRepo.hasFiredThreshold(scope, key, threshold) },
                markFired = { scope, key, threshold -> usageRepo.limitRepo.markThresholdFired(scope, key, threshold) },
                nowMillis = nowMillis
            )
        }.getOrDefault(emptyList())

        val allEvents = evaluated + usageAlerts
        val historyRepo = NotificationHistoryRepository(db.networkAlertDao())
        for (event in allEvents) {
            val suppressed = !event.isResolution &&
                QuietHoursEvaluator.shouldSuppressNotification(rules, event.severity, event.timestampMillis)
            val notified = if (!suppressed) {
                NetworkNotificationManager.postAlert(appContext, event, rules)
            } else {
                false
            }
            runCatching {
                historyRepo.recordEvent(event, notified = notified, suppressedByQuietHours = suppressed)
            }
        }
        ruleRepo.lastBackgroundCheckMillis = nowMillis
        return allEvents
    }

    /**
     * Starts or stops continuous monitoring & battery-conscious periodic checks based on user rules.
     */
    fun applySettings(context: Context, rules: AlertRuleSettings) {
        val appContext = context.applicationContext
        if (rules.backgroundMonitoringEnabled && !rules.monitoringPaused) {
            schedulePeriodicAlertChecks(appContext, rules.backgroundCheckIntervalMinutes)
            if (!rules.batteryConsciousMode && !isForegroundServiceRunning) {
                runCatching {
                    NetworkMonitoringService.start(appContext)
                    isForegroundServiceRunning = true
                }
            } else if (rules.batteryConsciousMode && isForegroundServiceRunning) {
                NetworkMonitoringService.stop(appContext)
                isForegroundServiceRunning = false
            }
        } else {
            cancelPeriodicAlertChecks(appContext)
            if (isForegroundServiceRunning) {
                NetworkMonitoringService.stop(appContext)
                isForegroundServiceRunning = false
            }
        }
    }

    fun restoreAfterBootIfEnabled(context: Context) {
        val appContext = context.applicationContext
        val rules = AlertRuleRepository(appContext).getRules()
        if (!rules.backgroundMonitoringEnabled || rules.monitoringPaused) return
        schedulePeriodicAlertChecks(appContext, rules.backgroundCheckIntervalMinutes)
        // Android restricts FGS starts from BOOT_COMPLETED on some OS versions / OEMs;
        // always schedule safe periodic WorkManager checks, and only launch FGS when allowed.
        if (!rules.batteryConsciousMode && !isForegroundServiceRunning) {
            val launched = runCatching {
                NetworkMonitoringService.start(appContext)
                true
            }.getOrDefault(false)
            isForegroundServiceRunning = launched
        }
    }

    fun schedulePeriodicAlertChecks(context: Context, intervalMinutes: Int) {
        val clampedMin = intervalMinutes.coerceIn(15, 60).toLong()
        val request = PeriodicWorkRequestBuilder<BackgroundAlertCheckWorker>(clampedMin, TimeUnit.MINUTES)
            .setConstraints(Constraints.NONE)
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_ALERT_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }

    fun cancelPeriodicAlertChecks(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(PERIODIC_ALERT_WORK)
        }
    }
}

/**
 * Battery-conscious WorkManager worker that evaluates Phase 7 alert rules and refreshes
 * placed home-screen widgets without starting expensive speed tests.
 */
class BackgroundAlertCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return runCatching {
            val rules = AlertRuleRepository(applicationContext).getRules()
            if (!rules.backgroundMonitoringEnabled || rules.monitoringPaused) {
                return Result.success()
            }
            BackgroundMonitoringManager.evaluateAndDispatchAlerts(applicationContext)
            if (HanWidgetUpdater.hasAnyWidgets(applicationContext)) {
                HanWidgetUpdater.updateAllWidgets(applicationContext, measureFreshDelta = false)
            }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}
