package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

import com.example.data.telemetry.MonitoringConfig
import com.example.intelligence.AnomalySensitivity
import com.example.intelligence.IntelligenceSettings

private val Context.hanDataStore: DataStore<Preferences> by preferencesDataStore(name = "han_preferences")

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class SpeedUnit(val label: String) { MBPS("Mbps"), MBS("MB/s") }

data class HanSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val refreshIntervalSec: Int = 5,
    val speedUnit: SpeedUnit = SpeedUnit.MBPS,
    val showUnavailableMetrics: Boolean = true,
    val confirmBeforeDelete: Boolean = true,
    val allowOptionalGpsCapture: Boolean = false,
    val defaultPingHost: String = "1.1.1.1",
    val onboardingDismissed: Boolean = false,
    val monitoringConfig: MonitoringConfig = MonitoringConfig(),
    val backgroundMonitoringEnabled: Boolean = false,
    val foregroundTrafficIntervalSec: Int = 2,
    val backgroundTrafficIntervalSec: Int = 5,
    val networkAlertsEnabled: Boolean = true,
    val intelligenceSettings: IntelligenceSettings = IntelligenceSettings()
)

class HanPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val REFRESH_INTERVAL = intPreferencesKey("refresh_interval_sec")
        val SPEED_UNIT = stringPreferencesKey("speed_unit")
        val SHOW_UNAVAILABLE = booleanPreferencesKey("show_unavailable_metrics")
        val CONFIRM_BEFORE_DELETE = booleanPreferencesKey("confirm_before_delete")
        val ALLOW_OPTIONAL_GPS = booleanPreferencesKey("allow_optional_gps_capture")
        val DEFAULT_PING_HOST = stringPreferencesKey("default_ping_host")
        val ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
        // Section 26 MonitoringConfig keys
        val MON_PASSIVE_INTERVAL_SEC = intPreferencesKey("mon_passive_interval_sec")
        val MON_ACTIVE_ENABLED = booleanPreferencesKey("mon_active_enabled")
        val MON_ACTIVE_INTERVAL_MIN = intPreferencesKey("mon_active_interval_min")
        val MON_ACTIVE_DURATION_SEC = intPreferencesKey("mon_active_duration_sec")
        val MON_RUN_DOWNLOAD = booleanPreferencesKey("mon_run_download")
        val MON_RUN_UPLOAD = booleanPreferencesKey("mon_run_upload")
        val MON_RUN_PING = booleanPreferencesKey("mon_run_ping")
        val MON_ALLOW_MOBILE = booleanPreferencesKey("mon_allow_mobile")
        val MON_ALLOW_METERED = booleanPreferencesKey("mon_allow_metered")
        val MON_PAUSE_SCREEN_OFF = booleanPreferencesKey("mon_pause_screen_off")
        val MON_PAUSE_LOW_BATTERY = booleanPreferencesKey("mon_pause_low_battery")
        val MON_LOW_BATTERY_THRESHOLD = intPreferencesKey("mon_low_battery_threshold")
        val MON_RETAIN_POINTS = intPreferencesKey("mon_retain_points")
        val MON_DATA_USE_ACCEPTED = booleanPreferencesKey("mon_data_use_accepted")
        // Phase 1 real-time monitoring preferences
        val P1_BACKGROUND_ENABLED = booleanPreferencesKey("p1_background_monitoring_enabled")
        val P1_FG_INTERVAL_SEC = intPreferencesKey("p1_fg_traffic_interval_sec")
        val P1_BG_INTERVAL_SEC = intPreferencesKey("p1_bg_traffic_interval_sec")
        val P1_NETWORK_ALERTS = booleanPreferencesKey("p1_network_alerts_enabled")
        // Phase 4 local intelligence preferences
        val P4_ENABLED = booleanPreferencesKey("p4_intelligence_enabled")
        val P4_ANOMALY_ENABLED = booleanPreferencesKey("p4_anomaly_detection_enabled")
        val P4_PREDICTIONS_ENABLED = booleanPreferencesKey("p4_predictions_enabled")
        val P4_RECOMMENDATIONS_ENABLED = booleanPreferencesKey("p4_recommendations_enabled")
        val P4_PERIOD_DAYS = intPreferencesKey("p4_analysis_period_days")
        val P4_SENSITIVITY = stringPreferencesKey("p4_anomaly_sensitivity")
    }

    val settingsFlow: Flow<HanSettings> = context.hanDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let {
            runCatching { ThemeMode.valueOf(it) }.getOrDefault(ThemeMode.SYSTEM)
        } ?: ThemeMode.SYSTEM
        val unit = prefs[Keys.SPEED_UNIT]?.let {
            runCatching { SpeedUnit.valueOf(it) }.getOrDefault(SpeedUnit.MBPS)
        } ?: SpeedUnit.MBPS
        val passiveSec = (prefs[Keys.MON_PASSIVE_INTERVAL_SEC]
            ?: prefs[Keys.REFRESH_INTERVAL]?.takeIf { it >= 2 }
            ?: 5).toLong()
        val monConfig = MonitoringConfig(
            passiveSignalIntervalSeconds = passiveSec,
            activeSpeedMonitoringEnabled = prefs[Keys.MON_ACTIVE_ENABLED] ?: false,
            activeTestIntervalMinutes = (prefs[Keys.MON_ACTIVE_INTERVAL_MIN] ?: 15).toLong(),
            activeTestDurationSeconds = (prefs[Keys.MON_ACTIVE_DURATION_SEC] ?: 10).toLong(),
            runDownloadTests = prefs[Keys.MON_RUN_DOWNLOAD] ?: true,
            runUploadTests = prefs[Keys.MON_RUN_UPLOAD] ?: true,
            runPingTests = prefs[Keys.MON_RUN_PING] ?: true,
            allowMobileData = prefs[Keys.MON_ALLOW_MOBILE] ?: false,
            allowMeteredNetwork = prefs[Keys.MON_ALLOW_METERED] ?: false,
            pauseWhenScreenIsOff = prefs[Keys.MON_PAUSE_SCREEN_OFF] ?: true,
            pauseWhenBatteryIsLow = prefs[Keys.MON_PAUSE_LOW_BATTERY] ?: true,
            lowBatteryThresholdPercent = prefs[Keys.MON_LOW_BATTERY_THRESHOLD] ?: 20,
            retainLivePoints = prefs[Keys.MON_RETAIN_POINTS] ?: 120,
            dataUseNoticeAccepted = prefs[Keys.MON_DATA_USE_ACCEPTED] ?: false
        )
        HanSettings(
            themeMode = theme,
            refreshIntervalSec = prefs[Keys.REFRESH_INTERVAL] ?: 5,
            speedUnit = unit,
            showUnavailableMetrics = prefs[Keys.SHOW_UNAVAILABLE] ?: true,
            confirmBeforeDelete = prefs[Keys.CONFIRM_BEFORE_DELETE] ?: true,
            allowOptionalGpsCapture = prefs[Keys.ALLOW_OPTIONAL_GPS] ?: false,
            defaultPingHost = prefs[Keys.DEFAULT_PING_HOST] ?: "1.1.1.1",
            onboardingDismissed = prefs[Keys.ONBOARDING_DISMISSED] ?: false,
            monitoringConfig = monConfig,
            backgroundMonitoringEnabled = prefs[Keys.P1_BACKGROUND_ENABLED] ?: false,
            foregroundTrafficIntervalSec = (prefs[Keys.P1_FG_INTERVAL_SEC] ?: 2).coerceIn(1, 2),
            backgroundTrafficIntervalSec = (prefs[Keys.P1_BG_INTERVAL_SEC] ?: 5).coerceIn(5, 10),
            networkAlertsEnabled = prefs[Keys.P1_NETWORK_ALERTS] ?: true,
            intelligenceSettings = IntelligenceSettings(
                enabled = prefs[Keys.P4_ENABLED] ?: true,
                anomalyDetectionEnabled = prefs[Keys.P4_ANOMALY_ENABLED] ?: true,
                predictionsEnabled = prefs[Keys.P4_PREDICTIONS_ENABLED] ?: true,
                recommendationsEnabled = prefs[Keys.P4_RECOMMENDATIONS_ENABLED] ?: true,
                analysisPeriodDays = (prefs[Keys.P4_PERIOD_DAYS] ?: 7).coerceIn(1, 90),
                anomalySensitivity = prefs[Keys.P4_SENSITIVITY]?.let {
                    runCatching { AnomalySensitivity.valueOf(it) }.getOrDefault(AnomalySensitivity.BALANCED)
                } ?: AnomalySensitivity.BALANCED
            )
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.hanDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setRefreshIntervalSec(seconds: Int) {
        context.hanDataStore.edit {
            it[Keys.REFRESH_INTERVAL] = seconds
            if (seconds >= MonitoringConfig.MIN_PASSIVE_INTERVAL_SEC) {
                it[Keys.MON_PASSIVE_INTERVAL_SEC] = seconds
            }
        }
    }

    suspend fun setSpeedUnit(unit: SpeedUnit) {
        context.hanDataStore.edit { it[Keys.SPEED_UNIT] = unit.name }
    }

    suspend fun setShowUnavailableMetrics(show: Boolean) {
        context.hanDataStore.edit { it[Keys.SHOW_UNAVAILABLE] = show }
    }

    suspend fun setConfirmBeforeDelete(confirm: Boolean) {
        context.hanDataStore.edit { it[Keys.CONFIRM_BEFORE_DELETE] = confirm }
    }

    suspend fun setAllowOptionalGpsCapture(allow: Boolean) {
        context.hanDataStore.edit { it[Keys.ALLOW_OPTIONAL_GPS] = allow }
    }

    suspend fun setDefaultPingHost(host: String) {
        context.hanDataStore.edit { it[Keys.DEFAULT_PING_HOST] = host.trim().ifBlank { "1.1.1.1" } }
    }

    suspend fun setOnboardingDismissed(dismissed: Boolean) {
        context.hanDataStore.edit { it[Keys.ONBOARDING_DISMISSED] = dismissed }
    }

    suspend fun setBackgroundMonitoringEnabled(enabled: Boolean) {
        context.hanDataStore.edit { it[Keys.P1_BACKGROUND_ENABLED] = enabled }
    }

    suspend fun setForegroundTrafficIntervalSec(seconds: Int) {
        context.hanDataStore.edit { it[Keys.P1_FG_INTERVAL_SEC] = seconds.coerceIn(1, 2) }
    }

    suspend fun setBackgroundTrafficIntervalSec(seconds: Int) {
        context.hanDataStore.edit { it[Keys.P1_BG_INTERVAL_SEC] = seconds.coerceIn(5, 10) }
    }

    suspend fun setNetworkAlertsEnabled(enabled: Boolean) {
        context.hanDataStore.edit { it[Keys.P1_NETWORK_ALERTS] = enabled }
    }

    suspend fun updateIntelligenceSettings(settings: IntelligenceSettings) {
        context.hanDataStore.edit { prefs ->
            prefs[Keys.P4_ENABLED] = settings.enabled
            prefs[Keys.P4_ANOMALY_ENABLED] = settings.anomalyDetectionEnabled
            prefs[Keys.P4_PREDICTIONS_ENABLED] = settings.predictionsEnabled
            prefs[Keys.P4_RECOMMENDATIONS_ENABLED] = settings.recommendationsEnabled
            prefs[Keys.P4_PERIOD_DAYS] = settings.analysisPeriodDays.coerceIn(1, 90)
            prefs[Keys.P4_SENSITIVITY] = settings.anomalySensitivity.name
        }
    }

    suspend fun updateMonitoringConfig(config: MonitoringConfig) {
        require(config.isValid) { config.validate().first() }
        context.hanDataStore.edit { prefs ->
            prefs[Keys.MON_PASSIVE_INTERVAL_SEC] = config.passiveSignalIntervalSeconds.toInt()
            prefs[Keys.REFRESH_INTERVAL] = config.passiveSignalIntervalSeconds.toInt()
            prefs[Keys.MON_ACTIVE_ENABLED] = config.activeSpeedMonitoringEnabled
            prefs[Keys.MON_ACTIVE_INTERVAL_MIN] = config.activeTestIntervalMinutes.toInt()
            prefs[Keys.MON_ACTIVE_DURATION_SEC] = config.activeTestDurationSeconds.toInt()
            prefs[Keys.MON_RUN_DOWNLOAD] = config.runDownloadTests
            prefs[Keys.MON_RUN_UPLOAD] = config.runUploadTests
            prefs[Keys.MON_RUN_PING] = config.runPingTests
            prefs[Keys.MON_ALLOW_MOBILE] = config.allowMobileData
            prefs[Keys.MON_ALLOW_METERED] = config.allowMeteredNetwork
            prefs[Keys.MON_PAUSE_SCREEN_OFF] = config.pauseWhenScreenIsOff
            prefs[Keys.MON_PAUSE_LOW_BATTERY] = config.pauseWhenBatteryIsLow
            prefs[Keys.MON_LOW_BATTERY_THRESHOLD] = config.lowBatteryThresholdPercent
            prefs[Keys.MON_RETAIN_POINTS] = config.retainLivePoints
            prefs[Keys.MON_DATA_USE_ACCEPTED] = config.dataUseNoticeAccepted
        }
    }

    suspend fun resetSettings() {
        context.hanDataStore.edit { prefs ->
            prefs.remove(Keys.THEME_MODE)
            prefs.remove(Keys.REFRESH_INTERVAL)
            prefs.remove(Keys.SPEED_UNIT)
            prefs.remove(Keys.SHOW_UNAVAILABLE)
            prefs.remove(Keys.CONFIRM_BEFORE_DELETE)
            prefs.remove(Keys.ALLOW_OPTIONAL_GPS)
            prefs.remove(Keys.DEFAULT_PING_HOST)
            prefs.remove(Keys.MON_PASSIVE_INTERVAL_SEC)
            prefs.remove(Keys.MON_ACTIVE_ENABLED)
            prefs.remove(Keys.MON_ACTIVE_INTERVAL_MIN)
            prefs.remove(Keys.MON_ACTIVE_DURATION_SEC)
            prefs.remove(Keys.MON_RUN_DOWNLOAD)
            prefs.remove(Keys.MON_RUN_UPLOAD)
            prefs.remove(Keys.MON_RUN_PING)
            prefs.remove(Keys.MON_ALLOW_MOBILE)
            prefs.remove(Keys.MON_ALLOW_METERED)
            prefs.remove(Keys.MON_PAUSE_SCREEN_OFF)
            prefs.remove(Keys.MON_PAUSE_LOW_BATTERY)
            prefs.remove(Keys.MON_LOW_BATTERY_THRESHOLD)
            prefs.remove(Keys.MON_RETAIN_POINTS)
        }
    }
}
