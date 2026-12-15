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
        Index(value = ["eventType"])
    ]
)
data class NetworkEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val eventType: String,
    val previousNetworkType: String? = null,
    val currentNetworkType: String? = null,
    val description: String
)
