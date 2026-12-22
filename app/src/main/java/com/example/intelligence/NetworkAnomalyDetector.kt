package com.example.intelligence

import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.monitoring.NetworkEventTypes
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Module 4 — Lightweight Local Statistical Anomaly Detector.
 * Uses moving average, median baseline, and population standard deviation with configurable sensitivity.
 * Enforces minimum baseline sample counts (>= 5) to suppress isolated noisy false alerts.
 */
object NetworkAnomalyDetector {

    private const val MIN_BASELINE_SAMPLES = 5

    private val DROP_TYPES = setOf(
        NetworkEventTypes.CONNECTION_LOST,
        NetworkEventTypes.INTERNET_UNAVAILABLE,
        "DISCONNECTED"
    )

    fun detect(
        sensitivity: AnomalySensitivity,
        speedTests: List<SpeedTestEntity>,
        diagnosticSessions: List<DiagnosticSessionEntity>,
        dnsDiagnostics: List<DnsDiagnosticEntity>,
        signalMeasurements: List<SignalMeasurementEntity>,
        events: List<NetworkEventEntity>
    ): List<DetectedAnomaly> {
        val anomalies = mutableListOf<DetectedAnomaly>()

        // 1. Sudden latency increase
        val latSeries = diagnosticSessions
            .sortedBy { it.timestamp }
            .mapNotNull { s -> s.averageLatency?.takeIf { it > 0.0 }?.let { Triple(s.timestamp, it, s.id) } }
        detectHighSpike(
            series = latSeries,
            metricType = "Latency",
            unit = "ms",
            minAbsoluteDelta = 25.0,
            sensitivity = sensitivity
        )?.let(anomalies::add)

        // 2. Unusually high jitter
        val jitSeries = diagnosticSessions
            .sortedBy { it.timestamp }
            .mapNotNull { s -> s.averageJitter?.takeIf { it >= 0.0 }?.let { Triple(s.timestamp, it, s.id) } }
        detectHighSpike(
            series = jitSeries,
            metricType = "Jitter",
            unit = "ms",
            minAbsoluteDelta = 12.0,
            sensitivity = sensitivity
        )?.let(anomalies::add)

        // 3. Unexpected download performance drop
        val downSeries = speedTests
            .filter { it.testStatus.startsWith("COMPLETED", true) }
            .sortedBy { it.timestamp }
            .mapNotNull { t -> t.downloadAverageMbps?.takeIf { it > 0.0 }?.let { Triple(t.timestamp, it, t.id) } }
        detectLowDrop(
            series = downSeries,
            metricType = "Download",
            unit = "Mbps",
            sensitivity = sensitivity
        )?.let(anomalies::add)

        // 4. Unexpected upload performance drop
        val upSeries = speedTests
            .filter { it.testStatus.startsWith("COMPLETED", true) }
            .sortedBy { it.timestamp }
            .mapNotNull { t -> t.uploadAverageMbps?.takeIf { it > 0.0 }?.let { Triple(t.timestamp, it, t.id) } }
        detectLowDrop(
            series = upSeries,
            metricType = "Upload",
            unit = "Mbps",
            sensitivity = sensitivity
        )?.let(anomalies::add)

        // 5. Significant Wi-Fi signal deterioration (dBm drop below median baseline)
        val wifiSeries = signalMeasurements
            .sortedBy { it.timestamp }
            .mapNotNull { m -> m.wifiRssi?.let { Triple(m.timestamp, it.toDouble(), m.id) } }
        if (wifiSeries.size >= MIN_BASELINE_SAMPLES + 1) {
            val baselineVals = wifiSeries.dropLast(1).takeLast(30).map { it.second }
            val latest = wifiSeries.last()
            val previous = wifiSeries[wifiSeries.size - 2].second
            val medianBase = median(baselineVals)
            val dropDbm = medianBase - latest.second
            if (dropDbm >= sensitivity.rssiDropThresholdDbm) {
                val severity = when {
                    dropDbm >= sensitivity.rssiDropThresholdDbm + 10.0 -> AnomalySeverity.HIGH
                    dropDbm >= sensitivity.rssiDropThresholdDbm + 4.0 -> AnomalySeverity.MEDIUM
                    else -> AnomalySeverity.LOW
                }
                anomalies += DetectedAnomaly(
                    key = "anom_wifi_rssi_${latest.first / 60_000L}",
                    metricType = "Wi-Fi RSSI",
                    previousValue = previous,
                    currentValue = latest.second,
                    baselineValue = medianBase,
                    deviation = -dropDbm,
                    severity = severity,
                    timestampMillis = latest.first,
                    explanation = "Wi-Fi signal dropped ${fmt(dropDbm)} dB below recent median baseline (${fmt(medianBase)} → ${fmt(latest.second)} dBm)."
                )
            }
        }

        // 6. Unusual DNS response delays
        val dnsSeries = dnsDiagnostics
            .filter { it.success && it.responseTime != null }
            .sortedBy { it.timestamp }
            .map { Triple(it.timestamp, (it.responseTime ?: 0L).toDouble(), it.id) }
        detectHighSpike(
            series = dnsSeries,
            metricType = "DNS Latency",
            unit = "ms",
            minAbsoluteDelta = 60.0,
            sensitivity = sensitivity
        )?.let(anomalies::add)

        // 7. Unexpected burst of disconnections (last 24h vs baseline)
        val latestEventTime = events.maxOfOrNull { it.timestamp }
        if (latestEventTime != null) {
            val dayMs = 24L * 60L * 60L * 1000L
            val dropsLastDay = events.count { it.timestamp >= latestEventTime - dayMs && it.eventType in DROP_TYPES }
            val olderDrops = events.filter { it.timestamp < latestEventTime - dayMs && it.eventType in DROP_TYPES }
            val spanDays = olderDrops.takeIf { it.isNotEmpty() }
                ?.let { ((latestEventTime - dayMs) - it.minOf { e -> e.timestamp }) / dayMs.toDouble() }
                ?.coerceAtLeast(1.0)
            if (spanDays != null && dropsLastDay >= 4) {
                val dailyBaseline = olderDrops.size / spanDays
                if (dropsLastDay >= dailyBaseline * (1.0 + sensitivity.relativeDeltaThreshold) && dropsLastDay - dailyBaseline >= 2.0) {
                    anomalies += DetectedAnomaly(
                        key = "anom_drops_burst_${latestEventTime / dayMs}",
                        metricType = "Stability",
                        previousValue = dailyBaseline,
                        currentValue = dropsLastDay.toDouble(),
                        baselineValue = dailyBaseline,
                        deviation = dropsLastDay - dailyBaseline,
                        severity = if (dropsLastDay >= 8) AnomalySeverity.HIGH else AnomalySeverity.MEDIUM,
                        timestampMillis = latestEventTime,
                        explanation = "$dropsLastDay disconnections occurred in the last 24h vs ${fmt(dailyBaseline)}/day historical baseline."
                    )
                }
            }
        }

        // 8. Probe reliability sudden degradation
        val failSeries = diagnosticSessions
            .sortedBy { it.timestamp }
            .mapNotNull { s -> s.packetLossOrProbeFailureRate?.takeIf { it in 0.0..100.0 }?.let { Triple(s.timestamp, it, s.id) } }
        detectHighSpike(
            series = failSeries,
            metricType = "Probe Failure",
            unit = "%",
            minAbsoluteDelta = 8.0,
            sensitivity = sensitivity
        )?.let(anomalies::add)

        return anomalies.sortedByDescending { it.timestampMillis }
    }

