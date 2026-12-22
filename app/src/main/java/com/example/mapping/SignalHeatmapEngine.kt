package com.example.mapping

import com.example.data.local.room.LocationMeasurementEntity
import com.example.data.local.room.MeasurementPointEntity
import com.example.data.local.room.SavedLocationEntity
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure local heatmap classification and transparent Inverse-Distance-Weighting (IDW) engine.
 *
 * Guarantees:
 * - Strictly metric-specific thresholds (never mixes Wi-Fi RSSI with cellular dBm, Mbps, or ms).
 * - Separates Wi-Fi and Mobile measurements.
 * - Never fabricates values for unmeasured markers.
 * - IDW interpolation returns an empty list when fewer than 2 real measured markers exist,
 *   and restricts estimates to a bounded influence radius around actual measurements.
 */
object SignalHeatmapEngine {

    const val MIN_POINTS_FOR_INTERPOLATION = 2
    private const val IDW_GRID_COLS = 20
    private const val IDW_GRID_ROWS = 14
    private const val IDW_MAX_RADIUS = 0.42f // Normalized floor-plan distance cutoff
    private const val IDW_POWER = 2.0

    fun isWifiTransport(networkType: String): Boolean =
        networkType.equals("Wi-Fi", ignoreCase = true) ||
            networkType.equals("WIFI", ignoreCase = true)

    fun isMobileTransport(networkType: String): Boolean =
        networkType.equals("Mobile", ignoreCase = true) ||
            networkType.equals("MOBILE", ignoreCase = true) ||
            networkType.equals("Cellular", ignoreCase = true) ||
            networkType.equals("CELLULAR", ignoreCase = true)

    fun matchesTransport(networkType: String, filter: HeatmapTransportFilter): Boolean =
        when (filter) {
            HeatmapTransportFilter.WIFI -> isWifiTransport(networkType)
            HeatmapTransportFilter.MOBILE -> isMobileTransport(networkType)
        }

    /**
     * Metric-specific classification thresholds.
     * Wi-Fi RSSI: >= -50 Strong, -60 Good, -70 Moderate, -80 Weak, < -80 Very Weak.
     * Cellular (RSRP/NR): >= -80 Strong, -90 Good, -100 Moderate, -110 Weak, < -110 Very Weak.
     * Download: >= 100 Strong, 50 Good, 20 Moderate, 5 Weak, < 5 Very Weak (Mbps).
     * Upload: >= 50 Strong, 20 Good, 10 Moderate, 2 Weak, < 2 Very Weak (Mbps).
     * Latency: <= 25 Strong, 50 Good, 100 Moderate, 180 Weak, > 180 Very Weak (ms).
     * Jitter: <= 5 Strong, 15 Good, 30 Moderate, 50 Weak, > 50 Very Weak (ms).
     */
    fun classifyMetric(metric: HeatmapMetric, value: Double?): SignalGrade {
        if (value == null || !value.isFinite()) return SignalGrade.NO_MEASUREMENT
        return when (metric) {
            HeatmapMetric.WIFI_RSSI -> when {
                value >= -50.0 -> SignalGrade.STRONG
                value >= -60.0 -> SignalGrade.GOOD
                value >= -70.0 -> SignalGrade.MODERATE
                value >= -80.0 -> SignalGrade.WEAK
                else -> SignalGrade.VERY_WEAK
            }
            HeatmapMetric.CELLULAR -> when {
                value >= -80.0 -> SignalGrade.STRONG
                value >= -90.0 -> SignalGrade.GOOD
                value >= -100.0 -> SignalGrade.MODERATE
                value >= -110.0 -> SignalGrade.WEAK
                else -> SignalGrade.VERY_WEAK
            }
            HeatmapMetric.DOWNLOAD -> when {
                value >= 100.0 -> SignalGrade.STRONG
                value >= 50.0 -> SignalGrade.GOOD
                value >= 20.0 -> SignalGrade.MODERATE
                value >= 5.0 -> SignalGrade.WEAK
                else -> SignalGrade.VERY_WEAK
            }
            HeatmapMetric.UPLOAD -> when {
                value >= 50.0 -> SignalGrade.STRONG
                value >= 20.0 -> SignalGrade.GOOD
                value >= 10.0 -> SignalGrade.MODERATE
                value >= 2.0 -> SignalGrade.WEAK
                else -> SignalGrade.VERY_WEAK
            }
            HeatmapMetric.LATENCY -> when {
                value <= 25.0 -> SignalGrade.STRONG
                value <= 50.0 -> SignalGrade.GOOD
                value <= 100.0 -> SignalGrade.MODERATE
                value <= 180.0 -> SignalGrade.WEAK
                else -> SignalGrade.VERY_WEAK
            }
            HeatmapMetric.JIT -> when {
                value <= 5.0 -> SignalGrade.STRONG
                value <= 15.0 -> SignalGrade.GOOD
                value <= 30.0 -> SignalGrade.MODERATE
                value <= 50.0 -> SignalGrade.WEAK
                else -> SignalGrade.VERY_WEAK
            }
        }
    }

