package com.example.intelligence

import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.monitoring.NetworkEventTypes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Module 2 — Local Historical Network Trend Analyzer.
 * Aggregates actual saved Room records into Hourly, Daily, Weekly, and Monthly buckets.
 * Never fabricates chart data or emits insights below minimum sample thresholds.
 */
object NetworkTrendAnalyzer {

    private val DROP_TYPES = setOf(
        NetworkEventTypes.CONNECTION_LOST,
        NetworkEventTypes.INTERNET_UNAVAILABLE,
        "DISCONNECTED"
    )

    fun analyze(
        period: TrendPeriod,
        speedTests: List<SpeedTestEntity>,
        diagnosticSessions: List<DiagnosticSessionEntity>,
        signalMeasurements: List<SignalMeasurementEntity>,
        events: List<NetworkEventEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): TrendAnalysisResult {
        val windowStart = nowMillis - period.windowMillis
        val bucketSize = period.windowMillis / period.bucketCount.toLong()
        val labelFormat = when (period) {
            TrendPeriod.HOURLY -> SimpleDateFormat("HH:00", Locale.US)
            TrendPeriod.DAILY -> SimpleDateFormat("EEE", Locale.US)
            TrendPeriod.WEEKLY -> SimpleDateFormat("MMM d", Locale.US)
            TrendPeriod.MONTHLY -> SimpleDateFormat("MMM", Locale.US)
        }

        val buckets = (0 until period.bucketCount).map { idx ->
            val bStart = windowStart + idx * bucketSize
            val bEnd = if (idx == period.bucketCount - 1) nowMillis + 1L else bStart + bucketSize

            val bSpeed = speedTests.filter { it.timestamp in bStart until bEnd && it.testStatus.startsWith("COMPLETED", true) }
            val bDiag = diagnosticSessions.filter { it.timestamp in bStart until bEnd }
            val bSig = signalMeasurements.filter { it.timestamp in bStart until bEnd }
            val bEvents = events.filter { it.timestamp in bStart until bEnd }

            val wifiVals = bSig.mapNotNull { it.wifiRssi }
            val cellVals = bSig.mapNotNull { it.lteRsrp ?: it.nrSsRsrp ?: if (it.networkType.equals("Cellular", true) || it.networkType.equals("Mobile", true)) it.signalDbm else null }
            val downVals = bSpeed.mapNotNull { it.downloadAverageMbps?.takeIf { v -> v > 0.0 } }
            val upVals = bSpeed.mapNotNull { it.uploadAverageMbps?.takeIf { v -> v > 0.0 } }
            val latVals = bDiag.mapNotNull { it.averageLatency?.takeIf { v -> v > 0.0 } }
                .ifEmpty { bSpeed.mapNotNull { it.pingMs?.takeIf { v -> v > 0.0 } } }
            val jitVals = bDiag.mapNotNull { it.averageJitter?.takeIf { v -> v >= 0.0 } }
                .ifEmpty { bSpeed.mapNotNull { it.jitterMs?.takeIf { v -> v >= 0.0 } } }
            val drops = bEvents.count { it.eventType in DROP_TYPES }

            TrendBucketPoint(
                label = labelFormat.format(Date(bStart)),
                bucketStartMillis = bStart,
                avgDownloadMbps = downVals.takeIf { it.isNotEmpty() }?.average(),
                avgUploadMbps = upVals.takeIf { it.isNotEmpty() }?.average(),
                avgLatencyMs = latVals.takeIf { it.isNotEmpty() }?.average(),
                avgJitterMs = jitVals.takeIf { it.isNotEmpty() }?.average(),
                avgWifiRssiDbm = wifiVals.takeIf { it.isNotEmpty() }?.average(),
                avgCellularDbm = cellVals.takeIf { it.isNotEmpty() }?.average(),
                interruptionCount = drops,
                sampleCount = bSpeed.size + bDiag.size + bSig.size
            )
        }

        val totalSamples = speedTests.count { it.timestamp >= windowStart } +
            diagnosticSessions.count { it.timestamp >= windowStart } +
            signalMeasurements.count { it.timestamp >= windowStart }

        val insights = generateTrendInsights(
            period = period,
            windowStart = windowStart,
            nowMillis = nowMillis,
            speedTests = speedTests,
            diagnosticSessions = diagnosticSessions,
            signalMeasurements = signalMeasurements,
            events = events
        )

        return TrendAnalysisResult(
            period = period,
            buckets = buckets,
            insights = insights,
            totalSamples = totalSamples
        )
    }

