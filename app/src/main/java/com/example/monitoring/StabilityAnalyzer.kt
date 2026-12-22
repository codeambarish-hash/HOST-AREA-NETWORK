package com.example.monitoring

import kotlin.math.roundToInt

/**
 * Pure stability analyzer evaluating connection reliability strictly from observed
 * session durations and real recorded interruption events.
 *
 * Strictly separate from speed/latency/jitter/packet-loss performance metrics.
 * Returns [LiveStabilityStatus.INSUFFICIENT_DATA] and a null score whenever fewer than
 * [MIN_OBSERVATION_MS] milliseconds have been observed so missing data is never treated
 * as a 100% score.
 */
object StabilityAnalyzer {

    const val MIN_OBSERVATION_MS = 60_000L

    /**
     * Evaluates stability metrics from uptime counters and real recorded interruption events.
     *
     * Documented score formula (only emitted when total observed >= 60s):
     *   uptimeRatio = connectedDurationMs / totalDurationMs
     *   baseScore   = uptimeRatio * 100.0
     *   penalty     = (interruptionCount * 8.0) + (internetChangeCount * 4.0)
     *   score       = clamp(round(baseScore - penalty), 0, 100)
     */
    fun analyze(
        uptime: UptimeSnapshot,
        events: List<DetectedNetworkEvent>
    ): StabilityMetrics {
        val totalMs = (uptime.totalConnectedDurationMs + uptime.totalDisconnectedDurationMs).coerceAtLeast(0L)

        val dropEvents = events.filter { it.eventType == NetworkEventTypes.CONNECTION_LOST }
        val restoreDurations = events
            .filter {
                (it.eventType == NetworkEventTypes.CONNECTION_RESTORED ||
                    it.eventType == NetworkEventTypes.INTERNET_RESTORED) &&
                    it.durationMillis != null && it.durationMillis >= 0L
            }
            .mapNotNull { it.durationMillis }
        val internetChanges = events.count {
            it.eventType == NetworkEventTypes.INTERNET_UNAVAILABLE ||
                it.eventType == NetworkEventTypes.INTERNET_RESTORED
        }
        val avgOutageMs = if (restoreDurations.isNotEmpty()) {
            restoreDurations.average().toLong()
        } else {
            uptime.lastInterruptionDurationMs
        }

        val mostRecentDropMillis = dropEvents.maxOfOrNull { it.timestampMillis }
            ?: uptime.lastInterruptionMillis
        val mostRecentDropDuration = restoreDurations.lastOrNull()
            ?: uptime.lastInterruptionDurationMs

        if (totalMs < MIN_OBSERVATION_MS) {
            return StabilityMetrics(
                status = LiveStabilityStatus.INSUFFICIENT_DATA,
                stabilityScore = null,
                totalMonitoringDurationMs = totalMs,
                connectedDurationMs = uptime.totalConnectedDurationMs,
                disconnectedDurationMs = uptime.totalDisconnectedDurationMs,
                interruptionCount = dropEvents.size,
                internetChangeCount = internetChanges,
                averageInterruptionDurationMs = avgOutageMs,
                longestContinuousConnectionMs = uptime.longestContinuousConnectionMs,
                mostRecentInterruptionMillis = mostRecentDropMillis,
                mostRecentInterruptionDurationMs = mostRecentDropDuration
            )
        }

        val uptimeRatio = uptime.totalConnectedDurationMs.toDouble() / totalMs.toDouble()
        val observedHours = (totalMs.toDouble() / 3_600_000.0).coerceAtLeast(MIN_OBSERVATION_MS / 3_600_000.0)
        val dropsPerHour = dropEvents.size / observedHours

        val status = when {
            uptimeRatio < 0.85 || dropEvents.size >= 4 || (avgOutageMs != null && avgOutageMs >= 30_000L && dropEvents.size >= 2) ->
                LiveStabilityStatus.POOR
            uptimeRatio < 0.97 || dropEvents.size >= 2 || internetChanges >= 2 || dropsPerHour >= 3.0 ->
                LiveStabilityStatus.UNSTABLE
            else ->
                LiveStabilityStatus.STABLE
        }

        val rawScore = (uptimeRatio * 100.0) - (dropEvents.size * 8.0) - (internetChanges * 4.0)
        val score = rawScore.roundToInt().coerceIn(0, 100)

        return StabilityMetrics(
            status = status,
            stabilityScore = score,
            totalMonitoringDurationMs = totalMs,
            connectedDurationMs = uptime.totalConnectedDurationMs,
            disconnectedDurationMs = uptime.totalDisconnectedDurationMs,
            interruptionCount = dropEvents.size,
            internetChangeCount = internetChanges,
            averageInterruptionDurationMs = avgOutageMs,
            longestContinuousConnectionMs = uptime.longestContinuousConnectionMs,
            mostRecentInterruptionMillis = mostRecentDropMillis,
            mostRecentInterruptionDurationMs = mostRecentDropDuration
        )
    }
}
