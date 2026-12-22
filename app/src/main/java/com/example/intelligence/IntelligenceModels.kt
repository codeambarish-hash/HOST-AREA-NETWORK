package com.example.intelligence

import com.example.data.local.room.NetworkAnomalyEntity
import com.example.data.local.room.NetworkInsightEntity
import com.example.data.local.room.NetworkRecommendationEntity

enum class QualityClassification(val label: String) {
    EXCELLENT("Excellent"),
    GOOD("Good"),
    FAIR("Fair"),
    POOR("Poor"),
    UNSTABLE("Unstable"),
    INSUFFICIENT_DATA("Insufficient Data")
}

enum class TrendPeriod(val label: String, val windowMillis: Long, val bucketCount: Int) {
    HOURLY("Hourly", 24L * 60L * 60L * 1000L, 24),
    DAILY("Daily", 7L * 24L * 60L * 60L * 1000L, 7),
    WEEKLY("Weekly", 28L * 24L * 60L * 60L * 1000L, 4),
    MONTHLY("Monthly", 90L * 24L * 60L * 60L * 1000L, 3)
}

enum class TrendMetric(val label: String, val unit: String) {
    DOWNLOAD("Download", "Mbps"),
    UPLOAD("Upload", "Mbps"),
    LATENCY("Latency", "ms"),
    JIT("Jitter", "ms"),
    WIFI_SIGNAL("Wi-Fi RSSI", "dBm"),
    CELLULAR_SIGNAL("Cellular", "dBm")
}

enum class AnomalySeverity(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High")
}

enum class AnomalySensitivity(
    val label: String,
    val zThreshold: Double,
    val relativeDeltaThreshold: Double,
    val rssiDropThresholdDbm: Double
) {
    LOW("Low", zThreshold = 2.8, relativeDeltaThreshold = 0.80, rssiDropThresholdDbm = 16.0),
    BALANCED("Balanced", zThreshold = 2.2, relativeDeltaThreshold = 0.50, rssiDropThresholdDbm = 12.0),
    HIGH("High", zThreshold = 1.7, relativeDeltaThreshold = 0.35, rssiDropThresholdDbm = 9.0)
}

enum class ConfidenceLevel(val label: String) {
    LOW("Low confidence"),
    MEDIUM("Moderate confidence"),
    HIGH("High confidence")
}

enum class ComparisonMode(val label: String) {
    WIFI_VS_MOBILE("Wi-Fi vs Mobile"),
    TODAY_VS_YESTERDAY("Today vs Yesterday"),
    WEEK_VS_LAST_WEEK("This Week vs Last Week"),
    CURRENT_VS_HISTORICAL("Current vs Historical"),
    SAVED_LOCATIONS("Saved Locations"),
    WIFI_NETWORKS("Wi-Fi Networks")
}

data class IntelligenceSettings(
    val enabled: Boolean = true,
    val anomalyDetectionEnabled: Boolean = true,
    val predictionsEnabled: Boolean = true,
    val recommendationsEnabled: Boolean = true,
    val analysisPeriodDays: Int = 7,
    val anomalySensitivity: AnomalySensitivity = AnomalySensitivity.BALANCED
)

/**
 * Explainable quality sub-score for a single measured network dimension.
 * Missing dimensions have [available] = false and are NEVER assigned 100.
 */
data class QualityDimensionScore(
    val key: String,
    val label: String,
    val baseWeightPercent: Int,
    val effectiveWeightPercent: Int,
    val score: Double?,
    val measuredValueLabel: String,
    val sampleCount: Int,
    val formulaSummary: String,
    val available: Boolean
)

data class NetworkQualityReport(
    val score: Int?,
    val classification: QualityClassification,
    val networkTypeLabel: String,
    val dataSufficiencyLabel: String,
    val sampleCount: Int,
    val dimensions: List<QualityDimensionScore>,
    val previousScore: Int? = null,
    val scoreChangeExplanation: String? = null,
    val instabilityNote: String? = null,
    val analyzedAtMillis: Long = System.currentTimeMillis()
)

