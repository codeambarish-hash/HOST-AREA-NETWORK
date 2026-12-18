package com.example.data.telemetry

import com.example.data.local.room.SpeedTestEntity

data class SpeedTestChartPoint(
    val id: Long,
    val timestampMillis: Long,
    val networkType: String,
    val downloadMbps: Double?,
    val uploadMbps: Double?,
    val pingMs: Double?,
    val jitterMs: Double?,
    val endpoint: String,
    val status: String
)

data class SpeedTestStatistics(
    val totalRuns: Int = 0,
    val completedRuns: Int = 0,
    val failedRuns: Int = 0,
    val avgDownloadMbps: Double? = null,
    val maxDownloadMbps: Double? = null,
    val minDownloadMbps: Double? = null,
    val avgUploadMbps: Double? = null,
    val maxUploadMbps: Double? = null,
    val minUploadMbps: Double? = null,
    val avgPingMs: Double? = null,
    val bestPingMs: Double? = null,
    val avgJitterMs: Double? = null,
    val wifiAvgDownloadMbps: Double? = null,
    val wifiAvgUploadMbps: Double? = null,
    val wifiTestCount: Int = 0,
    val mobileAvgDownloadMbps: Double? = null,
    val mobileAvgUploadMbps: Double? = null,
    val mobileTestCount: Int = 0,
    val downloadTrendDeltaPercent: Double? = null,
    val points: List<SpeedTestChartPoint> = emptyList()
) {
    val hasAnySpeedData: Boolean
        get() = points.any { it.downloadMbps != null || it.uploadMbps != null || it.pingMs != null }

    val successRatePercent: Double?
        get() = if (totalRuns > 0) (completedRuns.toDouble() / totalRuns.toDouble()) * 100.0 else null
}

/**
 * Pure analytics helper computing genuine historical speed test statistics and
 * chronological chart series strictly from real Room SpeedTestEntity rows.
 */
object SpeedTestAnalytics {

    fun analyze(entities: List<SpeedTestEntity>): SpeedTestStatistics {
        if (entities.isEmpty()) return SpeedTestStatistics()

        val completed = entities.filter {
            it.testStatus.startsWith("COMPLETED", ignoreCase = true) ||
                it.downloadAverageMbps != null ||
                it.uploadAverageMbps != null
        }
        val failedCount = entities.size - completed.size

        val chronologicalPoints = completed
            .sortedWith(compareBy<SpeedTestEntity> { it.timestamp }.thenBy { it.id })
            .map { e ->
                SpeedTestChartPoint(
                    id = e.id,
                    timestampMillis = e.timestamp,
                    networkType = e.networkType,
                    downloadMbps = e.downloadAverageMbps?.takeIf { it.isFinite() && it >= 0.0 },
                    uploadMbps = e.uploadAverageMbps?.takeIf { it.isFinite() && it >= 0.0 },
                    pingMs = e.pingMs?.takeIf { it.isFinite() && it >= 0.0 },
                    jitterMs = e.jitterMs?.takeIf { it.isFinite() && it >= 0.0 },
                    endpoint = e.testEndpoint,
                    status = e.testStatus
                )
            }

        val dlValues = chronologicalPoints.mapNotNull { it.downloadMbps }
        val ulValues = chronologicalPoints.mapNotNull { it.uploadMbps }
        val pingValues = chronologicalPoints.mapNotNull { it.pingMs }
        val jitterValues = chronologicalPoints.mapNotNull { it.jitterMs }

        val wifiRuns = chronologicalPoints.filter { it.networkType.contains("wi-fi", ignoreCase = true) || it.networkType.contains("wifi", ignoreCase = true) }
        val mobileRuns = chronologicalPoints.filter { it.networkType.contains("mobile", ignoreCase = true) || it.networkType.contains("cellular", ignoreCase = true) }

        val wifiDl = wifiRuns.mapNotNull { it.downloadMbps }
        val wifiUl = wifiRuns.mapNotNull { it.uploadMbps }
        val mobileDl = mobileRuns.mapNotNull { it.downloadMbps }
        val mobileUl = mobileRuns.mapNotNull { it.uploadMbps }

        // Compare earlier half vs recent half of download speeds to show honest performance trend
        val trendPercent = if (dlValues.size >= 4) {
            val mid = dlValues.size / 2
            val earlierAvg = dlValues.subList(0, mid).average()
            val recentAvg = dlValues.subList(mid, dlValues.size).average()
            if (earlierAvg > 0.01) ((recentAvg - earlierAvg) / earlierAvg) * 100.0 else null
        } else if (dlValues.size >= 2) {
            val first = dlValues.first()
            val last = dlValues.last()
            if (first > 0.01) ((last - first) / first) * 100.0 else null
        } else {
            null
        }

        return SpeedTestStatistics(
            totalRuns = entities.size,
            completedRuns = completed.size,
            failedRuns = failedCount.coerceAtLeast(0),
            avgDownloadMbps = dlValues.takeIf { it.isNotEmpty() }?.average(),
            maxDownloadMbps = dlValues.maxOrNull(),
            minDownloadMbps = dlValues.minOrNull(),
            avgUploadMbps = ulValues.takeIf { it.isNotEmpty() }?.average(),
            maxUploadMbps = ulValues.maxOrNull(),
            minUploadMbps = ulValues.minOrNull(),
            avgPingMs = pingValues.takeIf { it.isNotEmpty() }?.average(),
            bestPingMs = pingValues.minOrNull(),
            avgJitterMs = jitterValues.takeIf { it.isNotEmpty() }?.average(),
            wifiAvgDownloadMbps = wifiDl.takeIf { it.isNotEmpty() }?.average(),
            wifiAvgUploadMbps = wifiUl.takeIf { it.isNotEmpty() }?.average(),
            wifiTestCount = wifiRuns.size,
            mobileAvgDownloadMbps = mobileDl.takeIf { it.isNotEmpty() }?.average(),
            mobileAvgUploadMbps = mobileUl.takeIf { it.isNotEmpty() }?.average(),
            mobileTestCount = mobileRuns.size,
            downloadTrendDeltaPercent = trendPercent,
            points = chronologicalPoints
        )
    }
}
