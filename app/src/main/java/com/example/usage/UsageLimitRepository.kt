package com.example.usage

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local SharedPreferences-backed repository for Phase 8 usage limits,
 * alert deduplication state per period, and persisted TrafficStats baseline counters.
 */
class UsageLimitRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settingsFlow = MutableStateFlow(loadSettings())
    val settingsFlow: StateFlow<UsageLimitSettings> = _settingsFlow.asStateFlow()

    fun getSettings(): UsageLimitSettings = loadSettings()

    fun updateSettings(transform: (UsageLimitSettings) -> UsageLimitSettings) {
        val next = transform(loadSettings())
        saveSettings(next)
        _settingsFlow.value = next
    }

    fun hasFiredThreshold(scope: UsageLimitScope, periodKey: String, threshold: Int): Boolean {
        val storedKey = firedKey(scope, periodKey)
        val fired = prefs.getStringSet(storedKey, emptySet()) ?: emptySet()
        return threshold.toString() in fired
    }

    fun markThresholdFired(scope: UsageLimitScope, periodKey: String, threshold: Int) {
        val storedKey = firedKey(scope, periodKey)
        val next = (prefs.getStringSet(storedKey, emptySet()) ?: emptySet()).toMutableSet()
        next.add(threshold.toString())
        prefs.edit().putStringSet(storedKey, next).apply()
    }

    fun clearFiredThresholdsForScope(scope: UsageLimitScope) {
        val prefix = "${KEY_FIRED_PREFIX}${scope.storageKey}_"
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.apply()
    }

    fun readPersistedBaseline(): RawUsageCounters? {
        if (!prefs.getBoolean(KEY_BASELINE_EXISTS, false)) return null
        return RawUsageCounters(
            totalRxBytes = prefs.getLong(KEY_BASE_TOTAL_RX, -1L),
            totalTxBytes = prefs.getLong(KEY_BASE_TOTAL_TX, -1L),
            mobileRxBytes = prefs.getLong(KEY_BASE_MOBILE_RX, -1L),
            mobileTxBytes = prefs.getLong(KEY_BASE_MOBILE_TX, -1L),
            hanRxBytes = prefs.getLong(KEY_BASE_HAN_RX, -1L),
            hanTxBytes = prefs.getLong(KEY_BASE_HAN_TX, -1L),
            elapsedRealtimeMs = prefs.getLong(KEY_BASE_ELAPSED_MS, -1L),
            timestampMillis = prefs.getLong(KEY_BASE_TS_MS, 0L)
        )
    }

    fun savePersistedBaseline(counters: RawUsageCounters) {
        prefs.edit()
            .putBoolean(KEY_BASELINE_EXISTS, true)
            .putLong(KEY_BASE_TOTAL_RX, counters.totalRxBytes)
            .putLong(KEY_BASE_TOTAL_TX, counters.totalTxBytes)
            .putLong(KEY_BASE_MOBILE_RX, counters.mobileRxBytes)
            .putLong(KEY_BASE_MOBILE_TX, counters.mobileTxBytes)
            .putLong(KEY_BASE_HAN_RX, counters.hanRxBytes)
            .putLong(KEY_BASE_HAN_TX, counters.hanTxBytes)
            .putLong(KEY_BASE_ELAPSED_MS, counters.elapsedRealtimeMs)
            .putLong(KEY_BASE_TS_MS, counters.timestampMillis)
            .apply()
    }

    fun clearBaseline() {
        prefs.edit().remove(KEY_BASELINE_EXISTS).apply()
    }

    var lastSyncedMillis: Long
        get() = prefs.getLong(KEY_LAST_SYNCED_MS, 0L)
        set(value) { prefs.edit().putLong(KEY_LAST_SYNCED_MS, value).apply() }

    private fun firedKey(scope: UsageLimitScope, periodKey: String): String =
        "${KEY_FIRED_PREFIX}${scope.storageKey}_$periodKey"

    private fun loadSettings(): UsageLimitSettings {
        val defaultThresholds = setOf("75", "90", "100")
        val rawSet = prefs.getStringSet(KEY_THRESHOLDS, defaultThresholds) ?: defaultThresholds
        val parsedThresholds = rawSet.mapNotNull { it.toIntOrNull() }
            .filter { it in UsageLimitSettings.ALL_THRESHOLDS }
            .toSet()
        return UsageLimitSettings(
            alertsEnabled = prefs.getBoolean(KEY_ALERTS_ENABLED, true),
            dailyLimitEnabled = prefs.getBoolean(KEY_DAILY_ENABLED, false),
            dailyLimitMb = prefs.getLong(KEY_DAILY_MB, 2_048L).coerceAtLeast(10L),
            weeklyLimitEnabled = prefs.getBoolean(KEY_WEEKLY_ENABLED, false),
            weeklyLimitMb = prefs.getLong(KEY_WEEKLY_MB, 10_240L).coerceAtLeast(50L),
            monthlyLimitEnabled = prefs.getBoolean(KEY_MONTHLY_ENABLED, false),
            monthlyLimitMb = prefs.getLong(KEY_MONTHLY_MB, 51_200L).coerceAtLeast(100L),
            wifiLimitEnabled = prefs.getBoolean(KEY_WIFI_ENABLED, false),
            wifiLimitMb = prefs.getLong(KEY_WIFI_MB, 102_400L).coerceAtLeast(100L),
            mobileLimitEnabled = prefs.getBoolean(KEY_MOBILE_ENABLED, false),
            mobileLimitMb = prefs.getLong(KEY_MOBILE_MB, 20_480L).coerceAtLeast(50L),
            enabledThresholds = parsedThresholds
        )
    }

    private fun saveSettings(s: UsageLimitSettings) {
        prefs.edit()
            .putBoolean(KEY_ALERTS_ENABLED, s.alertsEnabled)
            .putBoolean(KEY_DAILY_ENABLED, s.dailyLimitEnabled)
            .putLong(KEY_DAILY_MB, s.dailyLimitMb.coerceAtLeast(10L))
            .putBoolean(KEY_WEEKLY_ENABLED, s.weeklyLimitEnabled)
            .putLong(KEY_WEEKLY_MB, s.weeklyLimitMb.coerceAtLeast(50L))
            .putBoolean(KEY_MONTHLY_ENABLED, s.monthlyLimitEnabled)
            .putLong(KEY_MONTHLY_MB, s.monthlyLimitMb.coerceAtLeast(100L))
            .putBoolean(KEY_WIFI_ENABLED, s.wifiLimitEnabled)
            .putLong(KEY_WIFI_MB, s.wifiLimitMb.coerceAtLeast(100L))
            .putBoolean(KEY_MOBILE_ENABLED, s.mobileLimitEnabled)
            .putLong(KEY_MOBILE_MB, s.mobileLimitMb.coerceAtLeast(50L))
            .putStringSet(KEY_THRESHOLDS, s.enabledThresholds.map { it.toString() }.toSet())
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "han_phase8_usage_prefs"
        private const val KEY_ALERTS_ENABLED = "alerts_enabled"
        private const val KEY_DAILY_ENABLED = "daily_enabled"
        private const val KEY_DAILY_MB = "daily_mb"
        private const val KEY_WEEKLY_ENABLED = "weekly_enabled"
        private const val KEY_WEEKLY_MB = "weekly_mb"
        private const val KEY_MONTHLY_ENABLED = "monthly_enabled"
        private const val KEY_MONTHLY_MB = "monthly_mb"
        private const val KEY_WIFI_ENABLED = "wifi_enabled"
        private const val KEY_WIFI_MB = "wifi_mb"
        private const val KEY_MOBILE_ENABLED = "mobile_enabled"
        private const val KEY_MOBILE_MB = "mobile_mb"
        private const val KEY_THRESHOLDS = "enabled_thresholds"
        private const val KEY_FIRED_PREFIX = "fired_"
        private const val KEY_BASELINE_EXISTS = "baseline_exists"
        private const val KEY_BASE_TOTAL_RX = "base_total_rx"
        private const val KEY_BASE_TOTAL_TX = "base_total_tx"
        private const val KEY_BASE_MOBILE_RX = "base_mobile_rx"
        private const val KEY_BASE_MOBILE_TX = "base_mobile_tx"
        private const val KEY_BASE_HAN_RX = "base_han_rx"
        private const val KEY_BASE_HAN_TX = "base_han_tx"
        private const val KEY_BASE_ELAPSED_MS = "base_elapsed_ms"
        private const val KEY_BASE_TS_MS = "base_ts_ms"
        private const val KEY_LAST_SYNCED_MS = "last_synced_ms"
    }
}
