package com.example.monitoring.common

import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalQuality
import com.example.monitoring.cellular.CellularGeneration

/**
 * Severity bucket for rule-based signal intelligence findings.
 */
enum class InsightSeverity {
    GOOD,
    WARNING,
    CRITICAL,
    INFO
}

/**
 * A single deterministic, measurement-backed signal interpretation with an optional
 * practical user recommendation. Never fabricates data or uses AI/LLM.
 */
data class SignalInsight(
    val title: String,
    val recommendation: String?,
    val severity: InsightSeverity
)

/**
 * Pure, unit-aware classification helpers and rule-based signal quality intelligence.
 * Strictly separates thresholds by metric type and unit (RSSI vs RSRP vs RSRQ vs SINR).
 */
object SignalIntelligence {

    /**
     * Wi-Fi RSSI (dBm):
     * >= -50 Excellent | -51..-60 Good | -61..-70 Fair | -71..-80 Weak | < -80 Very Weak (Poor)
     */
    fun classifyWifiRssi(rssiDbm: Int?): SignalQuality = when {
        rssiDbm == null -> SignalQuality.UNAVAILABLE
        rssiDbm >= -50 -> SignalQuality.EXCELLENT
        rssiDbm >= -60 -> SignalQuality.GOOD
        rssiDbm >= -70 -> SignalQuality.FAIR
        rssiDbm >= -80 -> SignalQuality.WEAK
        else -> SignalQuality.POOR
    }

    /**
     * Human-readable Wi-Fi label mapping POOR -> "Very Weak" to match Phase 2 terminology.
     */
    fun wifiRssiLabel(rssiDbm: Int?): String = when (classifyWifiRssi(rssiDbm)) {
        SignalQuality.EXCELLENT -> "Excellent"
        SignalQuality.GOOD -> "Good"
        SignalQuality.FAIR -> "Fair"
        SignalQuality.WEAK -> "Weak"
        SignalQuality.POOR -> "Very Weak"
        SignalQuality.UNAVAILABLE -> "Unavailable"
    }

    /**
     * LTE RSRP / 5G NR SS-RSRP (dBm):
     * >= -80 Excellent | -81..-90 Good | -91..-100 Fair | -101..-110 Weak | < -110 Poor
     */
    fun classifyRsrp(rsrpDbm: Int?): SignalQuality = when {
        rsrpDbm == null -> SignalQuality.UNAVAILABLE
        rsrpDbm >= -80 -> SignalQuality.EXCELLENT
        rsrpDbm >= -90 -> SignalQuality.GOOD
        rsrpDbm >= -100 -> SignalQuality.FAIR
        rsrpDbm >= -110 -> SignalQuality.WEAK
        else -> SignalQuality.POOR
    }

    /**
     * LTE RSRQ / 5G NR SS-RSRQ (dB):
     * >= -10 Excellent | -11..-15 Good | -16..-20 Fair | < -20 Poor
     */
    fun classifyRsrq(rsrqDb: Int?): SignalQuality = when {
        rsrqDb == null -> SignalQuality.UNAVAILABLE
        rsrqDb >= -10 -> SignalQuality.EXCELLENT
        rsrqDb >= -15 -> SignalQuality.GOOD
        rsrqDb >= -20 -> SignalQuality.FAIR
        else -> SignalQuality.POOR
    }

    /**
     * LTE RSSNR / 5G NR SS-SINR (dB):
     * >= 20 Excellent | 13..19 Good | 0..12 Fair | < 0 Poor
     */
    fun classifySinr(sinrDb: Int?): SignalQuality = when {
        sinrDb == null -> SignalQuality.UNAVAILABLE
        sinrDb >= 20 -> SignalQuality.EXCELLENT
        sinrDb >= 13 -> SignalQuality.GOOD
        sinrDb >= 0 -> SignalQuality.FAIR
        else -> SignalQuality.POOR
    }

