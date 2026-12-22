package com.example.alerts

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local SharedPreferences-backed repository for Phase 7 alert rules, quiet hours,
 * background monitoring settings, and widget display preferences.
 *
 * Uses SharedPreferences so foreground UI, ForegroundService, WorkManager workers,
 * BroadcastReceivers, and AppWidgetProviders share settings instantaneously with zero cloud.
 */
class AlertRuleRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _rulesFlow = MutableStateFlow(loadRules())
    val rulesFlow: StateFlow<AlertRuleSettings> = _rulesFlow.asStateFlow()

    private val _widgetPrefsFlow = MutableStateFlow(loadWidgetPrefs())
    val widgetPrefsFlow: StateFlow<WidgetDisplayPreferences> = _widgetPrefsFlow.asStateFlow()

    fun getRules(): AlertRuleSettings = loadRules()

    fun getWidgetPrefs(): WidgetDisplayPreferences = loadWidgetPrefs()

    fun updateRules(transform: (AlertRuleSettings) -> AlertRuleSettings) {
        val next = transform(loadRules())
        saveRules(next)
        _rulesFlow.value = next
    }

    fun updateWidgetPrefs(transform: (WidgetDisplayPreferences) -> WidgetDisplayPreferences) {
        val next = transform(loadWidgetPrefs())
        saveWidgetPrefs(next)
        _widgetPrefsFlow.value = next
    }

    var lastBackgroundCheckMillis: Long
        get() = prefs.getLong(KEY_LAST_BG_CHECK_MS, 0L)
        set(value) { prefs.edit().putLong(KEY_LAST_BG_CHECK_MS, value).apply() }

    private fun loadRules(): AlertRuleSettings {
        val defaultKeys = AlertCategory.entries.map { it.storageKey }.toSet()
        val storedCats = prefs.getStringSet(KEY_ENABLED_CATEGORIES, defaultKeys) ?: defaultKeys
        val cats = storedCats.mapNotNull { key ->
            AlertCategory.entries.firstOrNull { it.storageKey == key }
        }.toSet()
        return AlertRuleSettings(
            alertsMasterEnabled = prefs.getBoolean(KEY_MASTER_ENABLED, true),
            enabledCategories = cats,
            sensitivity = AlertSensitivity.fromKey(prefs.getString(KEY_SENSITIVITY, AlertSensitivity.BALANCED.storageKey)),
            minIssueDurationSec = prefs.getInt(KEY_MIN_DURATION_SEC, 10).coerceIn(0, 300),
            cooldownMinutes = prefs.getInt(KEY_COOLDOWN_MIN, 10).coerceIn(1, 120),
            soundEnabled = prefs.getBoolean(KEY_SOUND, true),
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION, true),
            lockScreenPublic = prefs.getBoolean(KEY_LOCKSCREEN_PUBLIC, true),
            quietHoursEnabled = prefs.getBoolean(KEY_QUIET_ENABLED, false),
            quietStartHour = prefs.getInt(KEY_QUIET_START_HOUR, 22).coerceIn(0, 23),
            quietStartMinute = prefs.getInt(KEY_QUIET_START_MIN, 0).coerceIn(0, 59),
            quietEndHour = prefs.getInt(KEY_QUIET_END_HOUR, 7).coerceIn(0, 23),
            quietEndMinute = prefs.getInt(KEY_QUIET_END_MIN, 0).coerceIn(0, 59),
            allowCriticalDuringQuietHours = prefs.getBoolean(KEY_QUIET_ALLOW_CRITICAL, true),
            monitorWifi = prefs.getBoolean(KEY_MON_WIFI, true),
            monitorMobile = prefs.getBoolean(KEY_MON_MOBILE, true),
            monitorEthernet = prefs.getBoolean(KEY_MON_ETHERNET, true),
            backgroundMonitoringEnabled = prefs.getBoolean(KEY_BG_MON_ENABLED, false),
            batteryConsciousMode = prefs.getBoolean(KEY_BATTERY_CONSCIOUS, true),
            backgroundCheckIntervalMinutes = prefs.getInt(KEY_BG_INTERVAL_MIN, 15).coerceIn(15, 60),
            monitoringPaused = prefs.getBoolean(KEY_MON_PAUSED, false)
        )
    }

    private fun saveRules(s: AlertRuleSettings) {
        prefs.edit()
            .putBoolean(KEY_MASTER_ENABLED, s.alertsMasterEnabled)
            .putStringSet(KEY_ENABLED_CATEGORIES, s.enabledCategories.map { it.storageKey }.toSet())
            .putString(KEY_SENSITIVITY, s.sensitivity.storageKey)
            .putInt(KEY_MIN_DURATION_SEC, s.minIssueDurationSec.coerceIn(0, 300))
            .putInt(KEY_COOLDOWN_MIN, s.cooldownMinutes.coerceIn(1, 120))
            .putBoolean(KEY_SOUND, s.soundEnabled)
            .putBoolean(KEY_VIBRATION, s.vibrationEnabled)
            .putBoolean(KEY_LOCKSCREEN_PUBLIC, s.lockScreenPublic)
            .putBoolean(KEY_QUIET_ENABLED, s.quietHoursEnabled)
            .putInt(KEY_QUIET_START_HOUR, s.quietStartHour.coerceIn(0, 23))
            .putInt(KEY_QUIET_START_MIN, s.quietStartMinute.coerceIn(0, 59))
            .putInt(KEY_QUIET_END_HOUR, s.quietEndHour.coerceIn(0, 23))
            .putInt(KEY_QUIET_END_MIN, s.quietEndMinute.coerceIn(0, 59))
            .putBoolean(KEY_QUIET_ALLOW_CRITICAL, s.allowCriticalDuringQuietHours)
            .putBoolean(KEY_MON_WIFI, s.monitorWifi)
            .putBoolean(KEY_MON_MOBILE, s.monitorMobile)
            .putBoolean(KEY_MON_ETHERNET, s.monitorEthernet)
            .putBoolean(KEY_BG_MON_ENABLED, s.backgroundMonitoringEnabled)
            .putBoolean(KEY_BATTERY_CONSCIOUS, s.batteryConsciousMode)
            .putInt(KEY_BG_INTERVAL_MIN, s.backgroundCheckIntervalMinutes.coerceIn(15, 60))
            .putBoolean(KEY_MON_PAUSED, s.monitoringPaused)
            .apply()
    }

    private fun loadWidgetPrefs(): WidgetDisplayPreferences = WidgetDisplayPreferences(
        showTrafficSourceLabel = prefs.getBoolean(KEY_W_SHOW_SOURCE, true),
        showUploadOnSpeedometer = prefs.getBoolean(KEY_W_SPEEDO_UPLOAD, true),
        showSignalOnCompact = prefs.getBoolean(KEY_W_COMPACT_SIGNAL, true),
        showTimestampOnCompact = prefs.getBoolean(KEY_W_COMPACT_TS, true),
        staleThresholdMinutes = prefs.getInt(KEY_W_STALE_MIN, 30).coerceIn(10, 180)
    )

    private fun saveWidgetPrefs(w: WidgetDisplayPreferences) {
        prefs.edit()
            .putBoolean(KEY_W_SHOW_SOURCE, w.showTrafficSourceLabel)
            .putBoolean(KEY_W_SPEEDO_UPLOAD, w.showUploadOnSpeedometer)
            .putBoolean(KEY_W_COMPACT_SIGNAL, w.showSignalOnCompact)
            .putBoolean(KEY_W_COMPACT_TS, w.showTimestampOnCompact)
            .putInt(KEY_W_STALE_MIN, w.staleThresholdMinutes.coerceIn(10, 180))
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "han_phase7_alert_rules"
        private const val KEY_MASTER_ENABLED = "master_enabled"
        private const val KEY_ENABLED_CATEGORIES = "enabled_categories"
        private const val KEY_SENSITIVITY = "sensitivity"
        private const val KEY_MIN_DURATION_SEC = "min_duration_sec"
        private const val KEY_COOLDOWN_MIN = "cooldown_min"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_VIBRATION = "vibration_enabled"
        private const val KEY_LOCKSCREEN_PUBLIC = "lockscreen_public"
        private const val KEY_QUIET_ENABLED = "quiet_enabled"
        private const val KEY_QUIET_START_HOUR = "quiet_start_hour"
        private const val KEY_QUIET_START_MIN = "quiet_start_min"
        private const val KEY_QUIET_END_HOUR = "quiet_end_hour"
        private const val KEY_QUIET_END_MIN = "quiet_end_min"
        private const val KEY_QUIET_ALLOW_CRITICAL = "quiet_allow_critical"
        private const val KEY_MON_WIFI = "monitor_wifi"
        private const val KEY_MON_MOBILE = "monitor_mobile"
        private const val KEY_MON_ETHERNET = "monitor_ethernet"
        private const val KEY_BG_MON_ENABLED = "bg_monitoring_enabled"
        private const val KEY_BATTERY_CONSCIOUS = "battery_conscious"
        private const val KEY_BG_INTERVAL_MIN = "bg_interval_min"
        private const val KEY_MON_PAUSED = "monitoring_paused"
        private const val KEY_LAST_BG_CHECK_MS = "last_bg_check_ms"
        private const val KEY_W_SHOW_SOURCE = "w_show_source"
        private const val KEY_W_SPEEDO_UPLOAD = "w_speedo_upload"
        private const val KEY_W_COMPACT_SIGNAL = "w_compact_signal"
        private const val KEY_W_COMPACT_TS = "w_compact_ts"
        private const val KEY_W_STALE_MIN = "w_stale_min"
    }
}
