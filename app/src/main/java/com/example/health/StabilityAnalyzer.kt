package com.example.health

import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SignalMeasurementEntity
import java.util.Locale
import kotlin.math.sqrt

/**
 * Pure local stability analyzer computing:
 * - Connection stability percentage
 * - Interruption & recovery counts
 * - Latency consistency (standard deviation)
 * - Signal fluctuation (dBm min/max/spread)
 * - Historical comparison against older stored readings
 */
object StabilityAnalyzer {

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun analyze(
        events: List<NetworkEventEntity>,
        signals: List<SignalMeasurementEntity>,
        diagnosticSessions: List<DiagnosticSessionEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        windowMillis: Long = DAY_MS
    ): StabilityAnalysisReport {
        val currentStart = nowMillis - windowMillis
        val previousStart = currentStart - windowMillis

        val recentEvents = events.filter { it.timestamp >= currentStart }
        val olderEvents = events.filter { it.timestamp in previousStart until currentStart }

        val recentInterruptions = recentEvents.count { isInterruptionEvent(it) }
        val recentRecoveries = recentEvents.count { isRecoveryEvent(it) }

        val olderInterruptions = olderEvents.count { isInterruptionEvent(it) }

        // Stability percentage from real events & diagnostic sessions.
        val recentSessions = diagnosticSessions.filter { it.timestamp >= currentStart }
        val recentLossAvg = recentSessions.mapNotNull { it.packetLossOrProbeFailureRate }
            .takeIf { it.isNotEmpty() }
            ?.average()

        val hasData = recentEvents.isNotEmpty() || recentSessions.isNotEmpty()
        val stabilityPercent = if (hasData) {
            val eventPenalty = (recentInterruptions * 5.0).coerceAtMost(50.0)
            val lossPenalty = (recentLossAvg ?: 0.0).coerceIn(0.0, 50.0) * 0.8
            (100.0 - eventPenalty - lossPenalty).coerceIn(0.0, 100.0)
        } else {
            null
        }

        val historicalStabilityPercent = if (olderEvents.isNotEmpty()) {
            (100.0 - (olderInterruptions * 5.0).coerceAtMost(50.0)).coerceIn(0.0, 100.0)
        } else {
            null
        }

        val historicalDelta = if (stabilityPercent != null && historicalStabilityPercent != null) {
            stabilityPercent - historicalStabilityPercent
        } else {
            null
        }

        // Latency consistency (stddev across real diagnostic sessions)
        val latencies = recentSessions.mapNotNull { it.averageLatency }.filter { it.isFinite() && it > 0.0 }
        val meanLatency = latencies.takeIf { it.isNotEmpty() }?.average()
        val latencyStdDev = if (latencies.size >= 2) {
            val mean = latencies.average()
            sqrt(latencies.sumOf { (it - mean) * (it - mean) } / latencies.size)
        } else {
            null
        }
        val latencyConsistencyLabel = when {
            latencyStdDev == null -> if (latencies.size == 1) "Need 2+ samples" else "Unavailable"
            latencyStdDev <= 12.0 -> "Very consistent"
            latencyStdDev <= 28.0 -> "Moderate variation"
            else -> "Erratic"
        }

        // Signal fluctuation (dBm spread across recent stored signal measurements)
        val recentDbm = signals.filter { it.timestamp >= currentStart }
            .mapNotNull { it.wifiRssi ?: it.signalDbm ?: it.nrSsRsrp ?: it.lteRsrp }
        val signalMin = recentDbm.minOrNull()
        val signalMax = recentDbm.maxOrNull()
        val signalSpread = if (signalMin != null && signalMax != null) signalMax - signalMin else null
        val signalFluctuationLabel = when {
            signalSpread == null -> "Unavailable"
            signalSpread <= 6 -> "Steady"
            signalSpread <= 14 -> "Moderate fluctuation"
            else -> "High fluctuation"
        }

        val sampleCount = recentSessions.size + recentDbm.size
        val summary = buildString {
            if (stabilityPercent == null) {
                append("No recent events or diagnostics yet. Run Diagnose Network to start building a stability baseline.")
            } else {
                append("Stability is ${String.format(Locale.US, "%.0f", stabilityPercent)}% over the last 24h ")
                append("with $recentInterruptions interruption(s) and $recentRecoveries recovery event(s).")
                if (historicalDelta != null) {
                    val sign = if (historicalDelta >= 0) "+" else ""
                    append(" ($sign${String.format(Locale.US, "%.0f", historicalDelta)}% vs previous 24h.)")
                }
            }
        }

        return StabilityAnalysisReport(
            windowLabel = "Last 24 hours",
            stabilityPercent = stabilityPercent,
            interruptionCount = recentInterruptions,
            recoveryCount = recentRecoveries,
            meanLatencyMs = meanLatency,
            latencyStdDevMs = latencyStdDev,
            latencyConsistencyLabel = latencyConsistencyLabel,
            signalMinDbm = signalMin,
            signalMaxDbm = signalMax,
            signalSpreadDbm = signalSpread,
            signalFluctuationLabel = signalFluctuationLabel,
            historicalStabilityPercent = historicalStabilityPercent,
            historicalDeltaPercent = historicalDelta,
            sampleCount = sampleCount,
            eventCount = recentEvents.size,
            summary = summary
        )
    }

    private fun isInterruptionEvent(event: NetworkEventEntity): Boolean {
        val type = event.eventType.uppercase(Locale.US)
        val state = (event.currentState ?: "").uppercase(Locale.US)
        return type.contains("LOST") ||
            type.contains("DISCONNECT") ||
            type.contains("INTERRUPT") ||
            type.contains("DROP") ||
            state == "DISCONNECTED" ||
            state == "OFFLINE"
    }

    private fun isRecoveryEvent(event: NetworkEventEntity): Boolean {
        val type = event.eventType.uppercase(Locale.US)
        val state = (event.currentState ?: "").uppercase(Locale.US)
        return type.contains("RESTOR") ||
            type.contains("RECONNECT") ||
            type.contains("RECOVER") ||
            (type.contains("CONNECTED") && !type.contains("DISCONNECT") && state == "VALIDATED")
    }
}