    /**
     * 2G GSM RSSI / 3G WCDMA RSCP (dBm):
     * >= -70 Excellent | -71..-85 Good | -86..-100 Fair | -101..-110 Weak | < -110 Poor
     */
    fun classifyLegacyCellularDbm(dbm: Int?): SignalQuality = when {
        dbm == null -> SignalQuality.UNAVAILABLE
        dbm >= -70 -> SignalQuality.EXCELLENT
        dbm >= -85 -> SignalQuality.GOOD
        dbm >= -100 -> SignalQuality.FAIR
        dbm >= -110 -> SignalQuality.WEAK
        else -> SignalQuality.POOR
    }

    /**
     * Generates concise rule-based insights strictly from actual Wi-Fi measurements.
     */
    fun analyzeWifi(snapshot: NetworkSnapshot): List<SignalInsight> {
        if (!snapshot.wifiConnected) {
            return listOf(
                SignalInsight(
                    title = "Wi-Fi is disconnected.",
                    recommendation = "Connect to a Wi-Fi network to analyze RSSI, band, and channel.",
                    severity = InsightSeverity.INFO
                )
            )
        }
        val insights = mutableListOf<SignalInsight>()
        val rssi = snapshot.wifiRssiDbm
        when (classifyWifiRssi(rssi)) {
            SignalQuality.EXCELLENT, SignalQuality.GOOD -> insights.add(
                SignalInsight(
                    title = "Wi-Fi signal is strong ($rssi dBm).",
                    recommendation = if (snapshot.wifiBand == "2.4 GHz") {
                        "Try 5 GHz or 6 GHz if supported for higher throughput."
                    } else {
                        "Current placement provides a solid radio link."
                    },
                    severity = InsightSeverity.GOOD
                )
            )
            SignalQuality.FAIR -> insights.add(
                SignalInsight(
                    title = "Wi-Fi signal is fair ($rssi dBm).",
                    recommendation = "Move closer to the router or avoid thick walls if speeds dip.",
                    severity = InsightSeverity.WARNING
                )
            )
            SignalQuality.WEAK, SignalQuality.POOR -> insights.add(
                SignalInsight(
                    title = "Wi-Fi signal is weak ($rssi dBm).",
                    recommendation = "Move closer to the router, check router placement, or try another Wi-Fi band.",
                    severity = InsightSeverity.CRITICAL
                )
            )
            SignalQuality.UNAVAILABLE -> insights.add(
                SignalInsight(
                    title = "Wi-Fi RSSI unavailable.",
                    recommendation = "Refresh telemetry or grant required permissions to read signal strength.",
                    severity = InsightSeverity.INFO
                )
            )
        }

        if (snapshot.wifiConnected && !snapshot.isValidated) {
            insights.add(
                SignalInsight(
                    title = "Connected to Wi-Fi without verified internet.",
                    recommendation = "Check router uplink or sign-in portal; strong RSSI does not guarantee internet access.",
                    severity = InsightSeverity.WARNING
                )
            )
        }

        return insights
    }

