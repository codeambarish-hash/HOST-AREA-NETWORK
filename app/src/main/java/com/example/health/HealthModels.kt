package com.example.health

import com.example.data.local.room.NetworkHealthReportEntity

/**
 * Phase 9 overall network health status bands mapped from a 0–100 score.
 */
enum class HealthStatus(val label: String, val description: String) {
    EXCELLENT("Excellent", "Your connection is strong, responsive, and reliable."),
    GOOD("Good", "Your connection performs well with minor variations."),
    FAIR("Fair", "Usable connection with noticeable slowdowns or signal dips."),
    POOR("Poor", "Significant network issues are affecting reliability or speed."),
    NO_CONNECTION("No Connection", "No active internet connection was detected.");

    companion object {
        fun fromScore(score: Int, hasActiveNetwork: Boolean): HealthStatus = when {
            !hasActiveNetwork || score <= 0 -> NO_CONNECTION
            score >= 85 -> EXCELLENT
            score >= 70 -> GOOD
            score >= 50 -> FAIR
            else -> POOR
        }

        fun fromLabel(label: String): HealthStatus =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) } ?: NO_CONNECTION
    }
}

enum class HealthIssueSeverity(val label: String, val rank: Int) {
    CRITICAL("Critical", 0),
    HIGH("High", 1),
    MEDIUM("Medium", 2),
    LOW("Low", 3),
    INFO("Info", 4)
}

/**
 * Score breakdown for one evaluated network health dimension.
 * When [isAvailable] is false, [score] is null and the dimension is excluded
 * from weighted averaging so unavailable metrics never masquerade as failures.
 */
data class HealthDimensionScore(
    val id: String,
    val label: String,
    val weight: Double,
    val score: Int?,
    val measuredValue: String,
    val isAvailable: Boolean,
    val note: String
)

data class HealthScoreResult(
    val overallScore: Int,
    val status: HealthStatus,
    val dimensions: List<HealthDimensionScore>,
    val evaluatedDimensions: Int,
    val unavailableDimensions: Int,
    val summary: String
)

data class TroubleshootingStep(
    val number: Int,
    val title: String,
    val instruction: String,
    val verificationHint: String
)

data class DetectedHealthIssue(
    val id: String,
    val title: String,
    val severity: HealthIssueSeverity,
    val detectedCondition: String,
    val possibleCause: String,
    val recommendedSolution: String,
    val diagnosticResult: String,
    val steps: List<TroubleshootingStep>
)

data class ContextualRecommendation(
    val id: String,
    val title: String,
    val actionSummary: String,
    val evidence: String,
    val priority: HealthIssueSeverity
)

data class StabilityAnalysisReport(
    val windowLabel: String = "Last 24 hours",
    val stabilityPercent: Double? = null,
    val interruptionCount: Int = 0,
    val recoveryCount: Int = 0,
    val meanLatencyMs: Double? = null,
    val latencyStdDevMs: Double? = null,
    val latencyConsistencyLabel: String = "Unavailable",
    val signalMinDbm: Int? = null,
    val signalMaxDbm: Int? = null,
    val signalSpreadDbm: Int? = null,
    val signalFluctuationLabel: String = "Unavailable",
    val historicalStabilityPercent: Double? = null,
    val historicalDeltaPercent: Double? = null,
    val sampleCount: Int = 0,
    val eventCount: Int = 0,
    val summary: String = "Collect more monitoring and diagnostic readings to compute stability."
)

enum class OneTapDiagnosisStep(val order: Int, val label: String) {
    CHECK_NETWORK(1, "Checking network availability"),
    INSPECT_CONNECTION(2, "Inspecting connection type"),
    MEASURE_LATENCY(3, "Measuring connectivity and latency"),
    CHECK_DNS(4, "Checking DNS resolution"),
    EVALUATE_SIGNAL(5, "Evaluating available signal info"),
    ANALYZE_STABILITY(6, "Analyzing network stability"),
    GENERATE_REPORT(7, "Generating diagnostic report")
}

data class OneTapDiagnosisProgress(
    val isRunning: Boolean = false,
    val currentStep: OneTapDiagnosisStep? = null,
    val completedSteps: Set<OneTapDiagnosisStep> = emptySet(),
    val progressFraction: Float = 0f,
    val statusMessage: String = "Tap Diagnose Network to run a full local check.",
    val errorMessage: String? = null
)

data class HealthReportComparison(
    val newer: NetworkHealthReportEntity,
    val older: NetworkHealthReportEntity,
    val scoreDelta: Int,
    val stabilityDeltaPercent: Double?,
    val latencyDeltaMs: Double?,
    val packetLossDeltaPercent: Double?,
    val signalDeltaDbm: Int?,
    val summary: String
)

data class HealthEvaluationInputs(
    val latencyMs: Double? = null,
    val packetLossPercent: Double? = null,
    val dnsResolved: Boolean? = null,
    val dnsMs: Long? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val stabilityPercent: Double? = null,
    val interruptionCount: Int = 0,
    val dnsProbeFailed: Boolean = false,
    val latencyProbeFailed: Boolean = false
)

data class Phase9HealthUiState(
    val scoreResult: HealthScoreResult? = null,
    val issues: List<DetectedHealthIssue> = emptyList(),
    val recommendations: List<ContextualRecommendation> = emptyList(),
    val stabilityReport: StabilityAnalysisReport = StabilityAnalysisReport(),
    val progress: OneTapDiagnosisProgress = OneTapDiagnosisProgress(),
    val reports: List<NetworkHealthReportEntity> = emptyList(),
    val latestReport: NetworkHealthReportEntity? = null,
    val selectedCompareIds: Set<Long> = emptySet(),
    val comparison: HealthReportComparison? = null,
    val lastDiagnosedMillis: Long? = null,
    val lastAlertMessage: String? = null
)
