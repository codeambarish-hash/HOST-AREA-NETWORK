package com.example.optimization

/**
 * Generates prioritized, actionable optimization recommendations from detected problems.
 *
 * Guarantees:
 * - Every recommendation includes evidence, possible cause, suggested action, expected purpose,
 *   risk level, user interaction requirement, and verification procedure.
 * - Never assigns high priority to minor issues.
 * - Suppresses duplicate or dismissed recommendation IDs.
 */
object OptimizationRecommendationEngine {

    fun generate(
        problems: List<DetectedNetworkProblem>,
        dismissedIds: Set<String> = emptySet(),
        bestSavedLocationHint: String? = null
    ): List<SmartOptimizationRecommendation> {
        val seenKeys = mutableSetOf<String>()
        val results = mutableListOf<SmartOptimizationRecommendation>()

        for (problem in problems.sortedBy { it.severity.sortRank }) {
            val recId = "rec_${problem.problemKey}"
            if (recId in dismissedIds || !seenKeys.add(problem.problemKey)) continue

            val rec = when (problem.type) {
                ProblemType.INTERNET_UNAVAILABLE -> SmartOptimizationRecommendation(
                    id = recId,
                    problemKey = problem.problemKey,
                    problemType = problem.type,
                    problemTitle = problem.title,
                    priority = problem.severity,
                    evidence = problem.observedEvidence,
                    possibleCause = problem.possibleCauses.firstOrNull() ?: "Active transport is disconnected.",
                    suggestedAction = "Open Android Internet settings to turn on Wi-Fi or mobile data and verify Airplane Mode is off.",
                    expectedPurpose = "Restore an active network transport so internet traffic can flow.",
                    riskLevel = "Safe (manual settings)",
                    requiresUserInteraction = true,
                    verificationProcedure = "Return to HAN and confirm ConnectivityManager validates internet access.",
                    safeAction = SafeActionType.OPEN_INTERNET_SETTINGS,
                    workflowType = TroubleshootingWorkflowType.WIFI_NO_INTERNET
                )
                ProblemType.WIFI_NO_INTERNET -> SmartOptimizationRecommendation(
                    id = recId,
                    problemKey = problem.problemKey,
                    problemType = problem.type,
                    problemTitle = problem.title,
                    priority = problem.severity,
                    evidence = problem.observedEvidence,
                    possibleCause = problem.possibleCauses.firstOrNull() ?: "Connected Wi-Fi lacks validated upstream access.",
                    suggestedAction = "Run the guided no-internet workflow to check DNS and HTTPS, then reconnect or check the router/captive portal.",
                    expectedPurpose = "Isolate whether the issue is local Wi-Fi, captive portal, DNS, or upstream connectivity.",
                    riskLevel = "Safe (read-only checks + manual settings)",
                    requiresUserInteraction = true,
                    verificationProcedure = "Rerun full diagnostics and confirm internet validation changes to available.",
                    safeAction = SafeActionType.OPEN_WIFI_SETTINGS,
                    workflowType = TroubleshootingWorkflowType.WIFI_NO_INTERNET
                )
                ProblemType.DNS_FAILURE -> SmartOptimizationRecommendation(
                    id = recId,
                    problemKey = problem.problemKey,
                    problemType = problem.type,
                    problemTitle = problem.title,
                    priority = problem.severity,
                    evidence = problem.observedEvidence,
                    possibleCause = problem.possibleCauses.firstOrNull() ?: "Repeated domain lookups failed.",
                    suggestedAction = "Compare supported public DNS resolvers and optionally inspect Private DNS settings manually.",
                    expectedPurpose = "Check if switching resolvers or fixing Private DNS restores reliable name resolution.",
                    riskLevel = "Safe (manual review only)",
                    requiresUserInteraction = true,
                    verificationProcedure = "Rerun DNS diagnostics and verify consecutive lookup success.",
                    safeAction = SafeActionType.OPEN_PRIVATE_DNS_SETTINGS,
                    workflowType = TroubleshootingWorkflowType.DNS_ISSUES
                )
                ProblemType.WEAK_WIFI -> SmartOptimizationRecommendation(
                    id = recId,
                    problemKey = problem.problemKey,
                    problemType = problem.type,
                    problemTitle = problem.title,
                    priority = problem.severity,
                    evidence = problem.observedEvidence,
                    possibleCause = problem.possibleCauses.firstOrNull() ?: "Distance or obstacles are attenuating signal.",
                    suggestedAction = buildString {
                        append("Move closer to the router or test the 2.4 GHz/5 GHz band.")
                        if (!bestSavedLocationHint.isNullOrBlank()) {
                            append(" Best recorded place: $bestSavedLocationHint.")
                        }
                    },
                    expectedPurpose = "Improve Wi-Fi RSSI and reduce retransmissions or drops.",
                    riskLevel = "None (physical move)",
                    requiresUserInteraction = true,
                    verificationProcedure = "Measure live Wi-Fi RSSI again and compare against baseline dBm.",
                    safeAction = SafeActionType.OPEN_WIFI_SETTINGS,
                    workflowType = TroubleshootingWorkflowType.WEAK_WIFI
                )
                ProblemType.POOR_CELLULAR -> SmartOptimizationRecommendation(
                    id = recId,
                    problemKey = problem.problemKey,
                    problemType = problem.type,
                    problemTitle = problem.title,
                    priority = problem.severity,
                    evidence = problem.observedEvidence,
                    possibleCause = problem.possibleCauses.firstOrNull() ?: "Indoor shielding or distance from cell tower.",
                    suggestedAction = "Move near a window or open area, or use Wi-Fi if available.",
                    expectedPurpose = "Improve cellular signal reception (RSRP/NR SS-RSRP) and stability.",
                    riskLevel = "None (physical move)",
                    requiresUserInteraction = true,
                    verificationProcedure = "Recheck cellular signal metrics on the same network type.",
                    safeAction = SafeActionType.OPEN_NETWORK_SETTINGS,
                    workflowType = TroubleshootingWorkflowType.GENERAL_OPTIMIZATION
                )
                ProblemType.HIGH_LATENCY -> SmartOptimizationRecommendation(
                    id = recId,
                    problemKey = problem.problemKey,
                    problemType = problem.type,
                    problemTitle = problem.title,
                    priority = problem.severity,
                    evidence = problem.observedEvidence,
                    possibleCause = problem.possibleCauses.firstOrNull() ?: "Congestion or high radio retransmission.",
                    suggestedAction = "Run the latency optimization guide, pause heavy background downloads, and check signal strength.",
                    expectedPurpose = "Lower round-trip response time for smoother browsing and calls.",
                    riskLevel = "Safe (diagnostics + manual check)",
                    requiresUserInteraction = true,
                    verificationProcedure = "Rerun latency diagnostics on the same destination and compare average ms.",
                    safeAction = SafeActionType.OPEN_WIFI_SETTINGS,
                    workflowType = TroubleshootingWorkflowType.GENERAL_OPTIMIZATION
                )
                ProblemType.HIGH_JITTER -> SmartOptimizationRecommendation(
                    id = recId,
                    problemKey = problem.problemKey,
                    problemType = problem.type,
                    problemTitle = problem.title,
                    priority = problem.severity,
                    evidence = problem.observedEvidence,
                    possibleCause = problem.possibleCauses.firstOrNull() ?: "Variable wireless interference or link load.",
                    suggestedAction = "Check Wi-Fi Analyzer channel overlap and reduce competing traffic on the network.",
                    expectedPurpose = "Stabilize packet timing and reduce response-time spikes.",
                    riskLevel = "Safe (read-only analysis)",
                    requiresUserInteraction = true,
                    verificationProcedure = "Rerun latency/jitter diagnostics and compare average jitter ms.",
                    safeAction = SafeActionType.OPEN_WIFI_SETTINGS,
                    workflowType = TroubleshootingWorkflowType.GENERAL_OPTIMIZATION
                )
                ProblemType.GATEWAY_ISSUE -> SmartOptimizationRecommendation(
                    id = recId,
                    problemKey = problem.problemKey,
                    problemType = problem.type,
                    problemTitle = problem.title,
                    priority = problem.severity,
                    evidence = problem.observedEvidence,
                    possibleCause = problem.possibleCauses.firstOrNull() ?: "Local router or DHCP association issue.",
                    suggestedAction = "Reconnect to Wi-Fi in Android settings and verify the local router is powered and responsive.",
                    expectedPurpose = "Restore reliable local communication with your network gateway.",
                    riskLevel = "Safe (manual reconnect)",
                    requiresUserInteraction = true,
                    verificationProcedure = "Rerun gateway diagnostics and confirm reachability.",
                    safeAction = SafeActionType.OPEN_WIFI_SETTINGS,
                    workflowType = TroubleshootingWorkflowType.WIFI_NO_INTERNET
                )
                ProblemType.UNSTABLE_CONNECTION -> SmartOptimizationRecommendation(
                    id = recId,
                    problemKey = problem.problemKey,
                    problemType = problem.type,
                    problemTitle = problem.title,
                    priority = problem.severity,
                    evidence = problem.observedEvidence,
                    possibleCause = problem.possibleCauses.firstOrNull() ?: "Frequent drops or network switching.",
                    suggestedAction = "Review Wi-Fi settings and battery restrictions, and test whether stability improves closer to the router.",
                    expectedPurpose = "Reduce repeated connection drops and unintended transport switching.",
                    riskLevel = "Safe (manual settings review)",
                    requiresUserInteraction = true,
                    verificationProcedure = "Monitor live status and compare before/after signal and diagnostics.",
                    safeAction = SafeActionType.OPEN_BATTERY_SETTINGS,
                    workflowType = TroubleshootingWorkflowType.GENERAL_OPTIMIZATION
                )
                ProblemType.SLOW_DOWNLOAD -> SmartOptimizationRecommendation(
                    id = recId,
                    problemKey = problem.problemKey,
                    problemType = problem.type,
                    problemTitle = problem.title,
                    priority = problem.severity,
                    evidence = problem.observedEvidence,
                    possibleCause = problem.possibleCauses.firstOrNull() ?: "Weak link rate or shared bandwidth.",
                    suggestedAction = "Check signal strength, try switching Wi-Fi band if supported, or compare nearby saved locations.",
                    expectedPurpose = "Investigate whether signal or local congestion limits throughput.",
                    riskLevel = "Safe (read-only tests)",
                    requiresUserInteraction = true,
                    verificationProcedure = "Run a comparable speed test on the same network type and compare Mbps.",
                    safeAction = SafeActionType.OPEN_WIFI_SETTINGS,
                    workflowType = TroubleshootingWorkflowType.WEAK_WIFI
                )
                ProblemType.LOCATION_WEAK_SIGNAL -> SmartOptimizationRecommendation(
                    id = recId,
                    problemKey = problem.problemKey,
                    problemType = problem.type,
                    problemTitle = problem.title,
                    priority = problem.severity,
                    evidence = problem.observedEvidence,
                    possibleCause = problem.possibleCauses.firstOrNull() ?: "Room attenuation relative to router.",
                    suggestedAction = buildString {
                        append("Compare nearby rooms in Location Intelligence or consider moving the router/adding an access point.")
                        if (!bestSavedLocationHint.isNullOrBlank()) {
                            append(" Best measured spot: $bestSavedLocationHint.")
                        }
                    },
                    expectedPurpose = "Balance wireless coverage in lower-signal rooms.",
                    riskLevel = "None (planning guidance)",
                    requiresUserInteraction = true,
                    verificationProcedure = "Retest signal in the same saved location after any placement change.",
                    safeAction = SafeActionType.OPEN_WIFI_SETTINGS,
                    workflowType = TroubleshootingWorkflowType.WEAK_WIFI
                )
            }
            results.add(rec)
        }

        return results
    }
}
