package com.example.data.local.room

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persistent local Room entity storing a single immutable network diagnostic observation.
 * Every new measurement inserts a new timestamped row (auto-generated primary key);
 * historical records are never overwritten.
 *
 * All hardware/network fields that are unavailable or unsupported on a device stay null
 * rather than being coerced to fake zeros.
 */
@Entity(
    tableName = "signal_diagnostics",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["networkType"])
    ]
)
data class SignalDiagnosticEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val networkType: String,
    val wifiSSID: String? = null,
    val wifiSignalDbm: Int? = null,
    val wifiFrequency: Int? = null,
    val wifiChannel: Int? = null,
    val wifiLinkSpeed: Int? = null,
    val cellularOperator: String? = null,
    val cellularNetworkType: String? = null,
    val cellularSignalStrength: Int? = null,
    val lteRsrp: Int? = null,
    val lteRsrq: Int? = null,
    val lteSinr: Int? = null,
    val downloadSpeedMbps: Double? = null,
    val uploadSpeedMbps: Double? = null,
    val pingMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPercentage: Double? = null,
    val connectionStatus: String,
    val signalQuality: String,
    val diagnosticSummary: String
)

/**
 * Persistent local Room entity storing completed (or failed) exact 8-second speed test runs.
 */
@Entity(
    tableName = "speed_tests",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["networkType"])
    ]
)
data class SpeedTestEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val networkType: String,
    val downloadAverageMbps: Double? = null,
    val uploadAverageMbps: Double? = null,
    val downloadDurationSeconds: Double = 8.0,
    val uploadDurationSeconds: Double = 8.0,
    val pingMs: Double? = null,
    val jitterMs: Double? = null,
    val testEndpoint: String,
    val testStatus: String
)

/**
 * Persistent local Room entity recording connectivity transitions, optimization runs,
 * and verified manual recovery events.
 */
@Entity(
    tableName = "network_events",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["eventType"]),
        Index(value = ["sessionId"])
    ]
)
data class NetworkEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val eventType: String,
    val previousNetworkType: String? = null,
    val currentNetworkType: String? = null,
    val description: String,
    val sessionId: Long? = null,
    val previousState: String? = null,
    val currentState: String? = null,
    val duration: Long? = null
)

/**
 * Persistent local Room entity recording a Phase 1 live monitoring session summary.
 * Tracks actual connected/disconnected durations and interruption counts.
 */
@Entity(
    tableName = "network_monitoring_sessions",
    indices = [
        Index(value = ["startTime"]),
        Index(value = ["monitoringStatus"])
    ]
)
data class NetworkMonitoringSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val startTime: Long,
    val endTime: Long? = null,
    val networkType: String,
    val totalConnectedDuration: Long = 0L,
    val totalDisconnectedDuration: Long = 0L,
    val interruptionCount: Int = 0,
    val internetChangeCount: Int = 0,
    val longestConnectionDuration: Long = 0L,
    val monitoringStatus: String
)

/**
 * Persistent local Room entity storing periodically aggregated (e.g. every 30s)
 * TrafficStats byte-rate snapshots so high-frequency 1s ticks never bloat storage.
 */
@Entity(
    tableName = "network_traffic_snapshots",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["sessionId"])
    ]
)
data class NetworkTrafficSnapshotEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val downloadBytesPerSecond: Long,
    val uploadBytesPerSecond: Long,
    val appDownloadBytesPerSecond: Long? = null,
    val appUploadBytesPerSecond: Long? = null,
    val networkType: String? = null,
    val sessionId: Long? = null
)

/**
 * Persistent local Room entity storing rate-limited aggregated Wi-Fi and cellular
 * signal measurements for Phase 2 historical inspection and statistics graphs.
 * Unavailable hardware/modem metrics stay strictly null.
 */
@Entity(
    tableName = "signal_measurements",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["networkType"])
    ]
)
data class SignalMeasurementEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val networkType: String,
    val signalDbm: Int? = null,
    val wifiRssi: Int? = null,
    val wifiFrequency: Int? = null,
    val wifiChannel: Int? = null,
    val wifiLinkSpeed: Int? = null,
    val cellularTechnology: String? = null,
    val lteRsrp: Int? = null,
    val lteRsrq: Int? = null,
    val lteRssnr: Int? = null,
    val nrSsRsrp: Int? = null,
    val nrSsRsrq: Int? = null,
    val nrSsSinr: Int? = null
)

/**
 * Persistent local Room entity storing a completed or interrupted Phase 3 diagnostic session.
 */
