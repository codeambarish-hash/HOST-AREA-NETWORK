package com.example.production

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local SharedPreferences-backed repository for Phase 10 retention, privacy, and battery settings.
 */
class DataRetentionRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settingsFlow = MutableStateFlow(load())
    val settingsFlow: StateFlow<RetentionSettings> = _settingsFlow.asStateFlow()

    fun getSettings(): RetentionSettings = load()

    fun updateSettings(transform: (RetentionSettings) -> RetentionSettings) {
        val next = transform(load())
        save(next)
        _settingsFlow.value = next
    }

    var lastCleanupMillis: Long
        get() = prefs.getLong(KEY_LAST_CLEANUP_MS, 0L)
        set(value) { prefs.edit().putLong(KEY_LAST_CLEANUP_MS, value).apply() }

    var lastDeletedCount: Int
        get() = prefs.getInt(KEY_LAST_DELETED_COUNT, 0)
        set(value) { prefs.edit().putInt(KEY_LAST_DELETED_COUNT, value).apply() }

    private fun load(): RetentionSettings {
        val rawDays = prefs.getInt(KEY_RETENTION_DAYS, 90)
        val window = if (rawDays <= 0) RetentionWindow.FOREVER else RetentionWindow.fromDays(rawDays)
        return RetentionSettings(
            retentionWindow = window,
            autoCleanupEnabled = prefs.getBoolean(KEY_AUTO_CLEANUP, false),
            redactIdentifiersOnExport = prefs.getBoolean(KEY_REDACT_EXPORTS, true),
            adaptiveBatteryEnabled = prefs.getBoolean(KEY_ADAPTIVE_BATTERY, true),
            pauseHeavyProbesOnLowBattery = prefs.getBoolean(KEY_PAUSE_HEAVY_LOW_BAT, true)
        )
    }

    private fun save(s: RetentionSettings) {
        prefs.edit()
            .putInt(KEY_RETENTION_DAYS, s.retentionWindow.days ?: -1)
            .putBoolean(KEY_AUTO_CLEANUP, s.autoCleanupEnabled)
            .putBoolean(KEY_REDACT_EXPORTS, s.redactIdentifiersOnExport)
            .putBoolean(KEY_ADAPTIVE_BATTERY, s.adaptiveBatteryEnabled)
            .putBoolean(KEY_PAUSE_HEAVY_LOW_BAT, s.pauseHeavyProbesOnLowBattery)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "han_phase10_production_prefs"
        private const val KEY_RETENTION_DAYS = "retention_days"
        private const val KEY_AUTO_CLEANUP = "auto_cleanup_enabled"
        private const val KEY_REDACT_EXPORTS = "redact_exports"
        private const val KEY_ADAPTIVE_BATTERY = "adaptive_battery_enabled"
        private const val KEY_PAUSE_HEAVY_LOW_BAT = "pause_heavy_low_battery"
        private const val KEY_LAST_CLEANUP_MS = "last_cleanup_ms"
        private const val KEY_LAST_DELETED_COUNT = "last_deleted_count"
    }
}