    /**
     * Normalizes a metric value into [0.0f, 1.0f] where 1.0f = best quality.
     */
    fun normalizeScore(metric: HeatmapMetric, value: Double?): Float? {
        if (value == null || !value.isFinite()) return null
        val raw = when (metric) {
            HeatmapMetric.WIFI_RSSI -> (value - (-95.0)) / (-40.0 - (-95.0))
            HeatmapMetric.CELLULAR -> (value - (-125.0)) / (-70.0 - (-125.0))
            HeatmapMetric.DOWNLOAD -> value / 120.0
            HeatmapMetric.UPLOAD -> value / 60.0
            HeatmapMetric.LATENCY -> 1.0 - ((value - 10.0) / 210.0)
            HeatmapMetric.JIT -> 1.0 - ((value - 2.0) / 60.0)
        }
        return raw.toFloat().coerceIn(0f, 1f)
    }

    fun gradeFromScore(score: Float?): SignalGrade {
        if (score == null || !score.isFinite()) return SignalGrade.NO_MEASUREMENT
        return when {
            score >= 0.80f -> SignalGrade.STRONG
            score >= 0.62f -> SignalGrade.GOOD
            score >= 0.42f -> SignalGrade.MODERATE
            score >= 0.22f -> SignalGrade.WEAK
            else -> SignalGrade.VERY_WEAK
        }
    }