@Entity(
    tableName = "diagnostic_sessions",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["networkType"]),
        Index(value = ["overallStatus"])
    ]
)
data class DiagnosticSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val networkType: String,
    val internetStatus: String,
    val overallStatus: String,
    val averageLatency: Double? = null,
    val averageJitter: Double? = null,
    val packetLossOrProbeFailureRate: Double? = null,
    val probeMethodLabel: String? = null,
    val dnsStatus: String? = null,
    val gatewayStatus: String? = null,
    val httpsStatus: String? = null,
    val summary: String,
    val interrupted: Boolean = false
)

/**
 * Persistent local Room entity storing individual DNS diagnostic records linked to a session.
 */
@Entity(
    tableName = "dns_diagnostics",
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["timestamp"])
    ]
)
data class DnsDiagnosticEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val sessionId: Long,
    val resolverAddress: String,
    val domain: String,
    val responseTime: Long? = null,
    val resolvedAddress: String? = null,
    val success: Boolean,
    val errorMessage: String? = null,
    val timestamp: Long
)

/**
 * Persistent local Room entity storing individual latency probe records linked to a session.
 */
@Entity(
    tableName = "latency_diagnostics",
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["timestamp"])
    ]
)
data class LatencyDiagnosticEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val sessionId: Long,
    val destination: String,
    val probeMethod: String,
    val latency: Double? = null,
    val success: Boolean,
    val timestamp: Long
)

/**
 * Persistent local Room entity storing a Phase 4 generated network insight (pattern or trend).
 * Uses insightKey for deduplication so repeated analyses do not spam duplicate rows.
 */
@Entity(
    tableName = "network_insights",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["insightType"]),
        Index(value = ["insightKey"]),
        Index(value = ["dismissed"])
    ]
)
data class NetworkInsightEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val insightKey: String,
    val insightType: String,
    val title: String,
    val description: String,
    val evidence: String,
    val severity: String,
    val timestamp: Long,
    val relatedMetric: String? = null,
    val sampleCount: Int = 0,
    val dismissed: Boolean = false
)

/**
 * Persistent local Room entity storing a Phase 4 detected statistical network anomaly.
 */
@Entity(
    tableName = "network_anomalies",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["metricType"]),
        Index(value = ["anomalyKey"]),
        Index(value = ["dismissed"])
    ]
)
data class NetworkAnomalyEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val anomalyKey: String,
    val metricType: String,
    val previousValue: Double? = null,
    val currentValue: Double,
    val baselineValue: Double,
    val deviation: Double,
    val severity: String,
    val timestamp: Long,
    val explanation: String,
    val dismissed: Boolean = false
)

/**
 * Persistent local Room entity storing a Phase 4 local rule-based recommendation.
 */
@Entity(
    tableName = "network_recommendations",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["recommendationType"]),
        Index(value = ["dedupKey"]),
        Index(value = ["dismissed"])
    ]
)
data class NetworkRecommendationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val recommendationType: String,
    val dedupKey: String,
    val title: String,
    val description: String,
    val evidence: String,
    val timestamp: Long,
    val dismissed: Boolean = false,
    val relatedAnomalyId: Long? = null
)

/**
 * Phase 5: Hierarchical saved location (Building -> Floor -> Room / Outdoor / Custom / Test Point).
 * GPS coordinates are strictly optional; manual creation works without location permission.
 */
@Entity(
    tableName = "saved_locations",
    indices = [
        Index(value = ["parentLocationId"]),
        Index(value = ["category"]),
        Index(value = ["updatedAt"])
    ]
)
data class SavedLocationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val parentLocationId: Long? = null,
    val category: String,
    val description: String? = null,
    val buildingName: String? = null,
    val floorName: String? = null,
    val roomName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val createdAt: Long,
    val updatedAt: Long
)

/**
 * Phase 5: Local floor-plan reference. Image file lives in app-private storage (never BLOB in Room).
 * imagePath may be null when a user creates a blank architectural grid blueprint.
 */
@Entity(
    tableName = "floor_plans",
    indices = [
        Index(value = ["buildingLocationId"]),
        Index(value = ["updatedAt"])
    ]
)
data class FloorPlanEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val buildingLocationId: Long? = null,
    val floorName: String,
    val name: String,
    val imagePath: String? = null,
    val createdAt: Long,
    val updatedAt: Long
)

/**
 * Phase 5: Interactive normalized measurement marker placed on a floor plan.
 * normalizedX / normalizedY are in [0.0, 1.0] so markers stay aligned across zoom/pan/rotation.
 */
