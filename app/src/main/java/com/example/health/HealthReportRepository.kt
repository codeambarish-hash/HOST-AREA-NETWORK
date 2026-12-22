package com.example.health

import com.example.data.local.room.NetworkHealthReportDao
import com.example.data.local.room.NetworkHealthReportEntity
import kotlinx.coroutines.flow.Flow
import java.util.Locale

class HealthReportRepository(
    private val dao: NetworkHealthReportDao
) {
    fun observeRecent(limit: Int = 100): Flow<List<NetworkHealthReportEntity>> =
        dao.observeRecent(limit)

    suspend fun insert(report: NetworkHealthReportEntity): Long =
        dao.insert(report)

    suspend fun getLatestSnapshot(): NetworkHealthReportEntity? =
        dao.getLatestSnapshot()

    suspend fun getAllSnapshot(): List<NetworkHealthReportEntity> =
        dao.getAllSnapshot()

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun deleteAll() = dao.deleteAll()

    companion object {
        /**
         * Compare two saved diagnostic reports side-by-side (newer vs older).
         * Keeps unavailable metric deltas strictly null rather than inventing zeros.
         */
        fun compareReports(
            first: NetworkHealthReportEntity,
            second: NetworkHealthReportEntity
        ): HealthReportComparison {
            val newer = if (first.timestamp >= second.timestamp) first else second
            val older = if (first.timestamp >= second.timestamp) second else first

            val scoreDelta = newer.healthScore - older.healthScore
            val stabilityDelta = if (newer.stabilityPercent != null && older.stabilityPercent != null) {
                newer.stabilityPercent - older.stabilityPercent
            } else null
            val latencyDelta = if (newer.latencyMs != null && older.latencyMs != null) {
                newer.latencyMs - older.latencyMs
            } else null
            val lossDelta = if (newer.packetLossPercent != null && older.packetLossPercent != null) {
                newer.packetLossPercent - older.packetLossPercent
            } else null
            val signalDelta = if (newer.signalDbm != null && older.signalDbm != null) {
                newer.signalDbm - older.signalDbm
            } else null

            val summary = buildString {
                when {
                    scoreDelta > 3 -> append("Health score improved by +$scoreDelta points (${older.healthScore} → ${newer.healthScore}).")
                    scoreDelta < -3 -> append("Health score dropped by $scoreDelta points (${older.healthScore} → ${newer.healthScore}).")
                    else -> append("Health score remained steady (${older.healthScore} → ${newer.healthScore}).")
                }
                if (latencyDelta != null) {
                    val sign = if (latencyDelta > 0) "+" else ""
                    append(" Latency $sign${String.format(Locale.US, "%.0f", latencyDelta)} ms.")
                }
                if (signalDelta != null) {
                    val sign = if (signalDelta > 0) "+" else ""
                    append(" Signal $sign$signalDelta dBm.")
                }
            }

            return HealthReportComparison(
                newer = newer,
                older = older,
                scoreDelta = scoreDelta,
                stabilityDeltaPercent = stabilityDelta,
                latencyDeltaMs = latencyDelta,
                packetLossDeltaPercent = lossDelta,
                signalDeltaDbm = signalDelta,
                summary = summary
            )
        }
    }
}
