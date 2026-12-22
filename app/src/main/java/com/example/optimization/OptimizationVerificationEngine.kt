package com.example.optimization

import java.util.Locale
import kotlin.math.abs

/**
 * Pure before-and-after verification engine.
 *
 * Strict comparison rules:
 * - Compares only metrics present in BOTH baseline and post-action measurements.
 * - Flags network type changes (e.g., Wi-Fi -> Mobile) and classifies them INCONCLUSIVE
 *   instead of falsely claiming the optimization improved performance.
 * - Never fabricates missing deltas.
 */
object OptimizationVerificationEngine {

    fun compare(
        baseline: OptimizationMeasurementBaseline,
        after: OptimizationMeasurementBaseline
    ): OptimizationComparisonResult {
        val networkChanged = !baseline.networkType.equals(after.networkType, ignoreCase = true)
        val deltas = mutableListOf<MetricDeltaRow>()
        var improvedSignals = 0
        var worsenedSignals = 0

        // Internet validation restored/lost
        if (baseline.internetValidated != null && after.internetValidated != null) {
            val improved = when {
                !baseline.internetValidated && after.internetValidated -> true
                baseline.internetValidated && !after.internetValidated -> false
                else -> null
            }
            if (improved == true) improvedSignals += 2
            if (improved == false) worsenedSignals += 2
            deltas.add(
                MetricDeltaRow(
                    label = "Internet Validation",
                    beforeFormatted = if (baseline.internetValidated) "Validated" else "Unavailable",
                    afterFormatted = if (after.internetValidated) "Validated" else "Unavailable",
                    deltaLabel = when (improved) {
                        true -> "Restored"
                        false -> "Lost"
                        null -> "Unchanged"
                    },
                    improved = improved,
                    unit = ""
                )
            )
        }

        // Wi-Fi RSSI (higher dBm is better, meaningful delta >= 3 dB)
        if (!networkChanged && baseline.wifiRssiDbm != null && after.wifiRssiDbm != null) {
            val diff = after.wifiRssiDbm - baseline.wifiRssiDbm
            val improved = when {
                diff >= 3 -> true
                diff <= -3 -> false
                else -> null
            }
            if (improved == true) improvedSignals++
            if (improved == false) worsenedSignals++
            deltas.add(
                MetricDeltaRow(
                    label = "Wi-Fi RSSI",
                    beforeFormatted = "${baseline.wifiRssiDbm} dBm",
                    afterFormatted = "${after.wifiRssiDbm} dBm",
                    deltaLabel = signedInt(diff, "dB"),
                    improved = improved,
                    unit = "dBm"
                )
            )
        }

        // Cellular dBm (higher is better, meaningful delta >= 3 dB)
        if (!networkChanged && baseline.cellularDbm != null && after.cellularDbm != null) {
            val diff = after.cellularDbm - baseline.cellularDbm
            val improved = when {
                diff >= 3 -> true
                diff <= -3 -> false
                else -> null
            }
            if (improved == true) improvedSignals++
            if (improved == false) worsenedSignals++
            deltas.add(
                MetricDeltaRow(
                    label = "Cellular Signal",
                    beforeFormatted = "${baseline.cellularDbm} dBm",
                    afterFormatted = "${after.cellularDbm} dBm",
                    deltaLabel = signedInt(diff, "dB"),
                    improved = improved,
                    unit = "dBm"
                )
            )
        }

        // Download Mbps (higher is better, meaningful delta >= 2.0 Mbps or >= 15%)
        compareDouble(
            label = "Download Speed",
            before = baseline.downloadMbps,
            after = after.downloadMbps,
            unit = "Mbps",
            higherIsBetter = true,
            minAbsDelta = 2.0
        )?.let { (row, imp) ->
            deltas.add(row)
            if (imp == true) improvedSignals++
            if (imp == false) worsenedSignals++
        }

        // Upload Mbps
        compareDouble(
            label = "Upload Speed",
            before = baseline.uploadMbps,
            after = after.uploadMbps,
            unit = "Mbps",
            higherIsBetter = true,
            minAbsDelta = 1.5
        )?.let { (row, imp) ->
            deltas.add(row)
            if (imp == true) improvedSignals++
            if (imp == false) worsenedSignals++
        }

        // Latency ms (lower is better)
        compareDouble(
            label = "Latency",
            before = baseline.latencyMs,
            after = after.latencyMs,
            unit = "ms",
            higherIsBetter = false,
            minAbsDelta = 5.0
        )?.let { (row, imp) ->
            deltas.add(row)
            if (imp == true) improvedSignals++
            if (imp == false) worsenedSignals++
        }

        // Jitter ms (lower is better)
        compareDouble(
            label = "Jitter",
            before = baseline.jitterMs,
            after = after.jitterMs,
            unit = "ms",
            higherIsBetter = false,
            minAbsDelta = 3.0
        )?.let { (row, imp) ->
            deltas.add(row)
            if (imp == true) improvedSignals++
            if (imp == false) worsenedSignals++
        }

        // Probe failure rate % (lower is better)
        compareDouble(
            label = "Probe Failure Rate",
            before = baseline.probeFailureRate,
            after = after.probeFailureRate,
            unit = "%",
            higherIsBetter = false,
            minAbsDelta = 2.0
        )?.let { (row, imp) ->
            deltas.add(row)
            if (imp == true) improvedSignals++
            if (imp == false) worsenedSignals++
        }

        // DNS response time ms (lower is better)
        compareDouble(
            label = "DNS Response",
            before = baseline.dnsResponseMs,
            after = after.dnsResponseMs,
            unit = "ms",
            higherIsBetter = false,
            minAbsDelta = 8.0
        )?.let { (row, imp) ->
            deltas.add(row)
            if (imp == true) improvedSignals++
            if (imp == false) worsenedSignals++
        }

        val outcome = when {
            networkChanged -> OptimizationOutcome.INCONCLUSIVE
            deltas.isEmpty() -> OptimizationOutcome.INCONCLUSIVE
            improvedSignals > worsenedSignals -> OptimizationOutcome.IMPROVED
            worsenedSignals > improvedSignals -> OptimizationOutcome.DECREASED
            else -> OptimizationOutcome.NO_SIGNIFICANT_CHANGE
        }

        val summary = when {
            networkChanged ->
                "Network changed from ${baseline.networkType} to ${after.networkType} between measurements, so results are marked Inconclusive."
            outcome == OptimizationOutcome.IMPROVED ->
                "Measured $improvedSignals improved metric(s) on ${after.networkType}. Changes reflect actual before/after checks."
            outcome == OptimizationOutcome.DECREASED ->
                "Measured $worsenedSignals degraded metric(s) on ${after.networkType}. Consider reverting manual changes or trying another step."
            outcome == OptimizationOutcome.NO_SIGNIFICANT_CHANGE ->
                "No significant measurable difference detected across ${deltas.size} comparable metric(s) on ${after.networkType}."
            else ->
                "Not enough comparable before-and-after metrics were available to classify this optimization attempt."
        }

        return OptimizationComparisonResult(
            outcome = outcome,
            networkChanged = networkChanged,
            baselineNetworkType = baseline.networkType,
            afterNetworkType = after.networkType,
            deltas = deltas,
            summary = summary,
            comparableMetricCount = deltas.size,
            baseline = baseline,
            after = after
        )
    }

    private fun compareDouble(
        label: String,
        before: Double?,
        after: Double?,
        unit: String,
        higherIsBetter: Boolean,
        minAbsDelta: Double
    ): Pair<MetricDeltaRow, Boolean?>? {
        if (before == null || after == null || !before.isFinite() || !after.isFinite()) return null
        val diff = after - before
        val meaningful = abs(diff) >= minAbsDelta
        val improved: Boolean? = if (!meaningful) {
            null
        } else if (higherIsBetter) {
            diff > 0
        } else {
            diff < 0
        }
        val row = MetricDeltaRow(
            label = label,
            beforeFormatted = String.format(Locale.US, "%.1f %s", before, unit),
            afterFormatted = String.format(Locale.US, "%.1f %s", after, unit),
            deltaLabel = String.format(Locale.US, "%+.1f %s", diff, unit),
            improved = improved,
            unit = unit
        )
        return row to improved
    }

    private fun signedInt(diff: Int, unit: String): String =
        if (diff > 0) "+$diff $unit" else "$diff $unit"
}
