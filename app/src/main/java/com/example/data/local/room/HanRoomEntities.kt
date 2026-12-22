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