@Entity(
    tableName = "measurement_points",
    indices = [
        Index(value = ["floorPlanId"]),
        Index(value = ["locationId"])
    ]
)
data class MeasurementPointEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val floorPlanId: Long,
    val locationId: Long? = null,
    val label: String,
    val normalizedX: Float,
    val normalizedY: Float,
    val createdAt: Long
)

/**
 * Phase 5: Append-only real network measurement linked to a SavedLocationEntity.
 * Missing hardware/network values remain strictly null (never coerced to zero).
 */
@Entity(
    tableName = "location_measurements",
    indices = [
        Index(value = ["locationId"]),
        Index(value = ["measurementTimestamp"]),
        Index(value = ["networkType"])
    ]
)
data class LocationMeasurementEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val locationId: Long?,
    val measurementTimestamp: Long,
    val networkType: String,
    val downloadSpeed: Double? = null,
    val uploadSpeed: Double? = null,
    val latency: Double? = null,
    val jitter: Double? = null,
    val probeFailureRate: Double? = null,
    val wifiRssi: Int? = null,
    val wifiFrequency: Int? = null,
    val wifiChannel: Int? = null,
    val cellularDbm: Int? = null,
    val cellularMetricLabel: String? = null,
    val stability: String? = null,
    val internetAvailable: Boolean? = null,
    val measurementMethod: String = "Live snapshot",
    val sourceDiagnosticId: Long? = null,
    val latitude: Double? = null,
    val longitude: Double? = null
)

/**
 * Phase 6: Persistent optimization and guided troubleshooting session.
 * Supports resuming interrupted workflows across app restarts.
 */
@Entity(
    tableName = "optimization_sessions",
    indices = [
        Index(value = ["problemType"]),
        Index(value = ["status"]),
        Index(value = ["startedAt"])
    ]
)
data class OptimizationSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val problemKey: String,
    val problemType: String,
    val problemTitle: String,
    val recommendationId: String? = null,
    val workflowType: String,
    val currentStepIndex: Int = 0,
    val status: String, // IN_PROGRESS, COMPLETED, CANCELLED, FAILED
    val startedAt: Long,
    val completedAt: Long? = null,
    val resultClassification: String? = null, // IMPROVED, NO_SIGNIFICANT_CHANGE, DECREASED, INCONCLUSIVE
    val userConfirmed: Boolean = true,
    val baselineNetworkType: String? = null,
    val afterNetworkType: String? = null,
    val baselineSnapshotSummary: String? = null,
    val afterSnapshotSummary: String? = null,
    val userFeedback: String? = null,
    val failureReason: String? = null
)

/**
 * Phase 6: Step/action record belonging to an OptimizationSessionEntity.
 * Clearly distinguishes automated HAN checks from user-performed system actions.
 */
@Entity(
    tableName = "optimization_actions",
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["actionStatus"]),
        Index(value = ["startedAt"])
    ]
)
data class OptimizationActionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val sessionId: Long,
    val stepIndex: Int,
    val actionType: String,
    val actionDescription: String,
    val isUserAction: Boolean = false,
    val actionStatus: String, // COMPLETED, SKIPPED, OPENED_SETTINGS, UNAVAILABLE, FAILED, CANCELLED
    val startedAt: Long,
    val completedAt: Long? = null,
    val failureReason: String? = null
)

/**
 * Phase 6: Before-and-after verification comparison linked to an OptimizationSessionEntity.
 * Reuses existing DiagnosticSessionEntity IDs when available; missing metrics stay strictly null.
 */
@Entity(
    tableName = "optimization_comparisons",
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["createdAt"])
    ]
)
data class OptimizationComparisonEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val sessionId: Long,
    val baselineDiagnosticId: Long? = null,
    val afterDiagnosticId: Long? = null,
    val baselineNetworkType: String? = null,
    val afterNetworkType: String? = null,
    val networkChanged: Boolean = false,
    val baselineRssi: Int? = null,
    val afterRssi: Int? = null,
    val baselineCellularDbm: Int? = null,
    val afterCellularDbm: Int? = null,
    val baselineDownloadMbps: Double? = null,
    val afterDownloadMbps: Double? = null,
    val baselineUploadMbps: Double? = null,
    val afterUploadMbps: Double? = null,
    val baselineLatencyMs: Double? = null,
    val afterLatencyMs: Double? = null,
    val baselineJitterMs: Double? = null,
    val afterJitterMs: Double? = null,
    val baselineProbeFailureRate: Double? = null,
    val afterProbeFailureRate: Double? = null,
    val baselineDnsMs: Double? = null,
    val afterDnsMs: Double? = null,
    val comparisonResult: String, // IMPROVED, NO_SIGNIFICANT_CHANGE, DECREASED, INCONCLUSIVE
    val summaryText: String,
    val createdAt: Long
)

