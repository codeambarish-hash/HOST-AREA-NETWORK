package com.example.production

enum class AuditStatus(val label: String) {
    COMPLETED("Completed"),
    NEEDS_IMPROVEMENT("Needs Improvement"),
    NOT_SUPPORTED("Not Supported"),
    PENDING("Pending")
}

enum class RetentionWindow(val days: Int?, val label: String) {
    DAYS_7(7, "7 days"),
    DAYS_30(30, "30 days"),
    DAYS_90(90, "90 days"),
    DAYS_180(180, "180 days"),
    DAYS_365(365, "1 year"),
    FOREVER(null, "Keep forever");

    companion object {
        fun fromDays(days: Int?): RetentionWindow =
            entries.firstOrNull { it.days == days } ?: DAYS_90
    }
}

data class RetentionSettings(
    val retentionWindow: RetentionWindow = RetentionWindow.DAYS_90,
    val autoCleanupEnabled: Boolean = false,
    val redactIdentifiersOnExport: Boolean = true,
    val adaptiveBatteryEnabled: Boolean = true,
    val pauseHeavyProbesOnLowBattery: Boolean = true
)

data class BatteryStatusSnapshot(
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false,
    val isPowerSaveMode: Boolean = false,
    val modeLabel: String = "Standard",
    val recommendedForegroundSec: Int = 2,
    val recommendedBackgroundSec: Int = 30,
    val recommendedWorkIntervalMin: Int = 15,
    val explanation: String = "Using standard monitoring intervals."
)

data class DatabaseTableStats(
    val tableName: String,
    val displayName: String,
    val rowCount: Int
)

data class DatabaseMaintenanceReport(
    val integrityPassed: Boolean = false,
    val integrityMessage: String = "Not checked yet",
    val totalRows: Int = 0,
    val tableStats: List<DatabaseTableStats> = emptyList(),
    val lastCleanupMillis: Long? = null,
    val lastDeletedCount: Int = 0,
    val checkedAtMillis: Long? = null
)

data class SecurityCheckResult(
    val id: String,
    val title: String,
    val passed: Boolean,
    val detail: String
)

data class PhaseAuditEntry(
    val phase: String,
    val feature: String,
    val status: AuditStatus,
    val note: String
)

data class Phase10ProductionUiState(
    val retentionSettings: RetentionSettings = RetentionSettings(),
    val batteryStatus: BatteryStatusSnapshot = BatteryStatusSnapshot(),
    val dbReport: DatabaseMaintenanceReport = DatabaseMaintenanceReport(),
    val securityChecks: List<SecurityCheckResult> = emptyList(),
    val phaseAudit: List<PhaseAuditEntry> = emptyList(),
    val isCheckingDb: Boolean = false,
    val isCleaningDb: Boolean = false,
    val appVersionName: String = "1.0.0",
    val appVersionCode: Int = 1
)
