package com.example.usage

import com.example.alerts.AlertCategory
import com.example.alerts.AlertSeverity
import com.example.alerts.EvaluatedAlertEvent
import java.util.Locale

/**
 * Evaluates configured Phase 8 data usage limits against real recorded usage.
 * Deduplicates fired thresholds per periodKey so users never receive repeated spam alerts.
 * Advisory only — never disables mobile data or alters carrier plans.
 */
object UsageLimitEvaluator {

    fun buildProgress(
        settings: UsageLimitSettings,
        todayTotals: UsageTotals,
        weekTotals: UsageTotals,
        monthTotals: UsageTotals,
        monthWifiTotals: UsageTotals,
        monthMobileTotals: UsageTotals,
        nowMillis: Long = System.currentTimeMillis()
    ): List<UsageLimitProgress> {
        fun item(
            scope: UsageLimitScope,
            enabled: Boolean,
            totals: UsageTotals,
            limitMb: Long
        ): UsageLimitProgress {
            val limitBytes = (limitMb.coerceAtLeast(1L)) * UsageLimitSettings.BYTES_PER_MB
            val pct = (totals.totalBytes.toDouble() / limitBytes.toDouble()) * 100.0
            return UsageLimitProgress(
                scope = scope,
                enabled = enabled,
                usedBytes = totals.totalBytes,
                limitBytes = limitBytes,
                percentUsed = pct,
                periodKey = UsageAnalyticsEngine.periodKey(scope, nowMillis),
                isApproximate = totals.isApproximate
            )
        }

        return listOf(
            item(UsageLimitScope.DAILY, settings.dailyLimitEnabled, todayTotals, settings.dailyLimitMb),
            item(UsageLimitScope.WEEKLY, settings.weeklyLimitEnabled, weekTotals, settings.weeklyLimitMb),
            item(UsageLimitScope.MONTHLY, settings.monthlyLimitEnabled, monthTotals, settings.monthlyLimitMb),
            item(UsageLimitScope.WIFI, settings.wifiLimitEnabled, monthWifiTotals, settings.wifiLimitMb),
            item(UsageLimitScope.MOBILE, settings.mobileLimitEnabled, monthMobileTotals, settings.mobileLimitMb)
        )
    }

    /**
     * Returns newly crossed threshold alert events for integration with Phase 7's
     * NetworkNotificationManager and Room NetworkAlertEntity history.
     */
    fun evaluateAlerts(
        settings: UsageLimitSettings,
        progressList: List<UsageLimitProgress>,
        hasFired: (UsageLimitScope, String, Int) -> Boolean,
        markFired: (UsageLimitScope, String, Int) -> Unit,
        nowMillis: Long = System.currentTimeMillis()
    ): List<EvaluatedAlertEvent> {
        if (!settings.alertsEnabled || settings.enabledThresholds.isEmpty()) return emptyList()
        val events = mutableListOf<EvaluatedAlertEvent>()
        val sortedThresholds = settings.enabledThresholds.sorted()

        for (item in progressList) {
            if (!item.enabled || item.limitBytes <= 0L) continue
            // Pick the highest crossed threshold that hasn't fired yet so a big jump doesn't spam 50/75/90/100 all at once
            val newlyCrossed = sortedThresholds.filter { t ->
                item.percentUsed >= t.toDouble() && !hasFired(item.scope, item.periodKey, t)
            }
            val highest = newlyCrossed.lastOrNull() ?: continue
            newlyCrossed.forEach { markFired(item.scope, item.periodKey, it) }

            val severity = when {
                highest >= 100 -> AlertSeverity.HIGH
                highest >= 90 -> AlertSeverity.MEDIUM
                else -> AlertSeverity.LOW
            }
            val networkType = when (item.scope) {
                UsageLimitScope.WIFI -> "Wi-Fi"
                UsageLimitScope.MOBILE -> "Mobile Data"
                else -> "Device"
            }
            val approxNote = if (item.isApproximate) " (approx.)" else ""
            events.add(
                EvaluatedAlertEvent(
                    alertKey = "usage_limit_${item.scope.storageKey.lowercase(Locale.US)}_${item.periodKey}_$highest",
                    category = AlertCategory.PERFORMANCE,
                    title = "${item.scope.label}: $highest% Used",
                    message = "${UsageByteFormatter.format(item.usedBytes)} of ${UsageByteFormatter.format(item.limitBytes)}$approxNote. Advisory estimate.",
                    networkType = networkType,
                    severity = severity,
                    timestampMillis = nowMillis
                )
            )
        }
        return events
    }
}
