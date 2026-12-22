package com.example.monitoring

import com.example.data.local.NetworkTransport
import java.util.Locale

/**
 * High-level connectivity status distinguishing whether any active network interface exists.
 */
enum class ConnectionStatus(val label: String) {
    CONNECTED("Connected"),
    DISCONNECTED("Disconnected")
}

/**
 * Internet reachability state strictly separated from raw network/Wi-Fi connectivity.
 * A strong Wi-Fi signal without internet validation reports [NOT_VALIDATED] or [NO_INTERNET],
 * never [VALIDATED].
 */
enum class InternetAvailability(val label: String) {
    VALIDATED("Validated"),
    NOT_VALIDATED("Not validated"),
    NO_INTERNET("No internet"),
    UNKNOWN("Unknown")
}

/**
 * Immutable snapshot of the active Android network connection state derived from
 * ConnectivityManager + NetworkCapabilities.
 */
data class NetworkConnectionState(
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val transport: NetworkTransport = NetworkTransport.NONE,
    val networkTypeLabel: String = "None",
    val internetAvailability: InternetAvailability = InternetAvailability.NO_INTERNET,
    val isMetered: Boolean = false,
    val isVpnActive: Boolean = false,
    val isAirplaneModeOn: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis(),
    val elapsedRealtimeMs: Long = 0L
) {
    val isConnected: Boolean
        get() = status == ConnectionStatus.CONNECTED

    val hasValidatedInternet: Boolean
        get() = isConnected && internetAvailability == InternetAvailability.VALIDATED

    /**
     * Canonical state key used for deduplicating Android callback chatter.
     */
    val canonicalKey: String
        get() = "${status.name}|${transport.name}|${internetAvailability.name}"
}

/**
 * One timestamped live traffic sample measured strictly from Android TrafficStats counters.
 * Clearly distinguishes device-wide traffic from HAN's own UID traffic.
 */
data class LiveTrafficPoint(
    val timestampMillis: Long,
    val elapsedRealtimeMs: Long,
    val downloadBytesPerSec: Long?,
    val uploadBytesPerSec: Long?,
    val appDownloadBytesPerSec: Long? = null,
    val appUploadBytesPerSec: Long? = null,
    val isSupported: Boolean = true,
    val networkTypeLabel: String = "None"
)

/**
 * Current instantaneous rate snapshot exposed to the dashboard UI.
 */
data class TrafficRateSnapshot(
    val downloadBytesPerSec: Long? = null,
    val uploadBytesPerSec: Long? = null,
    val appDownloadBytesPerSec: Long? = null,
    val appUploadBytesPerSec: Long? = null,
    val isDeviceTrafficSupported: Boolean = true,
    val isAppTrafficSupported: Boolean = true,
    val sampledAtMillis: Long? = null,
    val statusNote: String? = null
) {
    val hasValidDeviceReading: Boolean
        get() = isDeviceTrafficSupported && downloadBytesPerSec != null && uploadBytesPerSec != null
}

/**
 * Event types recorded by [NetworkDropDetector] with strict transition deduplication.
 */
object NetworkEventTypes {
    const val CONNECTION_LOST = "CONNECTION_LOST"
    const val CONNECTION_RESTORED = "CONNECTION_RESTORED"
    const val NETWORK_CHANGED = "NETWORK_CHANGED"
    const val INTERNET_UNAVAILABLE = "INTERNET_UNAVAILABLE"
    const val INTERNET_RESTORED = "INTERNET_RESTORED"
    const val REPEATED_DISCONNECTION = "REPEATED_DISCONNECTION"
}

/**
 * Structured event produced by [NetworkDropDetector] before persisting to Room.
 */
data class DetectedNetworkEvent(
    val eventType: String,
    val timestampMillis: Long,
    val previousState: String?,
    val currentState: String?,
    val previousNetworkType: String?,
    val currentNetworkType: String?,
    val durationMillis: Long? = null,
    val description: String
)

/**
 * Connection stability status based exclusively on actual observed session uptime
 * and interruption counts. Strictly separate from latency, jitter, and packet loss.
 */
enum class LiveStabilityStatus(val label: String) {
    STABLE("Stable"),
    UNSTABLE("Unstable"),
    POOR("Poor"),
    INSUFFICIENT_DATA("Insufficient Data")
}

