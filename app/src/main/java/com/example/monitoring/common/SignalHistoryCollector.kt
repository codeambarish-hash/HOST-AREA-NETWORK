package com.example.monitoring.common

import com.example.data.local.NetworkTransport
import com.example.data.local.room.HanDiagnosticsRepository
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.telemetry.NetworkSnapshot

/**
 * Rate-limited aggregated collector that prevents excessive Room writes while preserving
 * accurate Wi-Fi and cellular historical trends (default 30s aggregation window).
 */
class SignalHistoryCollector(
    private val aggregationWindowMs: Long = DEFAULT_AGGREGATION_WINDOW_MS
) {
    private var windowStartMillis: Long = 0L
    private var lastNetworkType: String? = null
    private var lastSnapshot: NetworkSnapshot? = null

    private val wifiRssiSamples = mutableListOf<Int>()
    private val cellularDbmSamples = mutableListOf<Int>()
    private val lteRsrpSamples = mutableListOf<Int>()
    private val lteRsrqSamples = mutableListOf<Int>()
    private val lteRssnrSamples = mutableListOf<Int>()
    private val nrRsrpSamples = mutableListOf<Int>()
    private val nrRsrqSamples = mutableListOf<Int>()
    private val nrSinrSamples = mutableListOf<Int>()
    private val wifiLinkSpeedSamples = mutableListOf<Int>()

    /**
     * Records one live snapshot into the in-memory aggregation window.
     * Returns a ready-to-insert [SignalMeasurementEntity] when the window elapses
     * or when the active transport switches.
     */
    fun record(snapshot: NetworkSnapshot): SignalMeasurementEntity? {
        val netType = HanDiagnosticsRepository.normalizeNetworkType(snapshot.transport)
        val hasRelevantMetric = snapshot.wifiRssiDbm != null ||
            snapshot.primaryCellularDbm != null ||
            snapshot.lteRsrpDbm != null ||
            snapshot.nrSsRsrpDbm != null

        if (!hasRelevantMetric) return null

        val now = snapshot.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
        var flushed: SignalMeasurementEntity? = null

        if (lastNetworkType != null && lastNetworkType != netType && hasSamples()) {
            flushed = flush(now)
        }

        if (windowStartMillis == 0L) {
            windowStartMillis = now
        }
        lastNetworkType = netType
        lastSnapshot = snapshot

        snapshot.wifiRssiDbm?.let { wifiRssiSamples.add(it) }
        snapshot.wifiLinkSpeedMbps?.let { wifiLinkSpeedSamples.add(it) }
        snapshot.primaryCellularDbm?.let { cellularDbmSamples.add(it) }
        snapshot.lteRsrpDbm?.let { lteRsrpSamples.add(it) }
        snapshot.lteRsrqDb?.let { lteRsrqSamples.add(it) }
        snapshot.lteRssnrDb?.let { lteRssnrSamples.add(it) }
        snapshot.nrSsRsrpDbm?.let { nrRsrpSamples.add(it) }
        snapshot.nrSsRsrqDb?.let { nrRsrqSamples.add(it) }
        snapshot.nrSsSinrDb?.let { nrSinrSamples.add(it) }

        if (flushed == null && (now - windowStartMillis) >= aggregationWindowMs) {
            flushed = flush(now)
        }
        return flushed
    }

    /**
     * Flushes any pending samples into a single averaged [SignalMeasurementEntity].
     */
    fun flush(timestampMillis: Long = System.currentTimeMillis()): SignalMeasurementEntity? {
        if (!hasSamples()) return null
        val snap = lastSnapshot
        val netType = lastNetworkType ?: HanDiagnosticsRepository.NETWORK_TYPE_NONE
        val isWifi = snap?.transport == NetworkTransport.WIFI
        val avgWifiRssi = wifiRssiSamples.avgIntOrNull()
        val avgCellularDbm = cellularDbmSamples.avgIntOrNull()

        val entity = SignalMeasurementEntity(
            id = 0L,
            timestamp = timestampMillis,
            networkType = netType,
            signalDbm = if (isWifi) avgWifiRssi else (avgCellularDbm ?: avgWifiRssi),
            wifiRssi = avgWifiRssi,
            wifiFrequency = snap?.wifiFrequencyMhz,
            wifiChannel = snap?.wifiChannel,
            wifiLinkSpeed = wifiLinkSpeedSamples.avgIntOrNull(),
            cellularTechnology = snap?.cellularGeneration?.label ?: snap?.cellularType,
            lteRsrp = lteRsrpSamples.avgIntOrNull(),
            lteRsrq = lteRsrqSamples.avgIntOrNull(),
            lteRssnr = lteRssnrSamples.avgIntOrNull(),
            nrSsRsrp = nrRsrpSamples.avgIntOrNull(),
            nrSsRsrq = nrRsrqSamples.avgIntOrNull(),
            nrSsSinr = nrSinrSamples.avgIntOrNull()
        )
        reset()
        return entity
    }

    private fun hasSamples(): Boolean =
        wifiRssiSamples.isNotEmpty() || cellularDbmSamples.isNotEmpty() ||
            lteRsrpSamples.isNotEmpty() || nrRsrpSamples.isNotEmpty()

    private fun reset() {
        windowStartMillis = 0L
        wifiRssiSamples.clear()
        cellularDbmSamples.clear()
        lteRsrpSamples.clear()
        lteRsrqSamples.clear()
        lteRssnrSamples.clear()
        nrRsrpSamples.clear()
        nrRsrqSamples.clear()
        nrSinrSamples.clear()
        wifiLinkSpeedSamples.clear()
    }

    private fun List<Int>.avgIntOrNull(): Int? = if (isEmpty()) null else Math.round(average()).toInt()

    companion object {
        const val DEFAULT_AGGREGATION_WINDOW_MS = 30_000L
    }
}
