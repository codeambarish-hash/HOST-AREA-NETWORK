package com.example.optimization

import com.example.data.local.NetworkTransport
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.data.telemetry.NetworkSnapshot
import com.example.mapping.LocationStatsSummary
import com.example.monitoring.NetworkEventTypes
import java.util.Locale

/**
 * Unified local network problem detector reusing Phase 1-5 evidence.
 *
 * Rules:
 * - Strictly evidence-backed: never invents problems from missing data.
 * - Requires sufficient samples for repeated-failure or speed-degradation diagnoses.
 * - Uses stable [DetectedNetworkProblem.problemKey] to prevent duplicate problem entries.
 * - Separates confirmed observations from possible causes.
 */
object NetworkProblemDetector {

    private const val RECENT_WINDOW_MS = 24L * 60L * 60L * 1000L

    fun detectProblems(
        snapshot: NetworkSnapshot,
        recentSignalMeasurements: List<SignalMeasurementEntity>,
        recentDiagnostics: List<DiagnosticSessionEntity>,
        recentDnsRecords: List<DnsDiagnosticEntity>,
        recentEvents: List<NetworkEventEntity>,
        recentSpeedTests: List<SpeedTestEntity>,
        locationSummaries: List<LocationStatsSummary>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<DetectedNetworkProblem> {
        val problems = LinkedHashMap<String, DetectedNetworkProblem>()
        val cutoff = nowMillis - RECENT_WINDOW_MS

        // 1. Offline / No active network vs Connected without internet
        if (!snapshot.isOnline || snapshot.transport == NetworkTransport.NONE) {
            problems["internet_unavailable"] = DetectedNetworkProblem(
                problemKey = "internet_unavailable",
                type = ProblemType.INTERNET_UNAVAILABLE,
                title = "No Active Internet Connection",
                severity = OptimizationPriority.CRITICAL,
                affectedMetric = "Connectivity",
                observedEvidence = "Android ConnectivityManager reports no active network transport.",
                possibleCauses = listOf(
                    "Wi-Fi or mobile data may be switched off",
                    "Airplane Mode may be enabled",
                    "Router or cellular coverage may be unavailable"
                ),
                sampleCount = 1,
                detectedAtMillis = nowMillis
            )
        } else if (!snapshot.isValidated) {
            val isWifi = snapshot.transport == NetworkTransport.WIFI
            val key = if (isWifi) "wifi_no_internet" else "internet_unvalidated"
            problems[key] = DetectedNetworkProblem(
                problemKey = key,
                type = if (isWifi) ProblemType.WIFI_NO_INTERNET else ProblemType.INTERNET_UNAVAILABLE,
                title = if (isWifi) "Wi-Fi Connected Without Internet" else "Internet Not Validated",
                severity = OptimizationPriority.CRITICAL,
                affectedMetric = "Internet Validation",
                observedEvidence = "Connected to ${snapshot.activeTransport}, but Android has not validated internet reachability.",
                possibleCauses = listOf(
                    "Captive portal sign-in may be required",
                    "DNS resolution or upstream gateway may be blocked",
                    "Upstream router or provider service may be interrupted"
                ),
                sampleCount = 1,
                detectedAtMillis = nowMillis
            )
        }

        // 2. Weak Wi-Fi signal (live + recent Wi-Fi samples)
        if (snapshot.wifiConnected && snapshot.wifiRssiDbm != null) {
            val rssi = snapshot.wifiRssiDbm
            val recentWifi = recentSignalMeasurements
                .filter { it.timestamp >= cutoff && it.wifiRssi != null }
                .take(10)
            val avgRssi = if (recentWifi.isNotEmpty()) recentWifi.mapNotNull { it.wifiRssi }.average() else rssi.toDouble()
            if (rssi <= -72 || (recentWifi.size >= 2 && avgRssi <= -72.0)) {
                val sev = if (rssi <= -82) OptimizationPriority.HIGH else OptimizationPriority.MEDIUM
                problems["weak_wifi"] = DetectedNetworkProblem(
                    problemKey = "weak_wifi",
                    type = ProblemType.WEAK_WIFI,
                    title = "Weak Wi-Fi Signal",
                    severity = sev,
                    affectedMetric = "Wi-Fi RSSI ($rssi dBm)",
                    observedEvidence = if (recentWifi.size >= 2) {
                        "Current RSSI is $rssi dBm (recent average ${Math.round(avgRssi)} dBm across ${recentWifi.size} samples)."
                    } else {
                        "Current measured Wi-Fi RSSI is $rssi dBm."
                    },
                    possibleCauses = listOf(
                        "Distance or physical walls between device and router",
                        "2.4 GHz or 5 GHz channel congestion",
                        "Router antenna orientation or placement"
                    ),
                    sampleCount = recentWifi.size.coerceAtLeast(1),
                    detectedAtMillis = nowMillis
                )
            }
        }

        // 3. Poor cellular signal (using technology-specific RSRP/NR when available)
        val cellDbm = snapshot.nrSsRsrpDbm ?: snapshot.lteRsrpDbm
        if (snapshot.transport == NetworkTransport.CELLULAR && cellDbm != null && cellDbm <= -105) {
            val metricLabel = if (snapshot.nrSsRsrpDbm != null) "5G NR SS-RSRP" else "LTE RSRP"
            problems["poor_cellular"] = DetectedNetworkProblem(
                problemKey = "poor_cellular",
                type = ProblemType.POOR_CELLULAR,
                title = "Poor Cellular Signal",
                severity = if (cellDbm <= -114) OptimizationPriority.HIGH else OptimizationPriority.MEDIUM,
                affectedMetric = "$metricLabel ($cellDbm dBm)",
                observedEvidence = "Active cellular $metricLabel measured at $cellDbm dBm.",
                possibleCauses = listOf(
                    "Indoor shielding or thick building materials",
                    "Distance from the serving cellular tower",
                    "Temporary carrier cell load"
                ),
                sampleCount = 1,
                detectedAtMillis = nowMillis
            )
        }

        // 4. Repeated DNS resolution failures (require >= 2 failures, never blame on 1 failure)
        val recentDns = recentDnsRecords.filter { it.timestamp >= cutoff }
        val dnsFailures = recentDns.filter { !it.success }
        if (dnsFailures.size >= 2) {
            val failureRate = (dnsFailures.size * 100.0) / recentDns.size.coerceAtLeast(1)
            problems["dns_failure"] = DetectedNetworkProblem(
                problemKey = "dns_failure",
                type = ProblemType.DNS_FAILURE,
                title = "Repeated DNS Resolution Failures",
                severity = if (failureRate >= 50.0) OptimizationPriority.HIGH else OptimizationPriority.MEDIUM,
                affectedMetric = "DNS (${dnsFailures.size}/${recentDns.size} failed)",
                observedEvidence = "${dnsFailures.size} of ${recentDns.size} recent DNS lookups failed (${String.format(Locale.US, "%.0f%%", failureRate)}).",
                possibleCauses = listOf(
                    "Active DNS resolver may be slow or unreachable",
                    "Private DNS hostname configuration may be failing",
                    "Local firewall or captive portal may intercept DNS"
                ),
                sampleCount = recentDns.size,
                detectedAtMillis = nowMillis
            )
        }

        // 5. High latency (from recent Phase 3 diagnostic sessions)
        val recentLatencies = recentDiagnostics
            .filter { it.timestamp >= cutoff && it.averageLatency != null }
            .take(5)
        if (recentLatencies.isNotEmpty()) {
            val latestLat = recentLatencies.first().averageLatency ?: 0.0
            val avgLat = recentLatencies.mapNotNull { it.averageLatency }.average()
            if (avgLat >= 100.0 && (recentLatencies.size >= 2 || latestLat >= 140.0)) {
                problems["high_latency"] = DetectedNetworkProblem(
                    problemKey = "high_latency",
                    type = ProblemType.HIGH_LATENCY,
                    title = "High Network Latency",
                    severity = if (avgLat >= 180.0) OptimizationPriority.HIGH else OptimizationPriority.MEDIUM,
                    affectedMetric = "Latency (${String.format(Locale.US, "%.1f ms", avgLat)})",
                    observedEvidence = "Average latency is ${String.format(Locale.US, "%.1f ms", avgLat)} across ${recentLatencies.size} diagnostic session(s).",
                    possibleCauses = listOf(
                        "Local network congestion or heavy downloads",
                        "Weak wireless signal requiring retransmissions",
                        "Routing delay or distant destination host"
                    ),
                    sampleCount = recentLatencies.size,
                    detectedAtMillis = nowMillis
                )
            }
        }

        // 6. High jitter
        val recentJitters = recentDiagnostics
            .filter { it.timestamp >= cutoff && it.averageJitter != null }
            .take(5)
        if (recentJitters.isNotEmpty()) {
            val avgJitter = recentJitters.mapNotNull { it.averageJitter }.average()
            if (avgJitter >= 30.0) {
                problems["high_jitter"] = DetectedNetworkProblem(
                    problemKey = "high_jitter",
                    type = ProblemType.HIGH_JITTER,
                    title = "High Jitter / Inconsistent Response",
                    severity = if (avgJitter >= 50.0) OptimizationPriority.HIGH else OptimizationPriority.MEDIUM,
                    affectedMetric = "Jitter (${String.format(Locale.US, "%.1f ms", avgJitter)})",
                    observedEvidence = "Measured average jitter is ${String.format(Locale.US, "%.1f ms", avgJitter)} across ${recentJitters.size} session(s).",
                    possibleCauses = listOf(
                        "Wi-Fi interference from neighboring networks",
                        "Background uploads/downloads saturating the link",
                        "Variable cellular radio conditions"
                    ),
                    sampleCount = recentJitters.size,
                    detectedAtMillis = nowMillis
                )
            }
        }

        // 7. Gateway reachability issue
        val gatewayIssues = recentDiagnostics
            .filter { it.timestamp >= cutoff && it.gatewayStatus != null }
            .take(3)
            .filter {
                val st = it.gatewayStatus.orEmpty()
                st.contains("unreachable", ignoreCase = true) || st.contains("failed", ignoreCase = true)
            }
        if (gatewayIssues.isNotEmpty()) {
            problems["gateway_issue"] = DetectedNetworkProblem(
                problemKey = "gateway_issue",
                type = ProblemType.GATEWAY_ISSUE,
                title = "Local Gateway Reachability Issue",
                severity = OptimizationPriority.HIGH,
                affectedMetric = "Gateway",
                observedEvidence = "${gatewayIssues.size} recent diagnostic session(s) reported gateway reachability problems.",
                possibleCauses = listOf(
                    "Local Wi-Fi router may be unresponsive or busy",
                    "DHCP lease or Wi-Fi association may need renewal",
                    "Gateway may block ICMP/TCP probe requests"
                ),
                sampleCount = gatewayIssues.size,
                detectedAtMillis = nowMillis
            )
        }

        // 8. Repeated connection interruptions
        val interruptions = recentEvents.filter {
            it.timestamp >= cutoff && (
                it.eventType == NetworkEventTypes.CONNECTION_LOST ||
                    it.eventType == NetworkEventTypes.INTERNET_UNAVAILABLE ||
                    it.eventType == NetworkEventTypes.REPEATED_DISCONNECTION
                )
        }
        if (interruptions.size >= 3) {
            problems["unstable_connection"] = DetectedNetworkProblem(
                problemKey = "unstable_connection",
                type = ProblemType.UNSTABLE_CONNECTION,
                title = "Repeated Connection Interruptions",
                severity = if (interruptions.size >= 6) OptimizationPriority.HIGH else OptimizationPriority.MEDIUM,
                affectedMetric = "Interruptions (${interruptions.size} in 24h)",
                observedEvidence = "Detected ${interruptions.size} disconnection or internet-loss events in the last 24 hours.",
                possibleCauses = listOf(
                    "Device roaming between weak Wi-Fi and mobile data",
                    "Router instability or periodic DHCP resets",
                    "Marginal coverage causing repeated reconnects"
                ),
                sampleCount = interruptions.size,
                detectedAtMillis = nowMillis
            )
        }

        // 9. Slow download speed (requires >= 2 recent speed tests below threshold)
        val recentDownloads = recentSpeedTests
            .filter { it.timestamp >= cutoff && it.downloadAverageMbps != null }
            .take(5)
        if (recentDownloads.size >= 2) {
            val avgDown = recentDownloads.mapNotNull { it.downloadAverageMbps }.average()
            if (avgDown < 10.0) {
                problems["slow_download"] = DetectedNetworkProblem(
                    problemKey = "slow_download",
                    type = ProblemType.SLOW_DOWNLOAD,
                    title = "Slow Download Throughput",
                    severity = OptimizationPriority.LOW,
                    affectedMetric = "Download (${String.format(Locale.US, "%.1f Mbps", avgDown)})",
                    observedEvidence = "Average download speed is ${String.format(Locale.US, "%.1f Mbps", avgDown)} across ${recentDownloads.size} recent speed tests.",
                    possibleCauses = listOf(
                        "Weak Wi-Fi or cellular signal limiting link rate",
                        "Other devices sharing available bandwidth",
                        "Temporary carrier or ISP congestion"
                    ),
                    sampleCount = recentDownloads.size,
                    detectedAtMillis = nowMillis
                )
            }
        }

        // 10. Location-specific weak Wi-Fi (from Phase 5 saved locations with >= 2 Wi-Fi samples)
        val weakLoc = locationSummaries
            .filter { it.wifiCount >= 2 && it.avgWifiRssi != null && it.avgWifiRssi <= -74.0 }
            .minByOrNull { it.avgWifiRssi ?: 0.0 }
        if (weakLoc != null) {
            problems["loc_weak_${weakLoc.locationId}"] = DetectedNetworkProblem(
                problemKey = "loc_weak_${weakLoc.locationId}",
                type = ProblemType.LOCATION_WEAK_SIGNAL,
                title = "Weak Wi-Fi at ${weakLoc.locationName}",
                severity = OptimizationPriority.LOW,
                affectedMetric = "${weakLoc.locationName} (${Math.round(weakLoc.avgWifiRssi ?: 0.0)} dBm)",
                observedEvidence = "Saved Wi-Fi average at ${weakLoc.breadcrumb} is ${Math.round(weakLoc.avgWifiRssi ?: 0.0)} dBm across ${weakLoc.wifiCount} samples.",
                possibleCauses = listOf(
                    "Room may be far from the primary router or shielded by walls",
                    "Another saved spot or Wi-Fi band may perform better"
                ),
                sampleCount = weakLoc.wifiCount,
                detectedAtMillis = nowMillis,
                locationContext = weakLoc.breadcrumb
            )
        }

        return problems.values.sortedBy { it.severity.sortRank }
    }
}
