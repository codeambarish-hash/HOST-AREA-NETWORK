package com.example.mapping

import com.example.data.local.room.FloorPlanEntity
import com.example.data.local.room.LocationMeasurementEntity
import com.example.data.local.room.MeasurementPointEntity
import com.example.data.local.room.SavedLocationEntity

/**
 * Phase 5 location hierarchy node categories.
 */
enum class LocationNodeCategory(val storageKey: String, val label: String) {
    BUILDING("BUILDING", "Building"),
    FLOOR("FLOOR", "Floor"),
    ROOM("ROOM", "Room"),
    OUTDOOR("OUTDOOR", "Outdoor Area"),
    CUSTOM("CUSTOM", "Custom Location"),
    TEST_POINT("TEST_POINT", "Test Point");

    companion object {
        fun fromKey(key: String?): LocationNodeCategory {
            if (key.isNullOrBlank()) return CUSTOM
            return entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: CUSTOM
        }
    }
}

/**
 * Separate heatmap metric visualization modes.
 * Thresholds are strictly metric-specific; never mix Wi-Fi RSSI with cellular dBm, Mbps, or ms.
 */
enum class HeatmapMetric(val label: String, val shortLabel: String, val unit: String) {
    WIFI_RSSI("Wi-Fi RSSI", "RSSI", "dBm"),
    DOWNLOAD("Download Speed", "Download", "Mbps"),
    UPLOAD("Upload Speed", "Upload", "Mbps"),
    LATENCY("Latency", "Latency", "ms"),
    JIT("Jitter", "Jitter", "ms"),
    CELLULAR("Cellular Signal", "Cellular", "dBm");

    val compatibleTransport: HeatmapTransportFilter
        get() = when (this) {
            WIFI_RSSI -> HeatmapTransportFilter.WIFI
            CELLULAR -> HeatmapTransportFilter.MOBILE
            else -> HeatmapTransportFilter.WIFI
        }
}

/**
 * Separates Wi-Fi and Mobile measurements on the floor plan heatmap.
 */
enum class HeatmapTransportFilter(val label: String) {
    WIFI("Wi-Fi"),
    MOBILE("Mobile")
}

/**
 * Visual signal grade classification used on floor plan markers and legends.
 */
enum class SignalGrade(val label: String) {
    STRONG("Strong"),
    GOOD("Good"),
    MODERATE("Moderate"),
    WEAK("Weak"),
    VERY_WEAK("Very Weak"),
    NO_MEASUREMENT("No Measurement")
}

/**
 * Metric-specific legend band description.
 */
data class MetricLegendBand(
    val grade: SignalGrade,
    val rangeLabel: String
)

/**
 * Flattened node in the hierarchical Saved Locations tree.
 */
data class LocationTreeNode(
    val location: SavedLocationEntity,
    val depth: Int,
    val breadcrumb: String,
    val childCount: Int,
    val measurementCount: Int,
    val lastMeasuredAt: Long?
)

/**
 * Aggregated real measurement statistics for a single saved location.
 * Null values strictly represent missing/unavailable measurements, never zero.
 */
data class LocationStatsSummary(
    val locationId: Long,
    val locationName: String,
    val breadcrumb: String,
    val category: LocationNodeCategory,
    val totalCount: Int,
    val wifiCount: Int,
    val mobileCount: Int,
    val latestMeasurement: LocationMeasurementEntity?,
    val lastTestedAt: Long?,
    val avgWifiRssi: Double?,
    val bestWifiRssi: Int?,
    val avgCellularDbm: Double?,
    val bestCellularDbm: Int?,
    val avgDownloadMbps: Double?,
    val bestDownloadMbps: Double?,
    val avgUploadMbps: Double?,
    val bestUploadMbps: Double?,
    val avgLatencyMs: Double?,
    val bestLatencyMs: Double?,
    val avgJitterMs: Double?,
    val avgProbeFailureRate: Double?,
    val wifiRssiStdDev: Double?,
    val unstableCount: Int,
    val firstTestedAt: Long?,
    val dominantNetwork: String?
)

/**
 * Pairwise comparison between two saved locations on a compatible network transport.
 * Avoids declaring a winner when either side has fewer than 2 samples.
 */
data class LocationPairComparison(
    val locationA: LocationStatsSummary,
    val locationB: LocationStatsSummary,
    val transport: HeatmapTransportFilter,
    val sampleCountA: Int,
    val sampleCountB: Int,
    val dateRangeLabelA: String,
    val dateRangeLabelB: String,
    val hasSufficientSamples: Boolean,
    val summaryStatements: List<String>,
    val warningNote: String?
)

/**
 * Local location-intelligence finding derived strictly from stored Room records.
 */
data class LocationInsightItem(
    val id: String,
    val title: String,
    val locationName: String?,
    val metricValue: String,
    val detail: String,
    val sampleCount: Int,
    val isWarning: Boolean = false
)

/**
 * Single measured point resolved for the currently selected floor plan, metric, and transport.
 */
data class ResolvedHeatmapMarker(
    val point: MeasurementPointEntity,
    val location: SavedLocationEntity?,
    val metricValue: Double?,
    val grade: SignalGrade,
    val normalizedScore: Float?, // 0f (worst) .. 1f (best), null if unmeasured
    val sampleCount: Int,
    val lastTimestamp: Long?,
    val measurementMethod: String?
)

/**
 * Single cell in the optional transparent Inverse-Distance-Weighting (IDW) overlay.
 * Explicitly represents an estimate derived solely from nearby real measured markers.
 */
data class IdwCell(
    val normalizedX: Float,
    val normalizedY: Float,
    val estimatedScore: Float,
    val grade: SignalGrade
)

/**
 * Aggregated UI state for Phase 5 Smart Signal Mapping & Location Intelligence.
 */
data class Phase5UiState(
    val savedLocations: List<SavedLocationEntity> = emptyList(),
    val floorPlans: List<FloorPlanEntity> = emptyList(),
    val measurementPoints: List<MeasurementPointEntity> = emptyList(),
    val locationMeasurements: List<LocationMeasurementEntity> = emptyList(),
    val selectedFloorPlanId: Long? = null,
    val selectedMetric: HeatmapMetric = HeatmapMetric.WIFI_RSSI,
    val selectedTransport: HeatmapTransportFilter = HeatmapTransportFilter.WIFI,
    val showEstimatedInterpolation: Boolean = false,
    val isRecordingMeasurement: Boolean = false,
    val lastGpsTagSummary: String? = null
)
