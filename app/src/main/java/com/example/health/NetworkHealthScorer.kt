package com.example.health

import com.example.data.telemetry.CellularRadioState
import com.example.data.telemetry.NetworkSnapshot
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure, API-key-free weighted health scorer (0–100).
 *
 * Strictly distinguishes unavailable measurements (excluded from denominator)
 * from failed measurements (explicitly scored low).
 */
object NetworkHealthScorer {

    fun evaluate(
        snapshot: NetworkSnapshot,
        inputs: HealthEvaluationInputs
    ): HealthScoreResult {
        val dimensions = mutableListOf<HealthDimensionScore>()
        val hasNetwork = snapshot.isOnline || snapshot.wifiConnected ||
            snapshot.transport.name == "CELLULAR" || snapshot.transport.name == "ETHERNET"

        // 1. Internet connectivity & captive portal (weight 0.25)
        val internetScore: Int
        val internetValue: String
        val internetNote: String
        when {
            !hasNetwork -> {
                internetScore = 0
                internetValue = "Disconnected"
                internetNote = "No active network transport is connected."
            }
            snapshot.isCaptivePortal -> {
                internetScore = 25
                internetValue = "Captive portal"
                internetNote = "Network requires sign-in or acceptance before internet traffic flows."
            }
            snapshot.isValidated -> {
                internetScore = 100
                internetValue = "Validated"
                internetNote = "Android confirmed upstream internet reachability."
            }
            snapshot.isOnline -> {
                internetScore = 45
                internetValue = "Unverified"
                internetNote = "Connected to a network, but internet validation has not succeeded."
            }
            else -> {
                internetScore = 15
                internetValue = "No internet"
                internetNote = "Transport is up without internet routing capability."
            }
        }
        dimensions += HealthDimensionScore(
            id = "connectivity",
            label = "Internet Connectivity",
            weight = 0.25,
            score = internetScore,
            measuredValue = internetValue,
            isAvailable = true,
            note = internetNote
        )

        // Short-circuit offline state cleanly to 0 / No Connection while keeping dimension visibility.
        if (!hasNetwork) {
            return HealthScoreResult(
                overallScore = 0,
                status = HealthStatus.NO_CONNECTION,
                dimensions = dimensions + unavailablePlaceholderDimensions(),
                evaluatedDimensions = 1,
                unavailableDimensions = 6,
                summary = "No active network connection detected. Enable Wi-Fi or mobile data to evaluate full health."
            )
        }

        // 2. Signal strength (weight 0.15)
        val signalDim = evaluateSignal(snapshot)
        dimensions += signalDim

        // 3. Connection stability (weight 0.15)
        val stabilityScore = inputs.stabilityPercent?.let { pct ->
            val interruptionPenalty = (inputs.interruptionCount * 6).coerceAtMost(30)
            (pct.roundToInt() - interruptionPenalty).coerceIn(0, 100)
        }
        dimensions += HealthDimensionScore(
            id = "stability",
            label = "Connection Stability",
            weight = 0.15,
            score = stabilityScore,
            measuredValue = inputs.stabilityPercent?.let {
                "${String.format(Locale.US, "%.0f", it)}% • ${inputs.interruptionCount} drops"
            } ?: "Unavailable",
            isAvailable = stabilityScore != null,
            note = if (stabilityScore != null) {
                "Calculated from local connectivity events and interruptions."
            } else {
                "Not enough recent monitoring history to score stability."
            }
        )

        // 4. Latency (weight 0.15)
        val latencyScore = when {
            inputs.latencyMs != null -> scoreLatency(inputs.latencyMs)
            inputs.latencyProbeFailed -> 10
            else -> null
        }
        dimensions += HealthDimensionScore(
            id = "latency",
            label = "Network Latency",
            weight = 0.15,
            score = latencyScore,
            measuredValue = when {
                inputs.latencyMs != null -> "${String.format(Locale.US, "%.0f", inputs.latencyMs)} ms"
                inputs.latencyProbeFailed -> "Probe failed"
                else -> "Not measured"
            },
            isAvailable = latencyScore != null,
            note = when {
                inputs.latencyMs != null -> "Measured round-trip response time from local probes."
                inputs.latencyProbeFailed -> "Active probe failed to receive a response."
                else -> "Run Diagnose Network to measure live latency."
            }
        )

        // 5. Packet loss / probe reliability (weight 0.10)
        val lossScore = inputs.packetLossPercent?.let { loss ->
            when {
                loss <= 0.0 -> 100
                loss <= 2.0 -> 85
                loss <= 5.0 -> 65
                loss <= 15.0 -> 40
                loss <= 35.0 -> 20
                else -> 5
            }
        }
        dimensions += HealthDimensionScore(
            id = "packet_loss",
            label = "Probe Reliability",
            weight = 0.10,
            score = lossScore,
            measuredValue = inputs.packetLossPercent?.let {
                "${String.format(Locale.US, "%.0f", it)}% loss"
            } ?: "Not measured",
            isAvailable = lossScore != null,
            note = if (lossScore != null) {
                "Share of failed probes during active connectivity check."
            } else {
                "Requires a multi-probe latency check."
            }
        )

        // 6. DNS resolution (weight 0.10)
        val dnsScore = when {
            inputs.dnsResolved == true -> when {
                inputs.dnsMs == null -> 90
                inputs.dnsMs <= 50L -> 100
                inputs.dnsMs <= 120L -> 85
                inputs.dnsMs <= 250L -> 65
                inputs.dnsMs <= 500L -> 45
                else -> 30
            }
            inputs.dnsResolved == false || inputs.dnsProbeFailed -> 10
            else -> null
        }
        dimensions += HealthDimensionScore(
            id = "dns",
            label = "DNS Resolution",
            weight = 0.10,
            score = dnsScore,
            measuredValue = when {
                inputs.dnsResolved == true && inputs.dnsMs != null -> "${inputs.dnsMs} ms"
                inputs.dnsResolved == true -> "Resolved"
                inputs.dnsResolved == false || inputs.dnsProbeFailed -> "Failed"
                else -> "Not measured"
            },
            isAvailable = dnsScore != null,
            note = when {
                inputs.dnsResolved == true -> "System DNS resolved domain successfully."
                inputs.dnsResolved == false || inputs.dnsProbeFailed -> "Domain lookup failed on the active network."
                else -> "Run Diagnose Network to verify DNS resolution."
            }
        )

        // 7. Download / Upload performance (weight 0.10)
        val throughputScore = evaluateThroughput(inputs.downloadMbps, inputs.uploadMbps)
        dimensions += HealthDimensionScore(
            id = "throughput",
            label = "DL / UL Performance",
            weight = 0.10,
            score = throughputScore,
            measuredValue = when {
                inputs.downloadMbps != null && inputs.uploadMbps != null ->
                    "${formatMbps(inputs.downloadMbps)} ↓ / ${formatMbps(inputs.uploadMbps)} ↑"
                inputs.downloadMbps != null -> "${formatMbps(inputs.downloadMbps)} ↓"
                inputs.uploadMbps != null -> "${formatMbps(inputs.uploadMbps)} ↑"
                else -> "No recent speed test"
            },
            isAvailable = throughputScore != null,
            note = if (throughputScore != null) {
                "Derived from your most recent completed speed test."
            } else {
                "Excluded from score until a speed test has been recorded."
            }
        )

        val available = dimensions.filter { it.isAvailable && it.score != null }
        val totalWeight = available.sumOf { it.weight }.takeIf { it > 0.0 } ?: 1.0
        val weightedScore = (available.sumOf { (it.score ?: 0) * it.weight } / totalWeight)
            .roundToInt()
            .coerceIn(1, 100)

        // Cap score fairly if internet isn't validated or captive portal is active.
        val finalScore = when {
            snapshot.isCaptivePortal -> weightedScore.coerceAtMost(45)
            !snapshot.isValidated -> weightedScore.coerceAtMost(58)
            else -> weightedScore
        }

        val status = HealthStatus.fromScore(finalScore, hasActiveNetwork = true)
        val evaluatedCount = available.size
        val unavailableCount = dimensions.size - evaluatedCount
        val summary = buildString {
            append("Overall health is ${status.label} ($finalScore/100) based on $evaluatedCount measured signal")
            if (evaluatedCount != 1) append("s")
            append(".")
            if (unavailableCount > 0) {
                append(" $unavailableCount unavailable metric")
                if (unavailableCount != 1) append("s were") else append(" was")
                append(" excluded rather than counted as failed.")
            }
        }

        return HealthScoreResult(
            overallScore = finalScore,
            status = status,
            dimensions = dimensions,
            evaluatedDimensions = evaluatedCount,
            unavailableDimensions = unavailableCount,
            summary = summary
        )
    }