/**
 * Phase 7: Persistent local Room entity storing smart network alerts and notification history.
 * Tracks ongoing vs resolved status, timestamps, and optional references to Phase 1-6 records.
 */
@Entity(
    tableName = "network_alerts",
    indices = [
        Index(value = ["alertKey"]),
        Index(value = ["category"]),
        Index(value = ["status"]),
        Index(value = ["severity"]),
        Index(value = ["startedAt"])
    ]
)
data class NetworkAlertEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val alertKey: String,
    val category: String,
    val title: String,
    val description: String,
    val networkType: String,
    val severity: String,
    val status: String, // ACTIVE, RESOLVED, SUPPRESSED
    val startedAt: Long,
    val resolvedAt: Long? = null,
    val relatedRecordId: Long? = null,
    val notified: Boolean = false
)

/**
 * Phase 8: Persistent local Room entity storing hourly aggregated data consumption buckets.
 * Strictly separates device-wide traffic (per WIFI/MOBILE/OTHER classification) from HAN's own UID traffic.
 * Unique composite index on (hourBucketMillis, networkType) prevents double-counting.
 */
@Entity(
    tableName = "network_usage_buckets",
    indices = [
        Index(value = ["hourBucketMillis", "networkType"], unique = true),
        Index(value = ["hourBucketMillis"]),
        Index(value = ["networkType"])
    ]
)
data class NetworkUsageBucketEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val hourBucketMillis: Long,
    val networkType: String, // WIFI, MOBILE, OTHER
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val hanRxBytes: Long = 0L,
    val hanTxBytes: Long = 0L,
    val source: String = "TRAFFIC_STATS_DELTA", // TRAFFIC_STATS_DELTA, NETWORK_STATS_MANAGER
    val isApproximate: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Phase 8: Persistent local Room entity recording data consumed strictly during a single HAN monitoring session.
 * Kept separate from cumulative device totals so users never confuse session traffic with daily/monthly totals.
 */
@Entity(
    tableName = "network_usage_sessions",
    indices = [
        Index(value = ["startedAt"]),
        Index(value = ["monitoringSessionId"]),
        Index(value = ["networkType"])
    ]
)
data class NetworkUsageSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val monitoringSessionId: Long? = null,
    val startedAt: Long,
    val endedAt: Long? = null,
    val networkType: String, // WIFI, MOBILE, MIXED, OTHER
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val hanRxBytes: Long = 0L,
    val hanTxBytes: Long = 0L,
    val isApproximate: Boolean = false
)

/**
 * Phase 9: Persistent local Room entity storing One-Tap Network Health Diagnostic Reports.
 * Preserves actual measured snapshot metrics (nullable when unavailable), detected issues,
 * contextual recommendations, stability percentage, and optional linked diagnostic session ID.
 */
@Entity(
    tableName = "network_health_reports",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["networkType"]),
        Index(value = ["statusLabel"]),
        Index(value = ["healthScore"])
    ]
)
data class NetworkHealthReportEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val networkType: String,
    val healthScore: Int,
    val statusLabel: String, // Excellent, Good, Fair, Poor, No Connection
    val stabilityPercent: Double? = null,
    val latencyMs: Double? = null,
    val packetLossPercent: Double? = null,
    val dnsMs: Long? = null,
    val signalDbm: Int? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val interruptionCount: Int = 0,
    val issueCount: Int = 0,
    val recommendationCount: Int = 0,
    val issuesSummary: String = "",
    val recommendationsSummary: String = "",
    val summaryText: String = "",
    val linkedDiagnosticSessionId: Long? = null
)

/**
 * Room entity storing saved geographical signal places and their corresponding
 * network signal quality ratings (1–5 stars + quality label).
 * Optional coordinates are nullable so manual creation works without GPS permission.
 */
@Entity(
    tableName = "saved_signal_places",
    indices = [
        Index(value = ["category"]),
        Index(value = ["signalRating"]),
        Index(value = ["updatedAtMillis"])
    ]
)
data class SavedSignalPlaceEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val building: String? = null,
    val floor: String? = null,
    val category: String,
    val description: String? = null,
    val notes: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationLabel: String? = null,
    val signalRating: Int? = null,
    val signalQualityLabel: String = "Unrated",
    val lastWifiRssiDbm: Int? = null,
    val lastCellularDbm: Int? = null,
    val lastDownloadMbps: Double? = null,
    val lastTransport: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)
