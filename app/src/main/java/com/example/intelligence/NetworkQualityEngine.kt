package com.example.intelligence

import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SignalDiagnosticEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.monitoring.NetworkEventTypes
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Module 1 — Explainable Local Network Quality Engine.
 *
 * Base weights (re-normalized strictly across measured dimensions only):
 *  - Latency: 25% — piecewise linear mapping: <=20ms -> 100, 50ms -> 85, 100ms -> 60, 200ms -> 30, >=350ms -> 0
 *  - Jitter: 20% — <=5ms -> 100, 15ms -> 85, 30ms -> 60, 60ms -> 25, >=100ms -> 0
 *  - Packet delivery reliability: 20% — 0% failure -> 100, 2% -> 80, 5% -> 55, 10% -> 25, >=20% -> 0
 *  - Connection stability: 20% — derived from observed interruption count per window hour/day (0 drops -> 100)
 *  - Throughput (Down/Up): 15% — combined 70% download / 30% upload normalized to practical reference bands
 *      (Download: 100 Mbps -> 100, 50 -> 85, 25 -> 65, 10 -> 40, 2 -> 15; Upload: 40 Mbps -> 100, 10 -> 65, 2 -> 25)
 *
 * Rules:
 *  - Missing measurements are NEVER treated as perfect (100) scores.
 *  - At least 2 measured dimensions are required to emit a numeric 0–100 score; otherwise returns INSUFFICIENT_DATA.
 *  - If repeated disconnections or severe jitter spikes occurred recently, classification is overridden to UNSTABLE.
 */
object NetworkQualityEngine {

    const val WEIGHT_LATENCY = 25
    const val WEIGHT_JIT = 20
    const val WEIGHT_RELIABILITY = 20
    const val WEIGHT_STABILITY = 20
    const val WEIGHT_THROUGHPUT = 15

    private val DROP_EVENT_TYPES = setOf(
        NetworkEventTypes.CONNECTION_LOST,
        NetworkEventTypes.INTERNET_UNAVAILABLE,
        "DISCONNECTED"
    )

    fun evaluate(
        networkTypeLabel: String,
        speedTests: List<SpeedTestEntity>,
        diagnosticSessions: List<DiagnosticSessionEntity>,
        diagnostics: List<SignalDiagnosticEntity>,
        events: List<NetworkEventEntity>,
        previousSpeedTests: List<SpeedTestEntity> = emptyList(),
        previousDiagnosticSessions: List<DiagnosticSessionEntity> = emptyList(),
        previousDiagnostics: List<SignalDiagnosticEntity> = emptyList(),
        previousEvents: List<NetworkEventEntity> = emptyList(),
        windowDays: Int = 7,
        nowMillis: Long = System.currentTimeMillis()
    ): NetworkQualityReport {
        val currentResult = computeWindowScore(
            speedTests = speedTests,
            diagnosticSessions = diagnosticSessions,
            diagnostics = diagnostics,
            events = events,
            windowDays = windowDays.coerceAtLeast(1)
        )

        val previousResult = if (
            previousSpeedTests.isNotEmpty() ||
            previousDiagnosticSessions.isNotEmpty() ||
            previousDiagnostics.isNotEmpty()
        ) {
            computeWindowScore(
                speedTests = previousSpeedTests,
                diagnosticSessions = previousDiagnosticSessions,
                diagnostics = previousDiagnostics,
                events = previousEvents,
                windowDays = windowDays.coerceAtLeast(1)
            )
        } else {
            null
        }

        val changeExplanation = buildChangeExplanation(currentResult, previousResult)

        val totalSamples = speedTests.size + diagnosticSessions.size + diagnostics.size
        val sufficiencyLabel = when {
            currentResult.score == null -> "Insufficient (${currentResult.availableCount}/5 dimensions measured)"
            currentResult.availableCount >= 4 && totalSamples >= 5 -> "High sufficiency ($totalSamples records)"
            currentResult.availableCount >= 3 -> "Moderate sufficiency ($totalSamples records)"
            else -> "Limited data ($totalSamples records, ${currentResult.availableCount}/5 dimensions)"
        }

        return NetworkQualityReport(
            score = currentResult.score,
            classification = currentResult.classification,
            networkTypeLabel = networkTypeLabel,
            dataSufficiencyLabel = sufficiencyLabel,
            sampleCount = totalSamples,
            dimensions = currentResult.dimensions,
            previousScore = previousResult?.score,
            scoreChangeExplanation = changeExplanation,
            instabilityNote = currentResult.instabilityNote,
            analyzedAtMillis = nowMillis
        )
    }

