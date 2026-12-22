package com.example.usage

import com.example.data.local.room.NetworkUsageBucketEntity
import com.example.data.local.room.NetworkUsageSessionEntity
import java.util.Locale

enum class UsagePeriod(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    CUSTOM("Custom")
}

enum class UsageNetworkFilter(val storageKey: String, val label: String) {
    ALL("ALL", "All Networks"),
    WIFI("WIFI", "Wi-Fi"),
    MOBILE("MOBILE", "Mobile")
}

object UsageNetworkTypes {
    const val WIFI = "WIFI"
    const val MOBILE = "MOBILE"
    const val OTHER = "OTHER"
}

object UsageSourceTypes {
    const val TRAFFIC_STATS_DELTA = "TRAFFIC_STATS_DELTA"
    const val NETWORK_STATS_MANAGER = "NETWORK_STATS_MANAGER"
}

data class UsageTotals(
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val hanRxBytes: Long = 0L,
    val hanTxBytes: Long = 0L,
    val isApproximate: Boolean = false,
    val hasData: Boolean = false
) {
    val totalBytes: Long get() = rxBytes + txBytes
    val hanTotalBytes: Long get() = hanRxBytes + hanTxBytes

    operator fun plus(other: UsageTotals): UsageTotals = UsageTotals(
        rxBytes = rxBytes + other.rxBytes,
        txBytes = txBytes + other.txBytes,
        hanRxBytes = hanRxBytes + other.hanRxBytes,
        hanTxBytes = hanTxBytes + other.hanTxBytes,
        isApproximate = isApproximate || other.isApproximate,
        hasData = hasData || other.hasData
    )
}

data class UsageSeriesPoint(
    val bucketMillis: Long,
    val label: String,
    val rxBytes: Long,
    val txBytes: Long,
    val wifiBytes: Long,
    val mobileBytes: Long,
    val isApproximate: Boolean = false
) {
    val totalBytes: Long get() = rxBytes + txBytes
}

data class UsageSummaryStats(
    val period: UsagePeriod,
    val rangeStartMillis: Long,
    val rangeEndMillis: Long,
    val totals: UsageTotals = UsageTotals(),
    val wifiTotals: UsageTotals = UsageTotals(),
    val mobileTotals: UsageTotals = UsageTotals(),
    val series: List<UsageSeriesPoint> = emptyList(),
    val averageDailyBytes: Long = 0L,
    val highestPeriodLabel: String? = null,
    val highestPeriodBytes: Long = 0L,
    val previousPeriodTotalBytes: Long? = null,
    val deltaVsPreviousPercent: Double? = null,
    val daysWithData: Int = 0
)

data class UsagePatternInsight(
    val id: String,
    val title: String,
    val description: String,
    val detail: String,
    val isWarning: Boolean = false
)

data class UsageLimitSettings(
    val alertsEnabled: Boolean = true,
    val dailyLimitEnabled: Boolean = false,
    val dailyLimitMb: Long = 2_048L,
    val weeklyLimitEnabled: Boolean = false,
    val weeklyLimitMb: Long = 10_240L,
    val monthlyLimitEnabled: Boolean = false,
    val monthlyLimitMb: Long = 51_200L,
    val wifiLimitEnabled: Boolean = false,
    val wifiLimitMb: Long = 102_400L,
    val mobileLimitEnabled: Boolean = false,
    val mobileLimitMb: Long = 20_480L,
    val enabledThresholds: Set<Int> = setOf(75, 90, 100)
) {
    companion object {
        val ALL_THRESHOLDS = listOf(50, 75, 90, 100)
        const val BYTES_PER_MB = 1_048_576L
    }
}

enum class UsageLimitScope(val storageKey: String, val label: String) {
    DAILY("DAILY", "Daily Limit"),
    WEEKLY("WEEKLY", "Weekly Limit"),
    MONTHLY("MONTHLY", "Monthly Limit"),
    WIFI("WIFI", "Wi-Fi Monthly Limit"),
    MOBILE("MOBILE", "Mobile Monthly Limit")
}

data class UsageLimitProgress(
    val scope: UsageLimitScope,
    val enabled: Boolean,
    val usedBytes: Long,
    val limitBytes: Long,
    val percentUsed: Double,
    val periodKey: String,
    val isApproximate: Boolean = false
) {
    val exceededThreshold: Int?
        get() = UsageLimitSettings.ALL_THRESHOLDS.lastOrNull { percentUsed >= it.toDouble() }
}

data class AppUsageEntry(
    val uid: Int,
    val packageName: String,
    val appName: String,
    val rxBytes: Long,
    val txBytes: Long
) {
    val totalBytes: Long get() = rxBytes + txBytes
}

enum class AppUsageAvailability {
    AVAILABLE,
    PERMISSION_REQUIRED,
    UNSUPPORTED
}

data class Phase8UsageUiState(
    val selectedPeriod: UsagePeriod = UsagePeriod.DAILY,
    val selectedNetworkFilter: UsageNetworkFilter = UsageNetworkFilter.ALL,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null,
    val summary: UsageSummaryStats? = null,
    val todayTotals: UsageTotals = UsageTotals(),
    val weekTotals: UsageTotals = UsageTotals(),
    val monthTotals: UsageTotals = UsageTotals(),
    val monthWifiTotals: UsageTotals = UsageTotals(),
    val monthMobileTotals: UsageTotals = UsageTotals(),
    val currentSession: NetworkUsageSessionEntity? = null,
    val recentBuckets: List<NetworkUsageBucketEntity> = emptyList(),
    val patterns: List<UsagePatternInsight> = emptyList(),
    val limitSettings: UsageLimitSettings = UsageLimitSettings(),
    val limitProgress: List<UsageLimitProgress> = emptyList(),
    val appUsageAvailability: AppUsageAvailability = AppUsageAvailability.PERMISSION_REQUIRED,
    val appUsageEntries: List<AppUsageEntry> = emptyList(),
    val isUsingExactNetworkStats: Boolean = false,
    val isTrackingSupported: Boolean = true,
    val lastSyncedMillis: Long? = null,
    val isLoading: Boolean = false,
    val statusNote: String? = null
)

object UsageByteFormatter {
    private const val KB = 1024.0
    private const val MB = KB * 1024.0
    private const val GB = MB * 1024.0

    fun format(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L).toDouble()
        return when {
            safe >= GB -> String.format(Locale.US, "%.2f GB", safe / GB)
            safe >= MB -> String.format(Locale.US, "%.1f MB", safe / MB)
            safe >= KB -> String.format(Locale.US, "%.0f KB", safe / KB)
            else -> "${bytes.coerceAtLeast(0L)} B"
        }
    }

    fun formatCompactMbLimit(mb: Long): String {
        return if (mb >= 1024L && mb % 1024L == 0L) {
            "${mb / 1024L} GB"
        } else if (mb >= 1024L) {
            String.format(Locale.US, "%.1f GB", mb / 1024.0)
        } else {
            "$mb MB"
        }
    }
}
