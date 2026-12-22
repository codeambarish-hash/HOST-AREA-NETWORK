package com.example.monitoring.common

import kotlin.math.sqrt

/**
 * Aggregated signal statistics computed strictly from real measured dBm samples.
 */
data class SignalHistoryStats(
    val currentDbm: Int? = null,
    val bestDbm: Int? = null,
    val weakestDbm: Int? = null,
    val averageDbm: Double? = null,
    val fluctuationRangeDb: Int? = null,
    val fluctuationStdDevDb: Double? = null,
    val sampleCount: Int = 0
) {
    val hasData: Boolean get() = sampleCount > 0 && bestDbm != null && weakestDbm != null
}

/**
 * Computes honest signal statistics (no fabricated values when list is empty).
 */
object SignalHistoryStatsCalculator {

    fun calculate(samples: List<Int>): SignalHistoryStats {
        if (samples.isEmpty()) return SignalHistoryStats()
        val current = samples.last()
        val best = samples.max() // Least negative dBm is strongest
        val weakest = samples.min() // Most negative dBm is weakest
        val avg = samples.average()
        val range = best - weakest
        val variance = if (samples.size >= 2) {
            samples.sumOf { (it - avg) * (it - avg) } / samples.size.toDouble()
        } else 0.0
        val stdDev = sqrt(variance)
        return SignalHistoryStats(
            currentDbm = current,
            bestDbm = best,
            weakestDbm = weakest,
            averageDbm = avg,
            fluctuationRangeDb = range,
            fluctuationStdDevDb = stdDev,
            sampleCount = samples.size
        )
    }
}
