package com.example.intelligence

import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.SignalMeasurementEntity
import java.util.Locale

/**
 * Module 6 — Local Rule-Based Smart Network Recommendation Engine.
 * Produces practical, evidence-backed suggestions without claiming guaranteed fixes
 * and without auto-modifying system network settings. Suppresses duplicates via dedupKey.
 */
object NetworkRecommendationEngine {

    fun generate(
        patterns: List<DetectedPattern>,
        anomalies: List<DetectedAnomaly>,
        latestSession: DiagnosticSessionEntity?,
        recentSignals: List<SignalMeasurementEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<GeneratedRecommendation> {
        val recs = mutableListOf<GeneratedRecommendation>()

        // Weak Wi-Fi signal
        val weakWifiPattern = patterns.firstOrNull { it.patternType == "WEAK_WIFI" }
        val wifiAnom = anomalies.firstOrNull { it.metricType == "Wi-Fi RSSI" }
        val latestWifiRssi = recentSignals.mapNotNull { it.wifiRssi }.firstOrNull()
        if (weakWifiPattern != null || wifiAnom != null || (latestWifiRssi != null && latestWifiRssi <= -78)) {
            val evidence = weakWifiPattern?.evidence
                ?: wifiAnom?.explanation
                ?: "Latest Wi-Fi RSSI measured at $latestWifiRssi dBm"
            recs += GeneratedRecommendation(
                recommendationType = "WEAK_WIFI",
                dedupKey = "rec_weak_wifi",
                title = "Move closer to the router",
                description = "Reducing distance or obstructions between your device and access point often improves Wi-Fi reception. Testing 5 GHz vs 2.4 GHz can also help.",
                evidence = evidence,
                relatedAnomalyKey = wifiAnom?.key,
                timestampMillis = nowMillis
            )
        }

        // High latency
        val highLatPattern = patterns.firstOrNull { it.patternType == "HIGH_LATENCY" }
        val latAnom = anomalies.firstOrNull { it.metricType == "Latency" }
        if (highLatPattern != null || latAnom != null || (latestSession?.averageLatency ?: 0.0) >= 120.0) {
            val evidence = latAnom?.explanation
                ?: highLatPattern?.evidence
                ?: "Latest diagnostic latency averaged ${fmt(latestSession?.averageLatency ?: 0.0)} ms"
            recs += GeneratedRecommendation(
                recommendationType = "HIGH_LATENCY",
                dedupKey = "rec_high_latency",
                title = "Check congestion and run diagnostics",
                description = "Background downloads, multiple active devices, or upstream congestion can raise latency. Run a full diagnostic test later to compare.",
                evidence = evidence,
                relatedAnomalyKey = latAnom?.key,
                timestampMillis = nowMillis
            )
        }

        // Repeated disconnections
        val dropPattern = patterns.firstOrNull { it.patternType == "REPEATED_DISCONNECTIONS" }
        val dropAnom = anomalies.firstOrNull { it.metricType == "Stability" }
        if (dropPattern != null || dropAnom != null) {
            recs += GeneratedRecommendation(
                recommendationType = "REPEATED_DISCONNECTIONS",
                dedupKey = "rec_disconnections",
                title = "Inspect router or carrier stability",
                description = "Repeated drops were recorded in local history. Restarting the router or checking Wi-Fi/mobile handoff placement may reduce interruptions.",
                evidence = dropPattern?.evidence ?: dropAnom?.explanation ?: "Multiple drops logged",
                relatedAnomalyKey = dropAnom?.key,
                timestampMillis = nowMillis
            )
        }

        // DNS failures
        val dnsPattern = patterns.firstOrNull { it.patternType == "DNS_FAILURE" }
        val dnsAnom = anomalies.firstOrNull { it.metricType == "DNS Latency" }
        val latestDnsFailed = latestSession?.dnsStatus?.contains("Fail", true) == true ||
            latestSession?.dnsStatus?.contains("Timeout", true) == true
        if (dnsPattern != null || dnsAnom != null || latestDnsFailed) {
            val evidence = dnsPattern?.evidence
                ?: dnsAnom?.explanation
                ?: "Latest diagnostic DNS status: ${latestSession?.dnsStatus ?: "Failed"}"
            recs += GeneratedRecommendation(
                recommendationType = "DNS_ISSUES",
                dedupKey = "rec_dns_compare",
                title = "Compare another DNS resolver",
                description = "Open the Diagnostics tab to compare system DNS against public resolvers (1.1.1.1, 8.8.8.8, or 9.9.9.9) to check if lookup delays are resolver-specific.",
                evidence = evidence,
                relatedAnomalyKey = dnsAnom?.key,
                timestampMillis = nowMillis
            )
        }

        // Wi-Fi connected without internet
        val noNetPattern = patterns.firstOrNull { it.patternType == "INTERNET_FAILURE" }
        val latestNoNet = latestSession?.internetStatus?.contains("without internet", true) == true
        if (noNetPattern != null || latestNoNet) {
            recs += GeneratedRecommendation(
                recommendationType = "CONNECTED_NO_INTERNET",
                dedupKey = "rec_no_internet",
                title = "Check router or upstream connection",
                description = "The device stayed connected to the local network without validated internet access. Check modem status, captive portal sign-in, or ISP outage info.",
                evidence = noNetPattern?.evidence ?: "Latest status: ${latestSession?.internetStatus}",
                timestampMillis = nowMillis
            )
        }

        // Poor cellular signal
        val cellSamples = recentSignals.mapNotNull { it.lteRsrp ?: it.nrSsRsrp }
        val weakCellCount = cellSamples.count { it <= -110 }
        if (cellSamples.size >= 3 && weakCellCount.toDouble() / cellSamples.size >= 0.6) {
            recs += GeneratedRecommendation(
                recommendationType = "POOR_CELLULAR",
                dedupKey = "rec_poor_cellular",
                title = "Try another location for mobile signal",
                description = "Indoor walls and basements can attenuate LTE/5G coverage. Testing near a window or comparing saved places can help locate better reception.",
                evidence = "$weakCellCount of ${cellSamples.size} cellular samples ≤ -110 dBm",
                timestampMillis = nowMillis
            )
        }

        // High jitter
        val jitPattern = patterns.firstOrNull { it.patternType == "JITTER_SPIKES" }
        val jitAnom = anomalies.firstOrNull { it.metricType == "Jitter" }
        if (jitPattern != null || jitAnom != null || (latestSession?.averageJitter ?: 0.0) >= 35.0) {
            recs += GeneratedRecommendation(
                recommendationType = "HIGH_JITTER",
                dedupKey = "rec_high_jitter",
                title = "Investigate connection consistency",
                description = "High jitter affects voice/video calls and real-time apps. Check Wi-Fi channel interference or pause large background transfers while testing.",
                evidence = jitAnom?.explanation ?: jitPattern?.evidence ?: "Latest jitter: ${fmt(latestSession?.averageJitter ?: 0.0)} ms",
                relatedAnomalyKey = jitAnom?.key,
                timestampMillis = nowMillis
            )
        }

        // Speed degradation
        val speedAnom = anomalies.firstOrNull { it.metricType == "Download" || it.metricType == "Upload" }
        if (speedAnom != null) {
            recs += GeneratedRecommendation(
                recommendationType = "SPEED_DROP",
                dedupKey = "rec_speed_drop",
                title = "Retest throughput later",
                description = "Recent speed dropped noticeably compared with your local baseline. Check active device traffic or compare Wi-Fi vs mobile data.",
                evidence = speedAnom.explanation,
                relatedAnomalyKey = speedAnom.key,
                timestampMillis = nowMillis
            )
        }

        return recs.distinctBy { it.dedupKey }
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)
}