    private data class WindowScoreResult(
        val score: Int?,
        val classification: QualityClassification,
        val dimensions: List<QualityDimensionScore>,
        val availableCount: Int,
        val instabilityNote: String?
    )

    private fun computeWindowScore(
        speedTests: List<SpeedTestEntity>,
        diagnosticSessions: List<DiagnosticSessionEntity>,
        diagnostics: List<SignalDiagnosticEntity>,
        events: List<NetworkEventEntity>,
        windowDays: Int
    ): WindowScoreResult {
        // Prefer Phase 3 diagnostic sessions for latency/jitter/reliability to avoid double counting
        val latencyValues = buildList {
            diagnosticSessions.mapNotNullTo(this) { it.averageLatency?.takeIf { v -> v > 0.0 } }
            if (isEmpty()) {
                speedTests.mapNotNullTo(this) { it.pingMs?.takeIf { v -> v > 0.0 } }
                diagnostics.mapNotNullTo(this) { it.pingMs?.takeIf { v -> v > 0.0 } }
            }
        }
        val jitterValues = buildList {
            diagnosticSessions.mapNotNullTo(this) { it.averageJitter?.takeIf { v -> v >= 0.0 } }
            if (isEmpty()) {
                speedTests.mapNotNullTo(this) { it.jitterMs?.takeIf { v -> v >= 0.0 } }
                diagnostics.mapNotNullTo(this) { it.jitterMs?.takeIf { v -> v >= 0.0 } }
            }
        }
        val failureRates = buildList {
            diagnosticSessions.mapNotNullTo(this) { it.packetLossOrProbeFailureRate?.takeIf { v -> v in 0.0..100.0 } }
            if (isEmpty()) {
                diagnostics.mapNotNullTo(this) { it.packetLossPercentage?.takeIf { v -> v in 0.0..100.0 } }
            }
        }
        val downloadValues = speedTests
            .filter { it.testStatus.startsWith("COMPLETED", ignoreCase = true) }
            .mapNotNull { it.downloadAverageMbps?.takeIf { v -> v > 0.0 } }
        val uploadValues = speedTests
            .filter { it.testStatus.startsWith("COMPLETED", ignoreCase = true) }
            .mapNotNull { it.uploadAverageMbps?.takeIf { v -> v > 0.0 } }

        val dropCount = events.count { it.eventType in DROP_EVENT_TYPES }
        val hasStabilityEvidence = events.isNotEmpty() || diagnosticSessions.isNotEmpty()

        val avgLatency = latencyValues.takeIf { it.isNotEmpty() }?.average()
        val avgJitter = jitterValues.takeIf { it.isNotEmpty() }?.average()
        val avgFailureRate = failureRates.takeIf { it.isNotEmpty() }?.average()
        val avgDownload = downloadValues.takeIf { it.isNotEmpty() }?.average()
        val avgUpload = uploadValues.takeIf { it.isNotEmpty() }?.average()

        val latencySub = avgLatency?.let(::scoreLatency)
        val jitterSub = avgJitter?.let(::scoreJitter)
        val reliabilitySub = avgFailureRate?.let(::scoreReliability)
        val stabilitySub = if (hasStabilityEvidence) scoreStability(dropCount, windowDays) else null
        val throughputSub = if (avgDownload != null || avgUpload != null) {
            scoreThroughput(avgDownload, avgUpload)
        } else {
            null
        }

        val rawDimensions = listOf(
            RawDimension("latency", "Latency", WEIGHT_LATENCY, latencySub,
                avgLatency?.let { format1(it) + " ms" } ?: "Unavailable",
                latencyValues.size,
                "Piecewise: ≤20 ms = 100, 100 ms = 60, ≥350 ms = 0"
            ),
            RawDimension("jitter", "Jitter", WEIGHT_JIT, jitterSub,
                avgJitter?.let { format1(it) + " ms" } ?: "Unavailable",
                jitterValues.size,
                "Piecewise: ≤5 ms = 100, 30 ms = 60, ≥100 ms = 0"
            ),
            RawDimension("reliability", "Probe Reliability", WEIGHT_RELIABILITY, reliabilitySub,
                avgFailureRate?.let { format1(it) + "% fail" } ?: "Unavailable",
                failureRates.size,
                "0% failure = 100, 5% = 55, ≥20% = 0"
            ),
            RawDimension("stability", "Connection Stability", WEIGHT_STABILITY, stabilitySub,
                if (hasStabilityEvidence) "$dropCount drop(s) / ${windowDays}d" else "Unavailable",
                events.size,
                "Drops per day: 0 = 100, 1/day = 78, ≥5/day = 15"
            ),
            RawDimension("throughput", "Throughput (Down/Up)", WEIGHT_THROUGHPUT, throughputSub,
                buildThroughputLabel(avgDownload, avgUpload),
                downloadValues.size + uploadValues.size,
                "70% Download + 30% Upload (normalized to Mbps bands)"
            )
        )

        val availableWeightSum = rawDimensions.filter { it.score != null }.sumOf { it.baseWeight }
        val availableCount = rawDimensions.count { it.score != null }

        val finalDimensions = rawDimensions.map { dim ->
            val effWeight = if (dim.score != null && availableWeightSum > 0) {
                ((dim.baseWeight * 100.0) / availableWeightSum).roundToInt()
            } else {
                0
            }
            QualityDimensionScore(
                key = dim.key,
                label = dim.label,
                baseWeightPercent = dim.baseWeight,
                effectiveWeightPercent = effWeight,
                score = dim.score,
                measuredValueLabel = dim.labelValue,
                sampleCount = dim.sampleCount,
                formulaSummary = dim.formula,
                available = dim.score != null
            )
        }

        if (availableCount < 2 || availableWeightSum <= 0) {
            return WindowScoreResult(
                score = null,
                classification = QualityClassification.INSUFFICIENT_DATA,
                dimensions = finalDimensions,
                availableCount = availableCount,
                instabilityNote = null
            )
        }

        val weightedTotal = rawDimensions
            .filter { it.score != null }
            .sumOf { (it.score ?: 0.0) * (it.baseWeight.toDouble() / availableWeightSum.toDouble()) }
            .coerceIn(0.0, 100.0)
            .roundToInt()

        val dropsPerDay = dropCount.toDouble() / windowDays.coerceAtLeast(1).toDouble()
        val instabilityNote = when {
            dropsPerDay >= 3.0 && dropCount >= 4 ->
                "Frequent disconnections observed ($dropCount drops in ${windowDays}d)."
            (avgJitter ?: 0.0) >= 45.0 && jitterValues.size >= 2 ->
                "High latency variation (${format1(avgJitter ?: 0.0)} ms avg jitter)."
            (avgFailureRate ?: 0.0) >= 12.0 && failureRates.size >= 2 ->
                "Elevated probe failure rate (${format1(avgFailureRate ?: 0.0)}%)."
            else -> null
        }

        val classification = if (instabilityNote != null && weightedTotal < 85) {
            QualityClassification.UNSTABLE
        } else {
            when {
                weightedTotal >= 85 -> QualityClassification.EXCELLENT
                weightedTotal >= 70 -> QualityClassification.GOOD
                weightedTotal >= 50 -> QualityClassification.FAIR
                else -> QualityClassification.POOR
            }
        }

        return WindowScoreResult(
            score = weightedTotal,
            classification = classification,
            dimensions = finalDimensions,
            availableCount = availableCount,
            instabilityNote = instabilityNote
        )
    }