    fun legendBandsFor(metric: HeatmapMetric): List<MetricLegendBand> = when (metric) {
        HeatmapMetric.WIFI_RSSI -> listOf(
            MetricLegendBand(SignalGrade.STRONG, ">= -50 dBm"),
            MetricLegendBand(SignalGrade.GOOD, "-51 to -60 dBm"),
            MetricLegendBand(SignalGrade.MODERATE, "-61 to -70 dBm"),
            MetricLegendBand(SignalGrade.WEAK, "-71 to -80 dBm"),
            MetricLegendBand(SignalGrade.VERY_WEAK, "< -80 dBm"),
            MetricLegendBand(SignalGrade.NO_MEASUREMENT, "Unmeasured")
        )
        HeatmapMetric.CELLULAR -> listOf(
            MetricLegendBand(SignalGrade.STRONG, ">= -80 dBm"),
            MetricLegendBand(SignalGrade.GOOD, "-81 to -90 dBm"),
            MetricLegendBand(SignalGrade.MODERATE, "-91 to -100 dBm"),
            MetricLegendBand(SignalGrade.WEAK, "-101 to -110 dBm"),
            MetricLegendBand(SignalGrade.VERY_WEAK, "< -110 dBm"),
            MetricLegendBand(SignalGrade.NO_MEASUREMENT, "Unmeasured")
        )
        HeatmapMetric.DOWNLOAD -> listOf(
            MetricLegendBand(SignalGrade.STRONG, ">= 100 Mbps"),
            MetricLegendBand(SignalGrade.GOOD, "50-99 Mbps"),
            MetricLegendBand(SignalGrade.MODERATE, "20-49 Mbps"),
            MetricLegendBand(SignalGrade.WEAK, "5-19 Mbps"),
            MetricLegendBand(SignalGrade.VERY_WEAK, "< 5 Mbps"),
            MetricLegendBand(SignalGrade.NO_MEASUREMENT, "Unmeasured")
        )
        HeatmapMetric.UPLOAD -> listOf(
            MetricLegendBand(SignalGrade.STRONG, ">= 50 Mbps"),
            MetricLegendBand(SignalGrade.GOOD, "20-49 Mbps"),
            MetricLegendBand(SignalGrade.MODERATE, "10-19 Mbps"),
            MetricLegendBand(SignalGrade.WEAK, "2-9 Mbps"),
            MetricLegendBand(SignalGrade.VERY_WEAK, "< 2 Mbps"),
            MetricLegendBand(SignalGrade.NO_MEASUREMENT, "Unmeasured")
        )
        HeatmapMetric.LATENCY -> listOf(
            MetricLegendBand(SignalGrade.STRONG, "<= 25 ms"),
            MetricLegendBand(SignalGrade.GOOD, "26-50 ms"),
            MetricLegendBand(SignalGrade.MODERATE, "51-100 ms"),
            MetricLegendBand(SignalGrade.WEAK, "101-180 ms"),
            MetricLegendBand(SignalGrade.VERY_WEAK, "> 180 ms"),
            MetricLegendBand(SignalGrade.NO_MEASUREMENT, "Unmeasured")
        )
        HeatmapMetric.JIT -> listOf(
            MetricLegendBand(SignalGrade.STRONG, "<= 5 ms"),
            MetricLegendBand(SignalGrade.GOOD, "6-15 ms"),
            MetricLegendBand(SignalGrade.MODERATE, "16-30 ms"),
            MetricLegendBand(SignalGrade.WEAK, "31-50 ms"),
            MetricLegendBand(SignalGrade.VERY_WEAK, "> 50 ms"),
            MetricLegendBand(SignalGrade.NO_MEASUREMENT, "Unmeasured")
        )
    }

    fun extractMetricValue(metric: HeatmapMetric, row: LocationMeasurementEntity): Double? =
        when (metric) {
            HeatmapMetric.WIFI_RSSI -> row.wifiRssi?.toDouble()
            HeatmapMetric.DOWNLOAD -> row.downloadSpeed
            HeatmapMetric.UPLOAD -> row.uploadSpeed
            HeatmapMetric.LATENCY -> row.latency
            HeatmapMetric.JIT -> row.jitter
            HeatmapMetric.CELLULAR -> row.cellularDbm?.toDouble()
        }

    /**
     * Resolves floor-plan measurement points against real stored measurements for the selected
     * metric and transport filter. Never substitutes zero for missing metrics.
     */
    fun resolveMarkers(
        points: List<MeasurementPointEntity>,
        locations: List<SavedLocationEntity>,
        measurements: List<LocationMeasurementEntity>,
        metric: HeatmapMetric,
        transport: HeatmapTransportFilter
    ): List<ResolvedHeatmapMarker> {
        val locationsById = locations.associateBy { it.id }
        val measByLocation = measurements
            .filter { it.locationId != null && matchesTransport(it.networkType, transport) }
            .groupBy { it.locationId }

        return points.map { pt ->
            val location = pt.locationId?.let { locationsById[it] }
            val matching = pt.locationId?.let { measByLocation[it].orEmpty() }.orEmpty()
            val values = matching.mapNotNull { extractMetricValue(metric, it) }.filter { it.isFinite() }
            val avgValue = if (values.isNotEmpty()) values.average() else null
            val latest = matching.maxByOrNull { it.measurementTimestamp }

            ResolvedHeatmapMarker(
                point = pt,
                location = location,
                metricValue = avgValue,
                grade = classifyMetric(metric, avgValue),
                normalizedScore = normalizeScore(metric, avgValue),
                sampleCount = values.size,
                lastTimestamp = latest?.measurementTimestamp,
                measurementMethod = latest?.measurementMethod
            )
        }
    }

