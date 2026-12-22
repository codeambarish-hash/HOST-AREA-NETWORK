package com.example.monitoring

/**
 * Tracks monotonic session connection uptime, total connected/disconnected time,
 * longest continuous connection, and most recent interruption.
 *
 * Uses elapsedRealtime (monotonic) to remain immune to wall-clock adjustments and
 * cleanly handles device restarts where elapsedRealtime resets backwards.
 */
class ConnectionUptimeTracker {

    private var isActiveSession: Boolean = false
    private var currentConnected: Boolean = false
    private var currentNetworkType: String = "None"
    private var currentStateStartElapsedMs: Long = 0L
    private var lastTickElapsedMs: Long = 0L

    private var accumulatedConnectedMs: Long = 0L
    private var accumulatedDisconnectedMs: Long = 0L
    private var longestConnectedMs: Long = 0L
    private var lastInterruptionMillis: Long? = null
    private var lastInterruptionDurationMs: Long? = null
    private var currentOutageStartElapsedMs: Long? = null

    fun startSession(initial: NetworkConnectionState) {
        isActiveSession = true
        currentConnected = initial.isConnected
        currentNetworkType = initial.networkTypeLabel
        currentStateStartElapsedMs = initial.elapsedRealtimeMs
        lastTickElapsedMs = initial.elapsedRealtimeMs
        accumulatedConnectedMs = 0L
        accumulatedDisconnectedMs = 0L
        longestConnectedMs = 0L
        lastInterruptionMillis = null
        lastInterruptionDurationMs = null
        currentOutageStartElapsedMs = if (!initial.isConnected) initial.elapsedRealtimeMs else null
    }

    fun stopSession(nowElapsedMs: Long) {
        if (!isActiveSession) return
        advance(nowElapsedMs)
        isActiveSession = false
    }

    fun pause(nowElapsedMs: Long) {
        if (!isActiveSession) return
        advance(nowElapsedMs)
        lastTickElapsedMs = nowElapsedMs
    }

    fun resume(nowElapsedMs: Long, currentState: NetworkConnectionState) {
        if (!isActiveSession) {
            startSession(currentState.copy(elapsedRealtimeMs = nowElapsedMs))
            return
        }
        // Handle device reboot safely (elapsedRealtime moved backwards)
        if (nowElapsedMs < lastTickElapsedMs) {
            currentStateStartElapsedMs = nowElapsedMs
            lastTickElapsedMs = nowElapsedMs
            currentOutageStartElapsedMs = if (!currentState.isConnected) nowElapsedMs else null
            return
        }
        lastTickElapsedMs = nowElapsedMs
        onStateChanged(currentState.copy(elapsedRealtimeMs = nowElapsedMs))
    }

    /**
     * Advances timers smoothly without resetting current connection duration unless
     * connection status or transport actually changed.
     */
    fun onStateChanged(state: NetworkConnectionState) {
        if (!isActiveSession) return
        advance(state.elapsedRealtimeMs)

        val statusChanged = state.isConnected != currentConnected
        val transportChanged = state.isConnected && currentConnected && state.networkTypeLabel != currentNetworkType

        if (statusChanged || transportChanged) {
            if (currentConnected && !state.isConnected) {
                lastInterruptionMillis = state.timestampMillis
                currentOutageStartElapsedMs = state.elapsedRealtimeMs
            } else if (!currentConnected && state.isConnected) {
                val outageStart = currentOutageStartElapsedMs
                if (outageStart != null && state.elapsedRealtimeMs >= outageStart) {
                    lastInterruptionDurationMs = state.elapsedRealtimeMs - outageStart
                }
                currentOutageStartElapsedMs = null
            }
            currentConnected = state.isConnected
            currentNetworkType = state.networkTypeLabel
            currentStateStartElapsedMs = state.elapsedRealtimeMs
        }
    }

    fun snapshot(nowElapsedMs: Long): UptimeSnapshot {
        if (!isActiveSession) {
            return UptimeSnapshot(
                isConnected = currentConnected,
                currentNetworkType = currentNetworkType,
                currentStateDurationMs = 0L,
                totalConnectedDurationMs = accumulatedConnectedMs,
                totalDisconnectedDurationMs = accumulatedDisconnectedMs,
                longestContinuousConnectionMs = longestConnectedMs,
                lastInterruptionMillis = lastInterruptionMillis,
                lastInterruptionDurationMs = lastInterruptionDurationMs,
                isSessionLive = false
            )
        }

        val safeNow = if (nowElapsedMs >= lastTickElapsedMs) nowElapsedMs else lastTickElapsedMs
        val delta = (safeNow - lastTickElapsedMs).coerceAtLeast(0L)
        val liveStateDuration = (safeNow - currentStateStartElapsedMs).coerceAtLeast(0L)
        val liveConnectedTotal = accumulatedConnectedMs + if (currentConnected) delta else 0L
        val liveDisconnectedTotal = accumulatedDisconnectedMs + if (!currentConnected) delta else 0L
        val liveLongest = if (currentConnected) maxOf(longestConnectedMs, liveStateDuration) else longestConnectedMs

        return UptimeSnapshot(
            isConnected = currentConnected,
            currentNetworkType = currentNetworkType,
            currentStateDurationMs = liveStateDuration,
            totalConnectedDurationMs = liveConnectedTotal,
            totalDisconnectedDurationMs = liveDisconnectedTotal,
            longestContinuousConnectionMs = liveLongest,
            lastInterruptionMillis = lastInterruptionMillis,
            lastInterruptionDurationMs = lastInterruptionDurationMs,
            isSessionLive = true
        )
    }

    private fun advance(nowElapsedMs: Long) {
        if (nowElapsedMs < lastTickElapsedMs) {
            // Device reboot detected; reset monotonic anchors while keeping accumulated totals
            lastTickElapsedMs = nowElapsedMs
            currentStateStartElapsedMs = nowElapsedMs
            currentOutageStartElapsedMs = if (!currentConnected) nowElapsedMs else null
            return
        }
        val delta = (nowElapsedMs - lastTickElapsedMs).coerceAtLeast(0L)
        if (currentConnected) {
            accumulatedConnectedMs += delta
            val continuous = (nowElapsedMs - currentStateStartElapsedMs).coerceAtLeast(0L)
            if (continuous > longestConnectedMs) {
                longestConnectedMs = continuous
            }
        } else {
            accumulatedDisconnectedMs += delta
        }
        lastTickElapsedMs = nowElapsedMs
    }
}