    private fun buildChangeExplanation(
        current: WindowScoreResult,
        previous: WindowScoreResult?
    ): String? {
        val curScore = current.score ?: return null
        val prevScore = previous?.score ?: return null
        val diff = curScore - prevScore
        if (diff == 0) return "Quality score is unchanged vs previous period ($curScore)."

        val drivers = current.dimensions.mapNotNull { curDim ->
            val prevDim = previous.dimensions.firstOrNull { it.key == curDim.key }
            val cs = curDim.score
            val ps = prevDim?.score
            if (cs != null && ps != null) {
                Pair(curDim.label, cs - ps)
            } else {
                null
            }
        }.sortedByDescending { kotlin.math.abs(it.second) }

        val topDriver = drivers.firstOrNull()?.takeIf { kotlin.math.abs(it.second) >= 5.0 }
        val direction = if (diff > 0) "improved (+$diff)" else "decreased ($diff)"
        return if (topDriver != null) {
            val driverSign = if (topDriver.second > 0) "+" else ""
            "Score $direction vs previous period, mainly driven by ${topDriver.first} (${driverSign}${topDriver.second.roundToInt()} pts)."
        } else {
            "Score $direction vs previous period ($prevScore → $curScore)."
        }
    }

    internal fun scoreLatency(ms: Double): Double = piecewiseLinear(
        ms,
        listOf(20.0 to 100.0, 50.0 to 85.0, 100.0 to 60.0, 200.0 to 30.0, 350.0 to 0.0)
    )