    private fun evaluateSignal(snapshot: NetworkSnapshot): HealthDimensionScore {
        return when {
            snapshot.wifiConnected -> {
                val rssi = snapshot.wifiRssiDbm
                val score = rssi?.let { scoreWifiRssi(it) }
                HealthDimensionScore(
                    id = "signal",
                    label = "Signal Strength",
                    weight = 0.15,
                    score = score,
                    measuredValue = rssi?.let { "$it dBm (Wi-Fi)" } ?: "Unavailable",
                    isAvailable = score != null,
                    note = if (rssi != null) {
                        "Active Wi-Fi RSSI measured by Android."
                    } else {
                        "Wi-Fi RSSI is not exposed by this device/permission state."
                    }
                )
            }
            snapshot.transport.name == "CELLULAR" -> {
                val rsrp = snapshot.nrSsRsrpDbm ?: snapshot.lteRsrpDbm
                val score = when {
                    rsrp != null -> scoreRsrp(rsrp)
                    snapshot.cellularLevel != null -> (snapshot.cellularLevel.coerceIn(0, 4) * 25)
                    snapshot.cellularState == CellularRadioState.NO_SIM ||
                        snapshot.cellularState == CellularRadioState.NO_TELEPHONY_HARDWARE ||
                        snapshot.cellularState == CellularRadioState.PERMISSION_DENIED -> null
                    else -> null
                }
                val label = when {
                    snapshot.nrSsRsrpDbm != null -> "${snapshot.nrSsRsrpDbm} dBm (5G NR)"
                    snapshot.lteRsrpDbm != null -> "${snapshot.lteRsrpDbm} dBm (LTE)"
                    snapshot.cellularLevel != null -> "Level ${snapshot.cellularLevel}/4"
                    else -> snapshot.cellularState.label
                }
                HealthDimensionScore(
                    id = "signal",
                    label = "Signal Strength",
                    weight = 0.15,
                    score = score,
                    measuredValue = label,
                    isAvailable = score != null,
                    note = if (score != null) {
                        "Active cellular reception reported by Android TelephonyManager."
                    } else {
                        snapshot.cellularState.explanation
                    }
                )
            }
            snapshot.transport.name == "ETHERNET" -> {
                HealthDimensionScore(
                    id = "signal",
                    label = "Signal Strength",
                    weight = 0.15,
                    score = 100,
                    measuredValue = "Wired link",
                    isAvailable = true,
                    note = "Ethernet does not suffer wireless signal attenuation."
                )
            }
            else -> {
                HealthDimensionScore(
                    id = "signal",
                    label = "Signal Strength",
                    weight = 0.15,
                    score = null,
                    measuredValue = "Unavailable",
                    isAvailable = false,
                    note = "No wireless signal reading available for the active transport."
                )
            }
        }
    }