    private fun detectHighSpike(
        series: List<Triple<Long, Double, Long>>,
        metricType: String,
        unit: String,
        minAbsoluteDelta: Double,
        sensitivity: AnomalySensitivity
    ): DetectedAnomaly? {
        if (series.size < MIN_BASELINE_SAMPLES + 1) return null
        val baseline = series.dropLast(1).takeLast(20).map { it.second }
        val latest = series.last()
        val prev = series[series.size - 2].second
        val avg = baseline.average()
        val med = median(baseline)
        val sd = stdDev(baseline, avg)
        val diffFromBaseline = latest.second - med
        val relativeIncrease = if (med > 0.0) diffFromBaseline / med else 0.0
        val zScore = if (sd > 0.0) (latest.second - avg) / sd else 0.0

        val isAnomalous = diffFromBaseline >= minAbsoluteDelta && (
            relativeIncrease >= sensitivity.relativeDeltaThreshold ||
                (sd > 0.0 && zScore >= sensitivity.zThreshold)
            )
        if (!isAnomalous) return null

        val severity = when {
            relativeIncrease >= sensitivity.relativeDeltaThreshold * 2.0 || zScore >= sensitivity.zThreshold + 1.2 -> AnomalySeverity.HIGH
            relativeIncrease >= sensitivity.relativeDeltaThreshold * 1.4 || zScore >= sensitivity.zThreshold + 0.5 -> AnomalySeverity.MEDIUM
            else -> AnomalySeverity.LOW
        }
        return DetectedAnomaly(
            key = "anom_${metricType.lowercase().replace(" ", "_")}_${latest.first / 60_000L}",
            metricType = metricType,
            previousValue = prev,
            currentValue = latest.second,
            baselineValue = med,
            deviation = diffFromBaseline,
            severity = severity,
            timestampMillis = latest.first,
            explanation = "$metricType spiked to ${fmt(latest.second)} $unit vs ${fmt(med)} $unit baseline (+${fmt(relativeIncrease * 100.0)}%)."
        )
    }

