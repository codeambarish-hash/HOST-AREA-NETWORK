package com.example.optimization

import com.example.data.local.room.OptimizationActionEntity
import com.example.data.local.room.OptimizationComparisonEntity
import com.example.data.local.room.OptimizationSessionEntity

enum class OptimizationPriority(val label: String, val sortRank: Int) {
    CRITICAL("Critical", 0),
    HIGH("High", 1),
    MEDIUM("Medium", 2),
    LOW("Low", 3),
    INFORMATIONAL("Info", 4)
}

enum class ProblemType(val storageKey: String, val label: String) {
    INTERNET_UNAVAILABLE("INTERNET_UNAVAILABLE", "Internet Unavailable"),
    WIFI_NO_INTERNET("WIFI_NO_INTERNET", "Connected Without Internet"),
    DNS_FAILURE("DNS_FAILURE", "DNS Resolution Issues"),
    GATEWAY_ISSUE("GATEWAY_ISSUE", "Gateway Reachability Issue"),
    WEAK_WIFI("WEAK_WIFI", "Weak Wi-Fi Signal"),
    POOR_CELLULAR("POOR_CELLULAR", "Poor Cellular Signal"),
    HIGH_LATENCY("HIGH_LATENCY", "High Latency"),
    HIGH_JITTER("HIGH_JITTER", "High Jitter"),
    UNSTABLE_CONNECTION("UNSTABLE_CONNECTION", "Unstable Connection"),
    SLOW_DOWNLOAD("SLOW_DOWNLOAD", "Slow Download Speed"),
    LOCATION_WEAK_SIGNAL("LOCATION_WEAK_SIGNAL", "Location-Specific Weak Signal");

    companion object {
        fun fromKey(key: String?): ProblemType =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: UNSTABLE_CONNECTION
    }
}

enum class SafeActionType(
    val storageKey: String,
    val label: String,
    val explanation: String
) {
    OPEN_WIFI_SETTINGS(
        "OPEN_WIFI_SETTINGS",
        "Open Wi-Fi Settings",
        "Opens Android Wi-Fi settings so you can inspect signal, reconnect, or choose another band/network manually."
    ),
    OPEN_INTERNET_SETTINGS(
        "OPEN_INTERNET_SETTINGS",
        "Open Internet Panel",
        "Opens the Android Internet connectivity panel so you can review active Wi-Fi and mobile connections manually."
    ),
    OPEN_NETWORK_SETTINGS(
        "OPEN_NETWORK_SETTINGS",
        "Open Network Settings",
        "Opens Android wireless and network settings so you can review mobile data, VPN, or Airplane Mode manually."
    ),
    OPEN_PRIVATE_DNS_SETTINGS(
        "OPEN_PRIVATE_DNS_SETTINGS",
        "Open DNS / Network Settings",
        "Opens the supported Android network settings screen where Private DNS can be reviewed or updated manually."
    ),
    OPEN_LOCATION_SETTINGS(
        "OPEN_LOCATION_SETTINGS",
        "Open Location Settings",
        "Opens Android Location settings so Wi-Fi scanning and optional GPS tagging can work when desired."
    ),
    OPEN_NOTIFICATION_SETTINGS(
        "OPEN_NOTIFICATION_SETTINGS",
        "Open App Notification Settings",
        "Opens HAN notification settings so you can manage connectivity alerts manually."
    ),
    OPEN_BATTERY_SETTINGS(
        "OPEN_BATTERY_SETTINGS",
        "Open App Details / Battery",
        "Opens HAN app settings so you can inspect battery optimization permissions manually."
    )
}

enum class SafeActionLaunchOutcome(val storageKey: String, val label: String) {
    OPENED_SETTINGS("OPENED_SETTINGS", "Opened settings screen"),
    FALLBACK_OPENED("FALLBACK_OPENED", "Opened fallback settings screen"),
    UNAVAILABLE("UNAVAILABLE", "Action unavailable")
}

data class SafeActionLaunchResult(
    val outcome: SafeActionLaunchOutcome,
    val actionType: SafeActionType,
    val message: String,
    val openedIntentLabel: String? = null
)

enum class TroubleshootingWorkflowType(val storageKey: String, val title: String) {
    WIFI_NO_INTERNET("WIFI_NO_INTERNET", "Wi-Fi Connected Without Internet"),
    WEAK_WIFI("WEAK_WIFI", "Weak Wi-Fi Signal Guide"),
    DNS_ISSUES("DNS_ISSUES", "DNS Resolution Troubleshooting"),
    GENERAL_OPTIMIZATION("GENERAL_OPTIMIZATION", "Latency & Stability Optimization");

    companion object {
        fun fromKey(key: String?): TroubleshootingWorkflowType =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: GENERAL_OPTIMIZATION
    }
}

enum class WorkflowStepKind {
    AUTO_CHECK,      // Executed by HAN using real Android APIs/diagnostics
    SETTINGS_INTENT, // Opens a supported Android Settings screen for manual user change
    USER_ACTION,     // Physical or manual user step (e.g., move closer to router)
    COMPARE_RESULT   // Runs post-action verification and compares before/after measurements
}