    /**
     * Generates concise rule-based insights strictly from actual cellular measurements.
     */
    fun analyzeCellular(snapshot: NetworkSnapshot): List<SignalInsight> {
        if (snapshot.isAirplaneModeOn) {
            return listOf(
                SignalInsight(
                    title = "Airplane mode is enabled.",
                    recommendation = "Disable Airplane mode to resume cellular measurements.",
                    severity = InsightSeverity.INFO
                )
            )
        }
        val insights = mutableListOf<SignalInsight>()
        val gen = snapshot.cellularGeneration

        if (snapshot.nrSsRsrpDbm != null) {
            when (classifyRsrp(snapshot.nrSsRsrpDbm)) {
                SignalQuality.EXCELLENT, SignalQuality.GOOD -> insights.add(
                    SignalInsight(
                        title = "5G NR coverage is strong (${snapshot.nrSsRsrpDbm} dBm).",
                        recommendation = null,
                        severity = InsightSeverity.GOOD
                    )
                )
                SignalQuality.FAIR -> insights.add(
                    SignalInsight(
                        title = "5G NR coverage is moderate (${snapshot.nrSsRsrpDbm} dBm).",
                        recommendation = "Recheck signal near a window or open area if needed.",
                        severity = InsightSeverity.WARNING
                    )
                )
                SignalQuality.WEAK, SignalQuality.POOR -> insights.add(
                    SignalInsight(
                        title = "5G NR coverage is weak (${snapshot.nrSsRsrpDbm} dBm).",
                        recommendation = "Move to an area with better mobile coverage and recheck.",
                        severity = InsightSeverity.CRITICAL
                    )
                )
                SignalQuality.UNAVAILABLE -> Unit
            }
        }

        if (snapshot.lteRsrpDbm != null) {
            when (classifyRsrp(snapshot.lteRsrpDbm)) {
                SignalQuality.EXCELLENT, SignalQuality.GOOD -> insights.add(
                    SignalInsight(
                        title = "LTE coverage is strong (${snapshot.lteRsrpDbm} dBm).",
                        recommendation = null,
                        severity = InsightSeverity.GOOD
                    )
                )
                SignalQuality.FAIR -> insights.add(
                    SignalInsight(
                        title = "LTE coverage is fair (${snapshot.lteRsrpDbm} dBm).",
                        recommendation = "Moving closer to a window may improve signal.",
                        severity = InsightSeverity.WARNING
                    )
                )
                SignalQuality.WEAK, SignalQuality.POOR -> insights.add(
                    SignalInsight(
                        title = "LTE coverage is weak (${snapshot.lteRsrpDbm} dBm).",
                        recommendation = "Move to an area with better mobile coverage and recheck.",
                        severity = InsightSeverity.CRITICAL
                    )
                )
                SignalQuality.UNAVAILABLE -> Unit
            }
        }

        if (snapshot.lteRsrqDb != null) {
            val q = classifyRsrq(snapshot.lteRsrqDb)
            if (q == SignalQuality.POOR || q == SignalQuality.FAIR) {
                insights.add(
                    SignalInsight(
                        title = "LTE signal quality is low (${snapshot.lteRsrqDb} dB RSRQ).",
                        recommendation = "Low RSRQ often indicates cell congestion or interference.",
                        severity = if (q == SignalQuality.POOR) InsightSeverity.CRITICAL else InsightSeverity.WARNING
                    )
                )
            }
        }

        val sinr = snapshot.nrSsSinrDb ?: snapshot.lteRssnrDb
        if (sinr != null && classifySinr(sinr) == SignalQuality.POOR) {
            val label = if (snapshot.nrSsSinrDb != null) "5G NR SS-SINR" else "LTE RSSNR"
            insights.add(
                SignalInsight(
                    title = "$label shows high interference ($sinr dB).",
                    recommendation = "Move away from obstructions or recheck signal after moving.",
                    severity = InsightSeverity.WARNING
                )
            )
        }

        if (gen == CellularGeneration.GEN_2G || gen == CellularGeneration.GEN_3G) {
            val dbm = snapshot.wcdmaDbm ?: snapshot.gsmDbm
            if (dbm != null) {
                val q = classifyLegacyCellularDbm(dbm)
                val sev = when (q) {
                    SignalQuality.EXCELLENT, SignalQuality.GOOD -> InsightSeverity.GOOD
                    SignalQuality.FAIR -> InsightSeverity.WARNING
                    else -> InsightSeverity.CRITICAL
                }
                insights.add(
                    SignalInsight(
                        title = "${gen.label} signal is ${q.label.lowercase()} ($dbm dBm).",
                        recommendation = if (sev == InsightSeverity.CRITICAL) "Move to an area with better mobile coverage." else null,
                        severity = sev
                    )
                )
            }
        }

        if (insights.isEmpty()) {
            insights.add(
                SignalInsight(
                    title = "Metric unavailable.",
                    recommendation = "Grant Phone/Location permission or check whether your modem exposes cell metrics.",
                    severity = InsightSeverity.INFO
                )
            )
        }
        return insights
    }
}