    private fun detectLowDrop(
        series: List<Triple<Long, Double, Long>>,
        metricType: String,
        unit: String,
        sensitivity: AnomalySensitivity
    ): DetectedAnomaly? {
        if (series.size < MIN_BASELINE_SAMPLES + 1) return null
        val baseline = series.dropLast(1).takeLast(20).map { it.second }
        val latest = series.last()
        val prev = series[series.size - 2].second
        val avg = baseline.average()
        val med = median(baseline)
        if (med <= 1.0) return null
        val sd = stdDev(baseline, avg)
        val drop = med - latest.second
        val relativeDrop = drop / med
        val zScore = if (sd > 0.0) (avg - latest.second) / sd else 0.0

        // Drop fraction scales reasonably with sensitivity (0.50 -> 40% drop, 0.35 -> 30% drop, 0.80 -> 55% drop)
        val dropFractionThreshold = when (sensitivity) {
            AnomalySensitivity.LOW -> 0.55
            AnomalySensitivity.BALANCED -> 0.40
            AnomalySensitivity.HIGH -> 0.30
        }
        val isAnomalous = drop >= 2.0 && (
            relativeDrop >= dropFractionThreshold ||
                (sd > 0.0 && zScore >= sensitivity.zThreshold)
            )
        if (!isAnomalous) return null

        val severity = when {
            relativeDrop >= 0.65 -> AnomalySeverity.HIGH
            relativeDrop >= 0.45 -> AnomalySeverity.MEDIUM
            else -> AnomalySeverity.LOW
        }
        return DetectedAnomaly(
            key = "anom_${metricType.lowercase()}_drop_${latest.first / 60_000L}",
            metricType = metricType,
            previousValue = prev,
            currentValue = latest.second,
            baselineValue = med,
            deviation = -drop,
            severity = severity,
            timestampMillis = latest.first,
            explanation = "$metricType dropped to ${fmt(latest.second)} $unit vs ${fmt(med)} $unit baseline (-${fmt(relativeDrop * 100.0)}%)."
        )
    }

    internal fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2.0 else sorted[mid]
    }

    internal fun stdDev(values: List<Double>, mean: Double): Double {
        if (values.size < 2) return 0.0
        val variance = values.sumOf { d -> (d - mean) * (d - mean) } / values.size.toDouble()
        return sqrt(variance)
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", abs(v))
}