    private fun generateTrendInsights(
        period: TrendPeriod,
        windowStart: Long,
        nowMillis: Long,
        speedTests: List<SpeedTestEntity>,
        diagnosticSessions: List<DiagnosticSessionEntity>,
        signalMeasurements: List<SignalMeasurementEntity>,
        events: List<NetworkEventEntity>
    ): List<TrendSummaryInsight> {
        val prevStart = windowStart - period.windowMillis
        val list = mutableListOf<TrendSummaryInsight>()

        // Download trend comparison (requires >= 2 samples in each window)
        val curDown = speedTests.filter { it.timestamp in windowStart..nowMillis && it.testStatus.startsWith("COMPLETED", true) }
            .mapNotNull { it.downloadAverageMbps?.takeIf { v -> v > 0.0 } }
        val prevDown = speedTests.filter { it.timestamp in prevStart until windowStart && it.testStatus.startsWith("COMPLETED", true) }
            .mapNotNull { it.downloadAverageMbps?.takeIf { v -> v > 0.0 } }
        if (curDown.size >= 2 && prevDown.size >= 2) {
            val pct = ((curDown.average() - prevDown.average()) / prevDown.average()) * 100.0
            if (abs(pct) >= 10.0) {
                val word = if (pct > 0) "improved" else "decreased"
                list += TrendSummaryInsight(
                    key = "trend_download_${period.name}",
                    metric = "Download",
                    title = "Download speed $word",
                    description = "Average download speed $word by ${fmt(abs(pct))}% vs the previous ${period.label.lowercase()} period (${fmt(prevDown.average())} → ${fmt(curDown.average())} Mbps).",
                    deltaPercent = pct,
                    sampleCount = curDown.size + prevDown.size
                )
            }
        }

        // Upload trend comparison
        val curUp = speedTests.filter { it.timestamp in windowStart..nowMillis && it.testStatus.startsWith("COMPLETED", true) }
            .mapNotNull { it.uploadAverageMbps?.takeIf { v -> v > 0.0 } }
        val prevUp = speedTests.filter { it.timestamp in prevStart until windowStart && it.testStatus.startsWith("COMPLETED", true) }
            .mapNotNull { it.uploadAverageMbps?.takeIf { v -> v > 0.0 } }
        if (curUp.size >= 2 && prevUp.size >= 2) {
            val pct = ((curUp.average() - prevUp.average()) / prevUp.average()) * 100.0
            if (abs(pct) >= 12.0) {
                val word = if (pct > 0) "improved" else "decreased"
                list += TrendSummaryInsight(
                    key = "trend_upload_${period.name}",
                    metric = "Upload",
                    title = "Upload performance $word",
                    description = "Average upload speed $word by ${fmt(abs(pct))}% vs the previous period (${fmt(prevUp.average())} → ${fmt(curUp.average())} Mbps).",
                    deltaPercent = pct,
                    sampleCount = curUp.size + prevUp.size
                )
            }
        }

        // Latency trend
        val curLat = diagnosticSessions.filter { it.timestamp in windowStart..nowMillis }.mapNotNull { it.averageLatency }
        val prevLat = diagnosticSessions.filter { it.timestamp in prevStart until windowStart }.mapNotNull { it.averageLatency }
        if (curLat.size >= 2 && prevLat.size >= 2) {
            val pct = ((curLat.average() - prevLat.average()) / prevLat.average()) * 100.0
            if (abs(pct) >= 15.0) {
                val word = if (pct > 0) "higher" else "lower"
                list += TrendSummaryInsight(
                    key = "trend_latency_${period.name}",
                    metric = "Latency",
                    title = "Latency is $word",
                    description = "Average latency is ${fmt(abs(pct))}% $word than the previous period (${fmt(prevLat.average())} → ${fmt(curLat.average())} ms).",
                    deltaPercent = pct,
                    sampleCount = curLat.size + prevLat.size
                )
            }
        }

        // Wi-Fi RSSI consistency
        val wifiVals = signalMeasurements.filter { it.timestamp in windowStart..nowMillis }.mapNotNull { it.wifiRssi }
        if (wifiVals.size >= 5) {
            val range = (wifiVals.maxOrNull() ?: 0) - (wifiVals.minOrNull() ?: 0)
            if (range <= 8) {
                list += TrendSummaryInsight(
                    key = "trend_wifi_consistent_${period.name}",
                    metric = "Wi-Fi RSSI",
                    title = "Wi-Fi signal is consistent",
                    description = "Observed Wi-Fi RSSI stayed within a ${range} dB range across ${wifiVals.size} samples (avg ${fmt(wifiVals.average())} dBm).",
                    sampleCount = wifiVals.size
                )
            }
        }

        // Interruption frequency trend
        val curDrops = events.count { it.timestamp in windowStart..nowMillis && it.eventType in DROP_TYPES }
        val prevDrops = events.count { it.timestamp in prevStart until windowStart && it.eventType in DROP_TYPES }
        if (curDrops >= 3 && curDrops > prevDrops) {
            list += TrendSummaryInsight(
                key = "trend_drops_${period.name}",
                metric = "Stability",
                title = "More interruptions observed",
                description = "Recorded $curDrops disconnection event(s) in this period compared with $prevDrops previously.",
                sampleCount = curDrops + prevDrops
            )
        }

        return list
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)
}
