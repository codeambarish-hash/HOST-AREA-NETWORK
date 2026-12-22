package com.example.optimization

import com.example.data.local.NetworkTransport
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.data.telemetry.NetworkSnapshot
import com.example.diagnostics.DnsQueryResult
import com.example.diagnostics.NetworkHealthReport

/**
 * Captures comparable real baselines from live Android telemetry and existing Phase 3/4 records.
 * Never fabricates missing values — unavailable metrics stay strictly null.
 */
object OptimizationBaselineCollector {

    fun transportLabel(snapshot: NetworkSnapshot): String = when (snapshot.transport) {
        NetworkTransport.WIFI -> "Wi-Fi"
        NetworkTransport.CELLULAR -> "Mobile"
        NetworkTransport.ETHERNET -> "Ethernet"
        NetworkTransport.VPN -> "VPN"
        NetworkTransport.BLUETOOTH -> "Bluetooth"
        NetworkTransport.NONE -> "Offline"
        NetworkTransport.UNKNOWN -> "Unknown"
    }

    fun captureFromSnapshot(
        snapshot: NetworkSnapshot,
        recentDiagnostic: DiagnosticSessionEntity? = null,
        recentDiagnosticId: Long? = null,
        recentSpeedTest: SpeedTestEntity? = null,
        dnsResult: DnsQueryResult? = null,
        healthReport: NetworkHealthReport? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): OptimizationMeasurementBaseline {
        val netLabel = transportLabel(snapshot)
        // Only borrow diagnostic/speed numbers if measured recently (<= 5 min) on same network type
        val freshDiag = recentDiagnostic?.takeIf {
            (nowMillis - it.timestamp) <= 5 * 60_000L &&
                it.networkType.equals(netLabel, ignoreCase = true)
        }
        val freshSpeed = recentSpeedTest?.takeIf {
            (nowMillis - it.timestamp) <= 5 * 60_000L &&
                it.networkType.equals(netLabel, ignoreCase = true)
        }
        val freshReport = healthReport?.takeIf {
            (nowMillis - it.timestampMillis) <= 5 * 60_000L
        }

        val lat = freshReport?.latencyResult?.avgMs ?: freshDiag?.averageLatency
        val jit = freshReport?.jitterResult?.averageJitterMs ?: freshDiag?.averageJitter
        val loss = freshReport?.probeReliabilityResult?.failureRatePercent ?: freshDiag?.packetLossOrProbeFailureRate
        val dnsMs = dnsResult?.responseTimeMs?.toDouble() ?: freshReport?.dnsResult?.responseTimeMs?.toDouble()

        val stability = when {
            !snapshot.isOnline -> "UNSTABLE"
            loss != null && loss > 5.0 -> "UNSTABLE"
            jit != null && jit > 40.0 -> "UNSTABLE"
            jit != null && jit >= 18.0 -> "VARIABLE"
            snapshot.isValidated -> "STABLE"
            else -> "VARIABLE"
        }

        return OptimizationMeasurementBaseline(
            timestampMillis = nowMillis,
            networkType = netLabel,
            diagnosticSessionId = recentDiagnosticId ?: freshDiag?.id,
            wifiRssiDbm = if (snapshot.wifiConnected) snapshot.wifiRssiDbm else null,
            cellularDbm = snapshot.nrSsRsrpDbm ?: snapshot.lteRsrpDbm ?: snapshot.cellularGenericDbm,
            downloadMbps = freshSpeed?.downloadAverageMbps,
            uploadMbps = freshSpeed?.uploadAverageMbps,
            latencyMs = lat,
            jitterMs = jit,
            probeFailureRate = loss,
            dnsResponseMs = dnsMs,
            stabilityLabel = stability,
            internetValidated = if (snapshot.isOnline) snapshot.isValidated else false
        )
    }

    fun summarizeBaseline(b: OptimizationMeasurementBaseline): String = buildList {
        add(b.networkType)
        b.wifiRssiDbm?.let { add("Wi-Fi $it dBm") }
        b.cellularDbm?.let { add("Cell $it dBm") }
        b.latencyMs?.let { add("Lat ${String.format(java.util.Locale.US, "%.0f ms", it)}") }
        b.jitterMs?.let { add("Jit ${String.format(java.util.Locale.US, "%.0f ms", it)}") }
        b.dnsResponseMs?.let { add("DNS ${String.format(java.util.Locale.US, "%.0f ms", it)}") }
        b.downloadMbps?.let { add("DL ${String.format(java.util.Locale.US, "%.1f Mbps", it)}") }
    }.joinToString(" • ")
}