data class WorkflowStepDefinition(
    val index: Int,
    val title: String,
    val instruction: String,
    val kind: WorkflowStepKind,
    val optional: Boolean = false,
    val safeAction: SafeActionType? = null
)

data class ActiveWorkflowState(
    val sessionId: Long,
    val problemKey: String,
    val problemType: ProblemType,
    val problemTitle: String,
    val workflowType: TroubleshootingWorkflowType,
    val steps: List<WorkflowStepDefinition>,
    val currentStepIndex: Int,
    val stepNotes: Map<Int, String> = emptyMap(),
    val completedSteps: Set<Int> = emptySet(),
    val skippedSteps: Set<Int> = emptySet(),
    val baseline: OptimizationMeasurementBaseline? = null,
    val latestComparison: OptimizationComparisonResult? = null,
    val isRunningCheck: Boolean = false,
    val awaitingUserReturn: Boolean = false
) {
    val currentStep: WorkflowStepDefinition?
        get() = steps.getOrNull(currentStepIndex)

    val progressFraction: Float
        get() = if (steps.isEmpty()) 0f else (completedSteps.size + skippedSteps.size).toFloat() / steps.size.toFloat()
}

/**
 * Real measured problem detected from Phase 1-5 evidence.
 * Distinguishes confirmed observations from possible causes.
 */
data class DetectedNetworkProblem(
    val problemKey: String,
    val type: ProblemType,
    val title: String,
    val severity: OptimizationPriority,
    val affectedMetric: String,
    val observedEvidence: String,
    val possibleCauses: List<String>,
    val sampleCount: Int,
    val detectedAtMillis: Long,
    val locationContext: String? = null
)

/**
 * Actionable, evidence-backed recommendation generated from a detected problem.
 */
data class SmartOptimizationRecommendation(
    val id: String,
    val problemKey: String,
    val problemType: ProblemType,
    val problemTitle: String,
    val priority: OptimizationPriority,
    val evidence: String,
    val possibleCause: String,
    val suggestedAction: String,
    val expectedPurpose: String,
    val riskLevel: String,
    val requiresUserInteraction: Boolean,
    val verificationProcedure: String,
    val safeAction: SafeActionType? = null,
    val workflowType: TroubleshootingWorkflowType
)

enum class OptimizationOutcome(val storageKey: String, val label: String) {
    IMPROVED("IMPROVED", "Improved"),
    NO_SIGNIFICANT_CHANGE("NO_SIGNIFICANT_CHANGE", "No Significant Change"),
    DECREASED("DECREASED", "Decreased"),
    INCONCLUSIVE("INCONCLUSIVE", "Inconclusive");

    companion object {
        fun fromKey(key: String?): OptimizationOutcome =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: INCONCLUSIVE
    }
}

/**
 * Captured baseline or post-action real measurement set.
 * Unavailable values stay strictly null (never coerced to zero).
 */
data class OptimizationMeasurementBaseline(
    val timestampMillis: Long,
    val networkType: String,
    val diagnosticSessionId: Long? = null,
    val wifiRssiDbm: Int? = null,
    val cellularDbm: Int? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val latencyMs: Double? = null,
    val jitterMs: Double? = null,
    val probeFailureRate: Double? = null,
    val dnsResponseMs: Double? = null,
    val stabilityLabel: String? = null,
    val internetValidated: Boolean? = null
)

data class MetricDeltaRow(
    val label: String,
    val beforeFormatted: String,
    val afterFormatted: String,
    val deltaLabel: String,
    val improved: Boolean?, // true = better, false = worse, null = neutral/insufficient
    val unit: String
)

data class OptimizationComparisonResult(
    val outcome: OptimizationOutcome,
    val networkChanged: Boolean,
    val baselineNetworkType: String,
    val afterNetworkType: String,
    val deltas: List<MetricDeltaRow>,
    val summary: String,
    val comparableMetricCount: Int,
    val baseline: OptimizationMeasurementBaseline,
    val after: OptimizationMeasurementBaseline
)

data class Phase6OptimizationUiState(
    val currentNetworkLabel: String = "Checking…",
    val currentQualityLabel: String = "Unknown",
    val isOnline: Boolean = false,
    val isValidated: Boolean = false,
    val lastAnalyzedAtMillis: Long? = null,
    val detectedProblems: List<DetectedNetworkProblem> = emptyList(),
    val recommendations: List<SmartOptimizationRecommendation> = emptyList(),
    val dismissedRecommendationIds: Set<String> = emptySet(),
    val activeWorkflow: ActiveWorkflowState? = null,
    val resumableSession: OptimizationSessionEntity? = null,
    val latestComparison: OptimizationComparisonResult? = null,
    val historySessions: List<OptimizationSessionEntity> = emptyList(),
    val historyComparisons: List<OptimizationComparisonEntity> = emptyList(),
    val selectedSessionActions: List<OptimizationActionEntity> = emptyList(),
    val isAnalyzing: Boolean = false,
    val isVerifying: Boolean = false,
    val bestSavedLocationHint: String? = null
)
