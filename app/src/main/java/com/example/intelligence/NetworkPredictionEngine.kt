package com.example.intelligence

import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.monitoring.NetworkEventTypes
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Module 5 — Optional Local Trend-Based Forecasting Engine.
 * Uses exponential smoothing (alpha = 0.35), linear trend estimation (OLS), and residual spread
 * solely on real local Room history. Clearly labels results as estimates and displays
 * "Not enough historical data." when sample thresholds are not met.
 */
object NetworkPredictionEngine {

    private const val MIN_SAMPLES = 6
    private const val ALPHA = 0.35

    private val DROP_TYPES = setOf(
        NetworkEventTypes.CONNECTION_LOST,
        NetworkEventTypes.INTERNET_UNAVAILABLE,
        "DISCONNECTED"
    )

    fun predict(
        speedTests: List<SpeedTestEntity>,
        diagnosticSessions: List<DiagnosticSessionEntity>,
        events: List<NetworkEventEntity>,
        windowDays: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): PredictionReport {
        val periodLabel = "Last ${windowDays}d"
        val completed = speedTests
            .filter { it.testStatus.startsWith("COMPLETED", true) }
            .sortedBy { it.timestamp }

        val downSeries = completed.mapNotNull { it.downloadAverageMbps?.takeIf { v -> v > 0.0 } }
        val upSeries = completed.mapNotNull { it.uploadAverageMbps?.takeIf { v -> v > 0.0 } }
        val latSeries = diagnosticSessions
            .sortedBy { it.timestamp }
            .mapNotNull { it.averageLatency?.takeIf { v -> v > 0.0 } }
            .ifEmpty { completed.mapNotNull { it.pingMs?.takeIf { v -> v > 0.0 } } }

        val downloadPred = forecastSeries(
            metricLabel = "Download",
            unit = "Mbps",
            values = downSeries,
            periodLabel = periodLabel,
            higherIsBetter = true
        )
        val uploadPred = forecastSeries(
            metricLabel = "Upload",
            unit = "Mbps",
            values = upSeries,
            periodLabel = periodLabel,
            higherIsBetter = true
        )
        val latencyPred = forecastSeries(
            metricLabel = "Latency",
            unit = "ms",
            values = latSeries,
            periodLabel = periodLabel,
            higherIsBetter = false
        )

        val instabilityNote = estimateInstabilityWindow(events)

        val qualityTrend = when {
            !downloadPred.sufficientData && !latencyPred.sufficientData -> "Not enough historical data."
            downloadPred.trendDirection == "Improving" && latencyPred.trendDirection != "Worsening" -> "Trending slightly better"
            downloadPred.trendDirection == "Declining" || latencyPred.trendDirection == "Worsening" -> "Trending slightly weaker"
            else -> "Relatively steady"
        }

        return PredictionReport(
            download = downloadPred,
            upload = uploadPred,
            latency = latencyPred,
            instabilityWindowNote = instabilityNote,
            qualityTrendLabel = qualityTrend,
            generatedAtMillis = nowMillis
        )
    }

    internal fun forecastSeries(
        metricLabel: String,
        unit: String,
        values: List<Double>,
        periodLabel: String,
        higherIsBetter: Boolean
    ): MetricPrediction {
        if (values.size < MIN_SAMPLES) {
            return MetricPrediction(
                metricLabel = metricLabel,
                unit = unit,
                expectedCenter = null,
                expectedLow = null,
                expectedHigh = null,
                trendDirection = "Insufficient",
                confidence = null,
                historicalPeriodLabel = periodLabel,
                sampleCount = values.size,
                methodLabel = "Exponential smoothing + linear trend",
                sufficientData = false,
                message = "Not enough historical data."
            )
        }

        val smoothed = exponentialSmoothing(values, ALPHA)
        val slope = olsSlope(values)
        val center = (smoothed + slope * 0.5).coerceAtLeast(0.1)

        val mean = values.average()
        val sd = populationStdDev(values, mean)
        val margin = (sd * 0.85).coerceAtLeast(center * 0.08)
        val low = (center - margin).coerceAtLeast(0.1)
        val high = center + margin

        val relativeSlope = if (mean > 0.0) (slope * values.size) / mean else 0.0
        val trendDirection = when {
            abs(relativeSlope) < 0.08 -> "Steady"
            higherIsBetter && relativeSlope > 0 -> "Improving"
            !higherIsBetter && relativeSlope < 0 -> "Improving"
            higherIsBetter && relativeSlope < 0 -> "Declining"
            else -> "Worsening"
        }

        val cv = if (mean > 0.0) sd / mean else 1.0
        val confidence = when {
            values.size >= 15 && cv < 0.25 -> ConfidenceLevel.HIGH
            values.size >= 9 && cv < 0.45 -> ConfidenceLevel.MEDIUM
            else -> ConfidenceLevel.LOW
        }

        return MetricPrediction(
            metricLabel = metricLabel,
            unit = unit,
            expectedCenter = center,
            expectedLow = low,
            expectedHigh = high,
            trendDirection = trendDirection,
            confidence = confidence,
            historicalPeriodLabel = "$periodLabel (${values.size} samples)",
            sampleCount = values.size,
            methodLabel = "Exponential smoothing + linear trend",
            sufficientData = true,
            message = "Estimate: ${fmt(low)}–${fmt(high)} $unit (not guaranteed)"
        )
    }

    private fun estimateInstabilityWindow(events: List<NetworkEventEntity>): String? {
        val drops = events.filter { it.eventType in DROP_TYPES }
        if (drops.size < 4) return null
        val bySlot = drops.groupBy { NetworkPatternDetector.timeOfDayLabel(it.timestamp) }
        val top = bySlot.maxByOrNull { it.value.size } ?: return null
        if (top.value.size < 3 || top.value.size.toDouble() / drops.size < 0.45) return null
        return "Historical drops appeared most often during ${top.key.lowercase()} hours (${top.value.size} of ${drops.size} events). Future timing may vary."
    }

    internal fun exponentialSmoothing(values: List<Double>, alpha: Double): Double {
        if (values.isEmpty()) return 0.0
        var s = values.first()
        for (i in 1 until values.size) {
            s = alpha * values[i] + (1.0 - alpha) * s
        }
        return s
    }

    internal fun olsSlope(values: List<Double>): Double {
        val n = values.size
        if (n < 2) return 0.0
        val xMean = (n - 1) / 2.0
        val yMean = values.average()
        var num = 0.0
        var den = 0.0
        for (i in 0 until n) {
            val dx = i - xMean
            num += dx * (values[i] - yMean)
            den += dx * dx
        }
        return if (den == 0.0) 0.0 else num / den
    }

    private fun populationStdDev(values: List<Double>, mean: Double): Double {
        if (values.size < 2) return 0.0
        return sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size.toDouble())
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)
}