/**
 * Aggregated connection stability analytics for the current monitoring session.
 * [stabilityScore] is null whenever data is insufficient so missing metrics are never
 * presented as a misleading 100% score.
 */
data class StabilityMetrics(
    val status: LiveStabilityStatus = LiveStabilityStatus.INSUFFICIENT_DATA,
    val stabilityScore: Int? = null,
    val totalMonitoringDurationMs: Long = 0L,
    val connectedDurationMs: Long = 0L,
    val disconnectedDurationMs: Long = 0L,
    val interruptionCount: Int = 0,
    val internetChangeCount: Int = 0,
    val averageInterruptionDurationMs: Long? = null,
    val longestContinuousConnectionMs: Long = 0L,
    val mostRecentInterruptionMillis: Long? = null,
    val mostRecentInterruptionDurationMs: Long? = null,
    val scoreFormulaNote: String = "Score requires at least 60s of live observation and reflects uptime ratio minus interruption penalties."
)

/**
 * Monotonic connection uptime snapshot for the current live session.
 */
data class UptimeSnapshot(
    val isConnected: Boolean = false,
    val currentNetworkType: String = "None",
    val currentStateDurationMs: Long = 0L,
    val totalConnectedDurationMs: Long = 0L,
    val totalDisconnectedDurationMs: Long = 0L,
    val longestContinuousConnectionMs: Long = 0L,
    val lastInterruptionMillis: Long? = null,
    val lastInterruptionDurationMs: Long? = null,
    val isSessionLive: Boolean = false
)

/**
 * Lifecycle state of the Phase 1 real-time network monitoring engine.
 */
enum class Phase1EngineStatus(val label: String) {
    STOPPED("Stopped"),
    ACTIVE("Active"),
    BACKGROUND("Background"),
    PAUSED("Paused"),
    ERROR("Error")
}

/**
 * Single source of truth exposed by [LiveNetworkMonitoringEngine] as a StateFlow.
 */
data class Phase1MonitoringState(
    val engineStatus: Phase1EngineStatus = Phase1EngineStatus.STOPPED,
    val activeSessionId: Long? = null,
    val sessionStartWallMillis: Long? = null,
    val connectionState: NetworkConnectionState = NetworkConnectionState(),
    val trafficRate: TrafficRateSnapshot = TrafficRateSnapshot(),
    val trafficHistory: List<LiveTrafficPoint> = emptyList(),
    val uptime: UptimeSnapshot = UptimeSnapshot(),
    val stability: StabilityMetrics = StabilityMetrics(),
    val recentDetectedEvents: List<DetectedNetworkEvent> = emptyList(),
    val isBackgroundMonitoringEnabled: Boolean = false,
    val isAppInForeground: Boolean = true,
    val activeSamplingIntervalMs: Long = 2_000L,
    val lastError: String? = null
)

/**
 * Formatting helpers for byte rates and durations.
 */
object Phase1Formatters {

    /**
     * Converts bytes/second into clean human-readable B/s, KB/s, or MB/s.
     * Returns "Unavailable" when measurement is null/unsupported.
     */
    fun formatBytesPerSecond(bytesPerSec: Long?, isSupported: Boolean = true): String {
        if (!isSupported) return "Unavailable"
        val value = bytesPerSec ?: return "Measuring…"
        val safe = value.coerceAtLeast(0L).toDouble()
        return when {
            safe >= 1_048_576.0 -> String.format(Locale.US, "%.2f MB/s", safe / 1_048_576.0)
            safe >= 1_024.0 -> String.format(Locale.US, "%.1f KB/s", safe / 1_024.0)
            else -> String.format(Locale.US, "%.0f B/s", safe)
        }
    }

    /**
     * Formats milliseconds as HH:MM:SS (e.g. "02:35:18").
     */
    fun formatDurationHms(durationMs: Long): String {
        val totalSeconds = (durationMs.coerceAtLeast(0L)) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    /**
     * Compact duration string for event badges and summaries (e.g. "45s", "2m 10s").
     */
    fun formatCompactDuration(durationMs: Long?): String {
        val ms = durationMs ?: return "—"
        val totalSec = (ms.coerceAtLeast(0L)) / 1000L
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return when {
            hours > 0L -> "${hours}h ${mins}m"
            mins > 0L -> "${mins}m ${secs}s"
            else -> "${secs}s"
        }
    }
}