data class TrendBucketPoint(
    val label: String,
    val bucketStartMillis: Long,
    val avgDownloadMbps: Double? = null,
    val avgUploadMbps: Double? = null,
    val avgLatencyMs: Double? = null,
    val avgJitterMs: Double? = null,
    val avgWifiRssiDbm: Double? = null,
    val avgCellularDbm: Double? = null,
    val interruptionCount: Int = 0,
    val sampleCount: Int = 0
)

data class TrendSummaryInsight(
    val key: String,
    val metric: String,
    val title: String,
    val description: String,
    val deltaPercent: Double? = null,
    val sampleCount: Int
)

data class TrendAnalysisResult(
    val period: TrendPeriod,
    val buckets: List<TrendBucketPoint>,
    val insights: List<TrendSummaryInsight>,
    val totalSamples: Int
)

data class DetectedPattern(
    val key: String,
    val patternType: String,
    val title: String,
    val description: String,
    val evidence: String,
    val severity: String,
    val sampleCount: Int,
    val relatedMetric: String? = null,
    val timestampMillis: Long
)

data class DetectedAnomaly(
    val key: String,
    val metricType: String,
    val previousValue: Double?,
    val currentValue: Double,
    val baselineValue: Double,
    val deviation: Double,
    val severity: AnomalySeverity,
    val timestampMillis: Long,
    val explanation: String
)

data class MetricPrediction(
    val metricLabel: String,
    val unit: String,
    val expectedCenter: Double?,
    val expectedLow: Double?,
    val expectedHigh: Double?,
    val trendDirection: String,
    val confidence: ConfidenceLevel?,
    val historicalPeriodLabel: String,
    val sampleCount: Int,
    val methodLabel: String,
    val sufficientData: Boolean,
    val message: String
)

data class PredictionReport(
    val download: MetricPrediction,
    val upload: MetricPrediction,
    val latency: MetricPrediction,
    val instabilityWindowNote: String?,
    val qualityTrendLabel: String,
    val generatedAtMillis: Long
)

data class GeneratedRecommendation(
    val recommendationType: String,
    val dedupKey: String,
    val title: String,
    val description: String,
    val evidence: String,
    val relatedAnomalyKey: String? = null,
    val timestampMillis: Long
)

data class ComparisonMetricRow(
    val metricLabel: String,
    val unit: String,
    val valueA: Double?,
    val valueB: Double?,
    val sampleCountA: Int,
    val sampleCountB: Int,
    val higherIsBetter: Boolean,
    val winnerSide: String? // "A", "B", or null when tied/insufficient
)

data class NetworkComparisonResult(
    val mode: ComparisonMode,
    val labelA: String,
    val labelB: String,
    val sampleCountA: Int,
    val sampleCountB: Int,
    val timeRangeLabel: String,
    val rows: List<ComparisonMetricRow>,
    val summary: String,
    val isIncomplete: Boolean
)

data class IntelligenceUiState(
    val isAnalyzing: Boolean = false,
    val settings: IntelligenceSettings = IntelligenceSettings(),
    val selectedTrendPeriod: TrendPeriod = TrendPeriod.DAILY,
    val selectedTrendMetric: TrendMetric = TrendMetric.DOWNLOAD,
    val selectedComparisonMode: ComparisonMode = ComparisonMode.WIFI_VS_MOBILE,
    val selectedLocationIdA: String? = null,
    val selectedLocationIdB: String? = null,
    val selectedWifiSsidA: String? = null,
    val selectedWifiSsidB: String? = null,
    val qualityReport: NetworkQualityReport? = null,
    val trendResult: TrendAnalysisResult? = null,
    val predictionReport: PredictionReport? = null,
    val comparisonResult: NetworkComparisonResult? = null,
    val availableLocationOptions: List<Pair<String, String>> = emptyList(),
    val availableWifiSsids: List<String> = emptyList(),
    val persistedInsights: List<NetworkInsightEntity> = emptyList(),
    val persistedAnomalies: List<NetworkAnomalyEntity> = emptyList(),
    val persistedRecommendations: List<NetworkRecommendationEntity> = emptyList(),
    val lastAnalyzedMillis: Long? = null,
    val totalHistoricalRecords: Int = 0
)
