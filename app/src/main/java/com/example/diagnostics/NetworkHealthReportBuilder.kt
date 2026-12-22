package com.example.diagnostics

import java.util.Locale

/**
 * Combines real Phase 3 diagnostic results into a single rule-based NetworkHealthReport.
 * Assigns a classification only when sufficient valid measurements exist, and never
 * claims a single definite root cause when multiple explanations are possible.
 */
object NetworkHealthReportBuilder {

    fun build(
        networkType: String,
        internetResult: InternetConnectivityResult,
        dnsResult: DnsQueryResult?,
        latencyResult: LatencyAnalysisResult?,
        jitterResult: JitterAnalysisResult?,
        probeReliabilityResult: ProbeReliabilityResult?,
        gatewayResult: GatewayDiagnosticResult?,
        httpsResult: HttpsDiagnosticResult?,
        interrupted: Boolean = false,
        timestampMillis: Long = System.currentTimeMillis()
    ): NetworkHealthReport {
        val findings = mutableListOf<DiagnosticIssueFinding>()
        val nextSteps = mutableListOf<String>()

        // Evidence-based observations (matching PDF Module 8 table)
        if (!internetResult.isConnected) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "No active network",
                    possibleExplanation = "Wi-Fi and mobile data are disconnected or Airplane Mode is active",
                    severity = FindingSeverity.CRITICAL
                )
            )
            nextSteps.add("Reconnect to Wi-Fi or enable mobile data, then rerun diagnostics.")
        } else if (!internetResult.isValidated) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "No validated internet",
                    possibleExplanation = "Upstream connectivity may be unavailable or behind a captive portal",
                    severity = FindingSeverity.WARNING
                )
            )
            nextSteps.add("Check for a captive portal sign-in page or restart the router if needed.")
        }

        if (dnsResult != null && !dnsResult.success) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "DNS resolution failed",
                    possibleExplanation = "DNS service, resolver timeout, or upstream routing issue",
                    severity = FindingSeverity.CRITICAL
                )
            )
            nextSteps.add("Compare against another DNS resolver (e.g. 1.1.1.1 or 8.8.8.8) to check if the default resolver is failing.")
        } else if (dnsResult?.responseTimeMs != null && dnsResult.responseTimeMs > 250L) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "Slow DNS response (${dnsResult.responseTimeMs} ms)",
                    possibleExplanation = "Resolver load, high round-trip latency, or upstream congestion",
                    severity = FindingSeverity.WARNING
                )
            )
        }

        if (gatewayResult != null && gatewayResult.isReachable == false) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "Gateway unreachable",
                    possibleExplanation = "Local network/gateway issue or router firewall filtering direct probes",
                    severity = FindingSeverity.WARNING
                )
            )
            nextSteps.add("If websites fail to load, check router power and proximity; otherwise ICMP/TCP filtering may be expected.")
        }

        val avgLatency = latencyResult?.avgMs
        if (latencyResult != null && latencyResult.successCount == 0 && internetResult.isConnected) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "All latency probes timed out",
                    possibleExplanation = "Destination may block probes or upstream connectivity is interrupted",
                    severity = FindingSeverity.CRITICAL
                )
            )
            nextSteps.add("Try testing another destination host to rule out a destination-side block.")
        } else if (avgLatency != null && avgLatency > 150.0) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "High latency (${fmt(avgLatency)} ms avg)",
                    possibleExplanation = "Slow network response, congestion, or long routing path",
                    severity = FindingSeverity.WARNING
                )
            )
            nextSteps.add("Move closer to the access point or reduce concurrent heavy downloads.")
        }

        val avgJitter = jitterResult?.averageJitterMs
        if (avgJitter != null && avgJitter > 50.0) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "High jitter (${fmt(avgJitter)} ms)",
                    possibleExplanation = "Inconsistent response times from wireless interference or congestion",
                    severity = FindingSeverity.CRITICAL
                )
            )
            nextSteps.add("Switch to a less congested Wi-Fi band (5/6 GHz) or retest closer to the router.")
        } else if (avgJitter != null && avgJitter >= 20.0) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "Moderate jitter (${fmt(avgJitter)} ms)",
                    possibleExplanation = "Variable response times observed across consecutive probes",
                    severity = FindingSeverity.WARNING
                )
            )
        }

        val failureRate = probeReliabilityResult?.failureRatePercent
        if (failureRate != null && failureRate > 15.0) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "${probeReliabilityResult.label} ${fmt(failureRate)}%",
                    possibleExplanation = "Intermittent drops, unstable wireless link, or destination throttling",
                    severity = FindingSeverity.CRITICAL
                )
            )
        } else if (failureRate != null && failureRate > 0.0) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "${probeReliabilityResult.label} ${fmt(failureRate)}%",
                    possibleExplanation = "Some probes timed out; may reflect transient loss or server filtering",
                    severity = FindingSeverity.WARNING
                )
            )
        }

        if (httpsResult != null && !httpsResult.connected) {
            findings.add(
                DiagnosticIssueFinding(
                    observedResult = "HTTPS failure",
                    possibleExplanation = "Destination, TLS certificate/clock, or connectivity issue",
                    severity = FindingSeverity.CRITICAL
                )
            )
            nextSteps.add("Verify device date/time and test a different HTTPS destination.")
        }

        val hasEnoughCoreTests = !interrupted &&
            dnsResult != null &&
            latencyResult != null &&
            httpsResult != null

        val criticalCount = findings.count { it.severity == FindingSeverity.CRITICAL }
        val warningCount = findings.count { it.severity == FindingSeverity.WARNING }

        val classification = when {
            interrupted -> DiagnosticHealthClassification.INCOMPLETE_TEST
            !internetResult.isConnected -> DiagnosticHealthClassification.CONNECTION_PROBLEM
            !hasEnoughCoreTests -> DiagnosticHealthClassification.INCOMPLETE_TEST
            !dnsResult.success || !httpsResult.connected || (latencyResult.successCount == 0) ->
                DiagnosticHealthClassification.CONNECTION_PROBLEM
            (avgJitter != null && avgJitter > 50.0) || (failureRate != null && failureRate > 15.0) ->
                DiagnosticHealthClassification.UNSTABLE
            criticalCount > 0 -> DiagnosticHealthClassification.CONNECTION_PROBLEM
            warningCount > 0 -> DiagnosticHealthClassification.MINOR_ISSUES
            else -> DiagnosticHealthClassification.HEALTHY
        }

        if (nextSteps.isEmpty() && classification == DiagnosticHealthClassification.HEALTHY) {
            nextSteps.add("All completed checks look healthy on $networkType.")
        }

        val summary = buildString {
            append("${classification.label} on $networkType")
            avgLatency?.let { append(" • Avg ${fmt(it)} ms") }
            avgJitter?.let { append(" • Jitter ${fmt(it)} ms") }
            failureRate?.let { append(" • ${probeReliabilityResult.label} ${String.format(Locale.US, "%.0f", it)}%") }
            if (interrupted) append(" (Interrupted)")
        }

        return NetworkHealthReport(
            timestampMillis = timestampMillis,
            networkType = networkType,
            internetResult = internetResult,
            dnsResult = dnsResult,
            latencyResult = latencyResult,
            jitterResult = jitterResult,
            probeReliabilityResult = probeReliabilityResult,
            gatewayResult = gatewayResult,
            httpsResult = httpsResult,
            classification = classification,
            findings = findings,
            suggestedNextSteps = nextSteps.distinct(),
            interrupted = interrupted,
            summary = summary
        )
    }

    private fun fmt(value: Double): String = String.format(Locale.US, "%.1f", value)
}