    private fun evaluateThroughput(downloadMbps: Double?, uploadMbps: Double?): Int? {
        if (downloadMbps == null && uploadMbps == null) return null
        val dlScore = downloadMbps?.let {
            when {
                it >= 100.0 -> 100
                it >= 50.0 -> 90
                it >= 25.0 -> 78
                it >= 10.0 -> 60
                it >= 5.0 -> 42
                it >= 2.0 -> 25
                else -> 12
            }
        }
        val ulScore = uploadMbps?.let {
            when {
                it >= 30.0 -> 100
                it >= 15.0 -> 88
                it >= 8.0 -> 75
                it >= 3.0 -> 58
                it >= 1.5 -> 40
                else -> 18
            }
        }
        return when {
            dlScore != null && ulScore != null -> (dlScore * 0.7 + ulScore * 0.3).roundToInt()
            dlScore != null -> dlScore
            else -> ulScore
        }
    }

    private fun scoreWifiRssi(rssiDbm: Int): Int = when {
        rssiDbm >= -50 -> 100
        rssiDbm >= -60 -> 88
        rssiDbm >= -67 -> 76
        rssiDbm >= -72 -> 60
        rssiDbm >= -80 -> 40
        rssiDbm >= -88 -> 22
        else -> 10
    }

    private fun scoreRsrp(rsrpDbm: Int): Int = when {
        rsrpDbm >= -80 -> 100
        rsrpDbm >= -90 -> 85
        rsrpDbm >= -100 -> 68
        rsrpDbm >= -110 -> 44
        rsrpDbm >= -118 -> 24
        else -> 10
    }

    private fun scoreLatency(ms: Double): Int = when {
        ms <= 25.0 -> 100
        ms <= 50.0 -> 88
        ms <= 90.0 -> 72
        ms <= 140.0 -> 52
        ms <= 220.0 -> 32
        else -> 14
    }

    private fun formatMbps(mbps: Double): String = "${String.format(Locale.US, "%.1f", mbps)} Mbps"

    private fun unavailablePlaceholderDimensions(): List<HealthDimensionScore> = listOf(
        HealthDimensionScore("signal", "Signal Strength", 0.15, null, "Unavailable", false, "No active connection."),
        HealthDimensionScore("stability", "Connection Stability", 0.15, null, "Unavailable", false, "No active connection."),
        HealthDimensionScore("latency", "Network Latency", 0.15, null, "Unavailable", false, "No active connection."),
        HealthDimensionScore("packet_loss", "Probe Reliability", 0.10, null, "Unavailable", false, "No active connection."),
        HealthDimensionScore("dns", "DNS Resolution", 0.10, null, "Unavailable", false, "No active connection."),
        HealthDimensionScore("throughput", "DL / UL Performance", 0.10, null, "Unavailable", false, "No active connection.")
    )
}