    internal fun scoreJitter(ms: Double): Double = piecewiseLinear(
        ms,
        listOf(5.0 to 100.0, 15.0 to 85.0, 30.0 to 60.0, 60.0 to 25.0, 100.0 to 0.0)
    )

    internal fun scoreReliability(failurePercent: Double): Double = piecewiseLinear(
        failurePercent,
        listOf(0.0 to 100.0, 2.0 to 80.0, 5.0 to 55.0, 10.0 to 25.0, 20.0 to 0.0)
    )

    internal fun scoreStability(dropCount: Int, windowDays: Int): Double {
        val dropsPerDay = dropCount.toDouble() / windowDays.coerceAtLeast(1).toDouble()
        return piecewiseLinear(
            dropsPerDay,
            listOf(0.0 to 100.0, 0.5 to 90.0, 1.0 to 78.0, 2.5 to 50.0, 5.0 to 15.0, 10.0 to 0.0)
        )
    }

    internal fun scoreThroughput(downloadMbps: Double?, uploadMbps: Double?): Double {
        val downScore = downloadMbps?.let {
            piecewiseLinear(it, listOf(0.5 to 5.0, 2.0 to 15.0, 10.0 to 40.0, 25.0 to 65.0, 50.0 to 85.0, 100.0 to 100.0))
        }
        val upScore = uploadMbps?.let {
            piecewiseLinear(it, listOf(0.2 to 5.0, 2.0 to 25.0, 10.0 to 65.0, 25.0 to 88.0, 40.0 to 100.0))
        }
        return when {
            downScore != null && upScore != null -> (downScore * 0.70) + (upScore * 0.30)
            downScore != null -> downScore
            upScore != null -> upScore
            else -> 0.0
        }
    }

    private fun piecewiseLinear(value: Double, anchors: List<Pair<Double, Double>>): Double {
        if (value <= anchors.first().first) return anchors.first().second
        if (value >= anchors.last().first) return anchors.last().second
        for (i in 0 until anchors.size - 1) {
            val (x0, y0) = anchors[i]
            val (x1, y1) = anchors[i + 1]
            if (value in x0..x1) {
                val t = if (x1 - x0 == 0.0) 0.0 else (value - x0) / (x1 - x0)
                return (y0 + t * (y1 - y0)).coerceIn(0.0, 100.0)
            }
        }
        return anchors.last().second
    }

    private fun buildThroughputLabel(down: Double?, up: Double?): String = when {
        down != null && up != null -> "${format1(down)} ↓ / ${format1(up)} ↑ Mbps"
        down != null -> "${format1(down)} ↓ Mbps"
        up != null -> "${format1(up)} ↑ Mbps"
        else -> "Unavailable"
    }

    private fun format1(v: Double): String = String.format(Locale.US, "%.1f", v)

    private data class RawDimension(
        val key: String,
        val label: String,
        val baseWeight: Int,
        val score: Double?,
        val labelValue: String,
        val sampleCount: Int,
        val formula: String
    )
}