    /**
     * Transparent Inverse-Distance-Weighting (IDW) interpolation field.
     *
     * Rules:
     * - Returns emptyList() if fewer than [MIN_POINTS_FOR_INTERPOLATION] markers have real data.
     * - Only populates cells within [IDW_MAX_RADIUS] of at least one measured marker so distant
     *   untested areas remain visibly unmeasured.
     * - UI must always label this layer as "Estimated (IDW)" and separate it from real markers.
     */
    fun computeIdwField(
        markers: List<ResolvedHeatmapMarker>,
        cols: Int = IDW_GRID_COLS,
        rows: Int = IDW_GRID_ROWS
    ): List<IdwCell> {
        val measured = markers.filter { it.normalizedScore != null && it.sampleCount > 0 }
        if (measured.size < MIN_POINTS_FOR_INTERPOLATION || cols <= 0 || rows <= 0) {
            return emptyList()
        }

        val cells = ArrayList<IdwCell>(cols * rows)
        for (r in 0 until rows) {
            val ny = (r + 0.5f) / rows.toFloat()
            for (c in 0 until cols) {
                val nx = (c + 0.5f) / cols.toFloat()

                var minDist = Float.MAX_VALUE
                var weightSum = 0.0
                var weightedScoreSum = 0.0
                var exactMatchScore: Float? = null

                for (m in measured) {
                    val dx = nx - m.point.normalizedX
                    val dy = ny - m.point.normalizedY
                    val dist = sqrt((dx * dx + dy * dy).toDouble()).toFloat()
                    if (dist < minDist) minDist = dist

                    if (dist < 0.005f) {
                        exactMatchScore = m.normalizedScore
                        break
                    }
                    if (dist <= IDW_MAX_RADIUS) {
                        val w = 1.0 / dist.toDouble().pow(IDW_POWER)
                        weightSum += w
                        weightedScoreSum += w * (m.normalizedScore ?: 0f).toDouble()
                    }
                }

                if (exactMatchScore != null) {
                    cells.add(
                        IdwCell(
                            normalizedX = nx,
                            normalizedY = ny,
                            estimatedScore = exactMatchScore,
                            grade = gradeFromScore(exactMatchScore)
                        )
                    )
                } else if (minDist <= IDW_MAX_RADIUS && weightSum > 0.0) {
                    val est = (weightedScoreSum / weightSum).toFloat().coerceIn(0f, 1f)
                    cells.add(
                        IdwCell(
                            normalizedX = nx,
                            normalizedY = ny,
                            estimatedScore = est,
                            grade = gradeFromScore(est)
                        )
                    )
                }
            }
        }
        return cells
    }

    fun formatMetricValue(metric: HeatmapMetric, value: Double?): String {
        if (value == null || !value.isFinite()) return "Unavailable"
        return when (metric) {
            HeatmapMetric.WIFI_RSSI, HeatmapMetric.CELLULAR -> "${Math.round(value)} dBm"
            HeatmapMetric.DOWNLOAD, HeatmapMetric.UPLOAD -> String.format(java.util.Locale.US, "%.1f Mbps", value)
            HeatmapMetric.LATENCY, HeatmapMetric.JIT -> String.format(java.util.Locale.US, "%.1f ms", value)
        }
    }

    fun formatShortMetric(metric: HeatmapMetric, value: Double?): String {
        if (value == null || !value.isFinite()) return "—"
        return when (metric) {
            HeatmapMetric.WIFI_RSSI, HeatmapMetric.CELLULAR -> "${Math.round(value)}"
            HeatmapMetric.DOWNLOAD, HeatmapMetric.UPLOAD -> if (abs(value) >= 10) "${Math.round(value)}" else String.format(java.util.Locale.US, "%.1f", value)
            HeatmapMetric.LATENCY, HeatmapMetric.JIT -> "${Math.round(value)}"
        }
    }
}
