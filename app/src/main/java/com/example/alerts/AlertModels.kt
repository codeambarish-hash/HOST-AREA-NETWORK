package com.example.alerts

import com.example.data.local.room.NetworkAlertEntity

enum class AlertCategory(
    val storageKey: String,
    val label: String,
    val description: String,
    val channelId: String
) {
    CONNECTIVITY(
        storageKey = "CONNECTIVITY",
        label = "Connectivity",
        description = "Internet lost, restored, and prolonged offline alerts",
        channelId = NetworkNotificationChannels.CRITICAL_CONNECTIVITY
    ),
    WIFI(
        storageKey = "WIFI",
        label = "Wi-Fi",
        description = "Wi-Fi disconnected, reconnected, and weak signal alerts",
        channelId = NetworkNotificationChannels.SIGNAL_QUALITY
    ),
    CELLULAR(
        storageKey = "CELLULAR",
        label = "Mobile / Cellular",
        description = "Mobile unavailable, no cellular signal, and weak reception alerts",
        channelId = NetworkNotificationChannels.SIGNAL_QUALITY
    ),
    STABILITY(
        storageKey = "STABILITY",
        label = "Stability",
        description = "Repeated connection drops and unstable network alerts",
        channelId = NetworkNotificationChannels.PERFORMANCE
    ),
    PERFORMANCE(
        storageKey = "PERFORMANCE",
        label = "Performance",
        description = "High latency, high jitter, and slow speed degradation alerts",
        channelId = NetworkNotificationChannels.PERFORMANCE
    ),
    DNS(
        storageKey = "DNS",
        label = "DNS",
        description = "Repeated DNS resolution failure alerts",
        channelId = NetworkNotificationChannels.PERFORMANCE
    );

    companion object {
        fun fromKey(key: String?): AlertCategory =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: CONNECTIVITY
    }
}

enum class AlertSeverity(val storageKey: String, val label: String, val sortRank: Int) {
    CRITICAL("CRITICAL", "Critical", 0),
    HIGH("HIGH", "High", 1),
    MEDIUM("MEDIUM", "Medium", 2),
    LOW("LOW", "Low", 3),
    INFO("INFO", "Info", 4);

    companion object {
        fun fromKey(key: String?): AlertSeverity =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: INFO
    }
}

enum class AlertStatus(val storageKey: String, val label: String) {
    ACTIVE("ACTIVE", "Active"),
    RESOLVED("RESOLVED", "Resolved"),
    SUPPRESSED("SUPPRESSED", "Quiet / Suppressed");

    companion object {
        fun fromKey(key: String?): AlertStatus =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: ACTIVE
    }
}

enum class AlertSensitivity(
    val storageKey: String,
    val label: String,
    val weakWifiThresholdDbm: Int,
    val weakCellularThresholdDbm: Int,
    val highLatencyMs: Double,
    val highJitterMs: Double,
    val dropCountThreshold: Int,
    val slowDownloadMbps: Double
) {
    LOW(
        storageKey = "LOW",
        label = "Low",
        weakWifiThresholdDbm = -82,
        weakCellularThresholdDbm = -114,
        highLatencyMs = 180.0,
        highJitterMs = 55.0,
        dropCountThreshold = 5,
        slowDownloadMbps = 5.0
    ),
    BALANCED(
        storageKey = "BALANCED",
        label = "Balanced",
        weakWifiThresholdDbm = -75,
        weakCellularThresholdDbm = -108,
        highLatencyMs = 120.0,
        highJitterMs = 35.0,
        dropCountThreshold = 3,
        slowDownloadMbps = 10.0
    ),
    HIGH(
        storageKey = "HIGH",
        label = "High",
        weakWifiThresholdDbm = -70,
        weakCellularThresholdDbm = -102,
        highLatencyMs = 85.0,
        highJitterMs = 22.0,
        dropCountThreshold = 2,
        slowDownloadMbps = 20.0
    );

    companion object {
        fun fromKey(key: String?): AlertSensitivity =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: BALANCED
    }
}

object NetworkNotificationChannels {
    const val CRITICAL_CONNECTIVITY = "han_alerts_critical_connectivity"
    const val SIGNAL_QUALITY = "han_alerts_signal_quality"
    const val PERFORMANCE = "han_alerts_performance"
    const val GROUP_KEY_ALERTS = "com.example.han.ALERTS_GROUP"
}

data class AlertRuleSettings(
    val alertsMasterEnabled: Boolean = true,
    val enabledCategories: Set<AlertCategory> = AlertCategory.entries.toSet(),
    val sensitivity: AlertSensitivity = AlertSensitivity.BALANCED,
    val minIssueDurationSec: Int = 10,
    val cooldownMinutes: Int = 10,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val lockScreenPublic: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 22,
    val quietStartMinute: Int = 0,
    val quietEndHour: Int = 7,
    val quietEndMinute: Int = 0,
    val allowCriticalDuringQuietHours: Boolean = true,
    val monitorWifi: Boolean = true,
    val monitorMobile: Boolean = true,
    val monitorEthernet: Boolean = true,
    val backgroundMonitoringEnabled: Boolean = false,
    val batteryConsciousMode: Boolean = true,
    val backgroundCheckIntervalMinutes: Int = 15,
    val monitoringPaused: Boolean = false
)

data class WidgetDisplayPreferences(
    val showTrafficSourceLabel: Boolean = true,
    val showUploadOnSpeedometer: Boolean = true,
    val showSignalOnCompact: Boolean = true,
    val showTimestampOnCompact: Boolean = true,
    val staleThresholdMinutes: Int = 30
)

data class EvaluatedAlertEvent(
    val alertKey: String,
    val category: AlertCategory,
    val title: String,
    val message: String,
    val networkType: String,
    val severity: AlertSeverity,
    val isResolution: Boolean = false,
    val relatedRecordId: Long? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class Phase7AlertsUiState(
    val rules: AlertRuleSettings = AlertRuleSettings(),
    val widgetPrefs: WidgetDisplayPreferences = WidgetDisplayPreferences(),
    val activeAlerts: List<NetworkAlertEntity> = emptyList(),
    val alertHistory: List<NetworkAlertEntity> = emptyList(),
    val isQuietHoursActiveNow: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val isBackgroundServiceRunning: Boolean = false,
    val isPeriodicCheckScheduled: Boolean = false,
    val lastBackgroundCheckMillis: Long? = null,
    val selectedHistoryCategory: AlertCategory? = null,
    val showOnlyActiveInHistory: Boolean = false
)
