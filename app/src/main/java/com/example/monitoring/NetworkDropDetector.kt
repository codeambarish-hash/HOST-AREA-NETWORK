package com.example.monitoring

/**
 * Automatic network interruption and state-transition detector.
 *
 * Uses transition deduplication + configurable debouncing to suppress rapid duplicate
 * Android callbacks and avoid false alerts during brief interface handoffs.
 * Records exact interruption duration when connectivity or internet recovers.
 */
class NetworkDropDetector(
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val repeatedDropWindowMs: Long = REPEATED_DROP_WINDOW_MS,
    private val repeatedDropThreshold: Int = REPEATED_DROP_THRESHOLD
) {
    private var lastCommittedState: NetworkConnectionState? = null
    private var lastEmissionMillis: Long = Long.MIN_VALUE / 2
    private var disconnectedSinceElapsedMs: Long? = null
    private var internetUnavailableSinceElapsedMs: Long? = null
    private val recentDropTimestamps = ArrayDeque<Long>()

    fun reset() {
        lastCommittedState = null
        lastEmissionMillis = Long.MIN_VALUE / 2
        disconnectedSinceElapsedMs = null
        internetUnavailableSinceElapsedMs = null
        recentDropTimestamps.clear()
    }

    /**
     * Evaluates a new [NetworkConnectionState] and returns zero or more deduplicated
     * [DetectedNetworkEvent] records.
     */
    fun process(next: NetworkConnectionState): List<DetectedNetworkEvent> {
        val prev = lastCommittedState
        if (prev == null) {
            lastCommittedState = next
            if (!next.isConnected) {
                disconnectedSinceElapsedMs = next.elapsedRealtimeMs
            } else if (!next.hasValidatedInternet) {
                internetUnavailableSinceElapsedMs = next.elapsedRealtimeMs
            }
            return emptyList()
        }

        // Ignore duplicate callbacks reporting the exact same canonical state
        if (prev.canonicalKey == next.canonicalKey) {
            return emptyList()
        }

        // Always allow critical loss/restore immediately; debounce rapid same-type transport flaps
        val isCriticalLossOrRestore = prev.isConnected != next.isConnected ||
            prev.hasValidatedInternet != next.hasValidatedInternet
        if (!isCriticalLossOrRestore && (next.timestampMillis - lastEmissionMillis) in 0 until debounceMs) {
            return emptyList()
        }

        val events = mutableListOf<DetectedNetworkEvent>()
        val prevStateLabel = describeState(prev)
        val nextStateLabel = describeState(next)

        // 1. Disconnected <-> Connected transitions
        if (prev.isConnected && !next.isConnected) {
            disconnectedSinceElapsedMs = next.elapsedRealtimeMs
            internetUnavailableSinceElapsedMs = null
            events.add(
                DetectedNetworkEvent(
                    eventType = NetworkEventTypes.CONNECTION_LOST,
                    timestampMillis = next.timestampMillis,
                    previousState = prevStateLabel,
                    currentState = nextStateLabel,
                    previousNetworkType = prev.networkTypeLabel,
                    currentNetworkType = next.networkTypeLabel,
                    durationMillis = null,
                    description = "${prev.networkTypeLabel} disconnected."
                )
            )
            trackAndMaybeEmitRepeatedDrop(next, prevStateLabel, nextStateLabel, events)
        } else if (!prev.isConnected && next.isConnected) {
            val outageMs = computeSafeDuration(disconnectedSinceElapsedMs, next.elapsedRealtimeMs)
            disconnectedSinceElapsedMs = null
            events.add(
                DetectedNetworkEvent(
                    eventType = NetworkEventTypes.CONNECTION_RESTORED,
                    timestampMillis = next.timestampMillis,
                    previousState = prevStateLabel,
                    currentState = nextStateLabel,
                    previousNetworkType = prev.networkTypeLabel,
                    currentNetworkType = next.networkTypeLabel,
                    durationMillis = outageMs,
                    description = if (outageMs != null) {
                        "${next.networkTypeLabel} connected after ${Phase1Formatters.formatCompactDuration(outageMs)}."
                    } else {
                        "${next.networkTypeLabel} connected."
                    }
                )
            )
            if (!next.hasValidatedInternet) {
                internetUnavailableSinceElapsedMs = next.elapsedRealtimeMs
            }
        } else {
            // 2. Both connected -> check transport switch & internet validation changes
            if (prev.transport != next.transport) {
                events.add(
                    DetectedNetworkEvent(
                        eventType = NetworkEventTypes.NETWORK_CHANGED,
                        timestampMillis = next.timestampMillis,
                        previousState = prevStateLabel,
                        currentState = nextStateLabel,
                        previousNetworkType = prev.networkTypeLabel,
                        currentNetworkType = next.networkTypeLabel,
                        durationMillis = null,
                        description = "Switched from ${prev.networkTypeLabel} to ${next.networkTypeLabel}."
                    )
                )
            }

            if (prev.hasValidatedInternet && !next.hasValidatedInternet) {
                internetUnavailableSinceElapsedMs = next.elapsedRealtimeMs
                events.add(
                    DetectedNetworkEvent(
                        eventType = NetworkEventTypes.INTERNET_UNAVAILABLE,
                        timestampMillis = next.timestampMillis,
                        previousState = prevStateLabel,
                        currentState = nextStateLabel,
                        previousNetworkType = prev.networkTypeLabel,
                        currentNetworkType = next.networkTypeLabel,
                        durationMillis = null,
                        description = "Internet unavailable on ${next.networkTypeLabel}."
                    )
                )
            } else if (!prev.hasValidatedInternet && next.hasValidatedInternet) {
                val outageMs = computeSafeDuration(internetUnavailableSinceElapsedMs, next.elapsedRealtimeMs)
                internetUnavailableSinceElapsedMs = null
                events.add(
                    DetectedNetworkEvent(
                        eventType = NetworkEventTypes.INTERNET_RESTORED,
                        timestampMillis = next.timestampMillis,
                        previousState = prevStateLabel,
                        currentState = nextStateLabel,
                        previousNetworkType = prev.networkTypeLabel,
                        currentNetworkType = next.networkTypeLabel,
                        durationMillis = outageMs,
                        description = if (outageMs != null) {
                            "Internet restored on ${next.networkTypeLabel} after ${Phase1Formatters.formatCompactDuration(outageMs)}."
                        } else {
                            "Internet restored on ${next.networkTypeLabel}."
                        }
                    )
                )
            }
        }

        if (events.isNotEmpty()) {
            lastEmissionMillis = next.timestampMillis
        }
        lastCommittedState = next
        return events
    }

    private fun trackAndMaybeEmitRepeatedDrop(
        current: NetworkConnectionState,
        prevLabel: String,
        nextLabel: String,
        out: MutableList<DetectedNetworkEvent>
    ) {
        val cutoff = current.timestampMillis - repeatedDropWindowMs
        while (recentDropTimestamps.isNotEmpty() && recentDropTimestamps.first() < cutoff) {
            recentDropTimestamps.removeFirst()
        }
        recentDropTimestamps.addLast(current.timestampMillis)
        if (recentDropTimestamps.size >= repeatedDropThreshold) {
            out.add(
                DetectedNetworkEvent(
                    eventType = NetworkEventTypes.REPEATED_DISCONNECTION,
                    timestampMillis = current.timestampMillis,
                    previousState = prevLabel,
                    currentState = nextLabel,
                    previousNetworkType = null,
                    currentNetworkType = current.networkTypeLabel,
                    durationMillis = null,
                    description = "${recentDropTimestamps.size} disconnections detected in the last 10 minutes."
                )
            )
        }
    }

    private fun computeSafeDuration(startElapsedMs: Long?, endElapsedMs: Long): Long? {
        if (startElapsedMs == null) return null
        val diff = endElapsedMs - startElapsedMs
        return if (diff >= 0L) diff else null
    }

    private fun describeState(state: NetworkConnectionState): String = when {
        !state.isConnected -> "Disconnected"
        state.hasValidatedInternet -> "${state.networkTypeLabel} (Validated)"
        state.internetAvailability == InternetAvailability.NOT_VALIDATED -> "${state.networkTypeLabel} (No Internet)"
        else -> "${state.networkTypeLabel} (${state.internetAvailability.label})"
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 1_200L
        const val REPEATED_DROP_WINDOW_MS = 10L * 60L * 1000L
        const val REPEATED_DROP_THRESHOLD = 3
    }
}
