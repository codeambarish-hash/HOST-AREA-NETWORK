package com.example.data.telemetry

import com.example.data.local.MetricSource
import com.example.data.local.MetricStatus
import com.example.data.local.NetworkTransport
import com.example.data.local.StabilityLevel
import com.example.monitoring.cellular.CellularGeneration
import com.example.monitoring.cellular.SimSubscriptionSummary
import kotlin.math.abs

enum class SignalQuality(val label: String) {
    EXCELLENT("Excellent"),
    GOOD("Good"),
    FAIR("Fair"),
    WEAK("Weak"),
    POOR("Poor"),
    UNAVAILABLE("Unavailable")
}

enum class CellularRadioState(val label: String, val explanation: String) {
    NO_TELEPHONY_HARDWARE("No Cellular Radio", "This device does not include cellular telephony hardware."),
    AIRPLANE_MODE("Airplane Mode", "Airplane mode is enabled. Cellular radios are turned off."),
    NO_SIM("No SIM Detected", "No active SIM card was detected on this device."),
    PERMISSION_DENIED("Permission Required", "Grant Phone or Location permission to inspect cellular cell metrics."),
    STANDBY("Cellular Standby", "Cellular radio is available while another transport carries active data."),
    CONNECTED_PARTIAL("Partial Metrics", "Connected to cellular network; some technology-specific metrics are not exposed by this device."),
    CONNECTED_FULL("Full Metrics", "Connected to cellular network with radio-specific signal metrics."),
    UNAVAILABLE("Unavailable", "Cellular telemetry is not exposed on this device.")
}

/**
 * Spec Section 6.1: Wi-Fi RSSI classification
 * >= -50 Excellent | -51..-60 Good | -61..-70 Fair | -71..-80 Weak | < -80 Poor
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
 * Spec Section 6.2: Technology-specific LTE RSRP / 5G NR SS-RSRP classification.
 * Never applied blindly to generic cellular dBm.
 */
fun classifyRsrpDbm(rsrpDbm: Int?): SignalQuality = when {
    rsrpDbm == null -> SignalQuality.UNAVAILABLE
    rsrpDbm >= -80 -> SignalQuality.EXCELLENT
    rsrpDbm >= -90 -> SignalQuality.GOOD
    rsrpDbm >= -100 -> SignalQuality.FAIR
    rsrpDbm >= -110 -> SignalQuality.WEAK
    else -> SignalQuality.POOR
}

/**
 * Generic cellular signal classification based on Android's 0..4 signal level when RSRP is unavailable.
 */
fun classifyCellularLevel(level: Int?): SignalQuality = when (level) {
    null -> SignalQuality.UNAVAILABLE
    4 -> SignalQuality.EXCELLENT
    3 -> SignalQuality.GOOD
    2 -> SignalQuality.FAIR
    1 -> SignalQuality.WEAK
    else -> SignalQuality.POOR
}

/**
 * Spec Section 6.3: Download speed classification
 * >= 100 Excellent | 25..99.99 Good | 5..24.99 Fair | < 5 Poor
 */
fun classifyDownloadSpeed(mbps: Double?): SignalQuality = when {
    mbps == null -> SignalQuality.UNAVAILABLE
    mbps >= 100.0 -> SignalQuality.EXCELLENT
    mbps >= 25.0 -> SignalQuality.GOOD
    mbps >= 5.0 -> SignalQuality.FAIR
    else -> SignalQuality.POOR
}

/**
 * Spec Section 6.4: Ping classification
 * < 50 Good | 50..100 Fair | > 100 Poor
 */
fun classifyPingMs(pingMs: Double?): SignalQuality = when {
    pingMs == null -> SignalQuality.UNAVAILABLE
    pingMs < 50.0 -> SignalQuality.GOOD
    pingMs <= 100.0 -> SignalQuality.FAIR
    else -> SignalQuality.POOR
}

/**
 * Spec Section 6.4: Jitter classification
 * < 20 Good | 20..50 Fair | > 50 Poor
 */
fun classifyJitterMs(jitterMs: Double?): SignalQuality = when {
    jitterMs == null -> SignalQuality.UNAVAILABLE
    jitterMs < 20.0 -> SignalQuality.GOOD
    jitterMs <= 50.0 -> SignalQuality.FAIR
    else -> SignalQuality.POOR
}

fun classifyStability(jitterMs: Double?, packetLossPercent: Double?): StabilityLevel {
    if (jitterMs == null && packetLossPercent == null) return StabilityLevel.UNKNOWN
    val loss = packetLossPercent ?: 0.0
    val jitter = jitterMs ?: 0.0
    return when {
        loss > 5.0 || jitter > 50.0 -> StabilityLevel.UNSTABLE
        loss > 0.5 || jitter >= 20.0 -> StabilityLevel.VARIABLE
        else -> StabilityLevel.STABLE
    }
}

fun calculateMedian(samples: List<Double>): Double? {
    if (samples.isEmpty()) return null
    val sorted = samples.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) {
        sorted[mid]
    } else {
        (sorted[mid - 1] + sorted[mid]) / 2.0
    }
}

/**
 * Spec Section 9.3: Mean absolute difference between consecutive successful latency samples.
 */
fun calculateConsecutiveJitter(samples: List<Double>): Double? {
    if (samples.size < 2) return null
    var diffSum = 0.0
    for (i in 1 until samples.size) {
        diffSum += abs(samples[i] - samples[i - 1])
    }
    return diffSum / (samples.size - 1)
}

fun calculatePacketLossPercent(failedRequests: Int, totalRequests: Int): Double? {
    if (totalRequests <= 0) return null
    return (failedRequests.coerceIn(0, totalRequests).toDouble() / totalRequests.toDouble()) * 100.0
}

fun calculateThroughputMbps(bytesTransferred: Long, elapsedSeconds: Double): Double? {
    if (bytesTransferred <= 0L || elapsedSeconds <= 0.0) return null
    return (bytesTransferred * 8.0) / (elapsedSeconds * 1_000_000.0)
}

/**
 * Exact arithmetic mean of valid throughput samples in Mbps:
 * Sum of Valid Speed Samples / Number of Valid Samples.
 */
fun calculateArithmeticMeanMbps(samples: List<Double>): Double? {
    val valid = samples.filter { it.isFinite() && it > 0.0 }
    if (valid.isEmpty()) return null
    return valid.sum() / valid.size.toDouble()
}

fun rssiToProgress(rssiDbm: Int?, minDbm: Int = -110, maxDbm: Int = -35): Float {
    if (rssiDbm == null) return 0f
    return ((rssiDbm - minDbm).toFloat() / (maxDbm - minDbm).toFloat()).coerceIn(0.05f, 1f)
}

data class NearbyWifiNetwork(
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channel: Int,
    val band: String,
    val capabilities: String
)

data class NetworkSnapshot(
    val isOnline: Boolean = false,
    val isValidated: Boolean = false,
    val isCaptivePortal: Boolean = false,
    val transport: NetworkTransport = NetworkTransport.NONE,
    val activeTransport: String = "Offline",
    val primaryNetworkName: String = "No Active Network",
    // Wi-Fi
    val wifiConnected: Boolean = false,
    val wifiSsid: String? = null,
    val wifiBssid: String? = null,
    val wifiRssiDbm: Int? = null,
    val wifiFrequencyMhz: Int? = null,
    val wifiChannel: Int? = null,
    val wifiBand: String? = null,
    val wifiStandard: String? = null,
    val wifiLinkSpeedMbps: Int? = null,
    val wifiRxLinkSpeedMbps: Int? = null,
    val wifiTxLinkSpeedMbps: Int? = null,
    val wifiSecurityType: String? = null,
    val wifiStatus: MetricStatus = MetricStatus.UNAVAILABLE,
    val wifiSource: MetricSource = MetricSource.ANDROID_WIFI_API,
    val wifiExplanation: String? = null,
    // Cellular (strictly separated metrics)
    val cellularAvailable: Boolean = false,
    val cellularState: CellularRadioState = CellularRadioState.UNAVAILABLE,
    val cellularGeneration: CellularGeneration = CellularGeneration.UNKNOWN,
    val cellularServiceStateLabel: String = "Unknown",
    val cellularIsRoaming: Boolean? = null,
    val cellularCarrier: String? = null,
    val cellularSimSlot: Int? = null,
    val cellularType: String? = null,
    val cellularLevel: Int? = null,
    val cellularGenericDbm: Int? = null,
    val lteRsrpDbm: Int? = null,
    val lteRsrqDb: Int? = null,
    val lteRssiDbm: Int? = null,
    val lteRssnrDb: Int? = null,
    val lteTimingAdvance: Int? = null,
    val lteLevel: Int? = null,
    val nrSsRsrpDbm: Int? = null,
    val nrSsRsrqDb: Int? = null,
    val nrSsSinrDb: Int? = null,
    val nrLevel: Int? = null,
    val gsmDbm: Int? = null,
    val gsmAsu: Int? = null,
    val gsmLevel: Int? = null,
    val gsmBitErrorRate: Int? = null,
    val wcdmaDbm: Int? = null,
    val wcdmaAsu: Int? = null,
    val wcdmaLevel: Int? = null,
    val wcdmaEcNoDb: Int? = null,
    val activeSimSubscriptions: List<SimSubscriptionSummary> = emptyList(),
    val cellularAsu: Int? = null,
    val cellularStatus: MetricStatus = MetricStatus.UNAVAILABLE,
    val cellularSource: MetricSource = MetricSource.ANDROID_TELEPHONY_API,
    // Link & permissions
    val isMetered: Boolean = false,
    val isVpnActive: Boolean = false,
    val interfaceName: String? = null,
    val localIpv4: String? = null,
    val localIpv6: String? = null,
    val gatewayAddress: String? = null,
    val dnsServers: List<String> = emptyList(),
    val linkDownstreamMbps: Double? = null,
    val linkUpstreamMbps: Double? = null,
    val hasLocationPermission: Boolean = false,
    val hasPhoneStatePermission: Boolean = false,
    val hasNearbyWifiPermission: Boolean = false,
    val isAirplaneModeOn: Boolean = false,
    val isWifiEnabled: Boolean = false,
    val isWifiReconnecting: Boolean = false,
    val isMobileDataEnabled: Boolean? = null,
    val isLocationServicesEnabled: Boolean = true,
    val hasTelephonyHardware: Boolean = true,
    val isCellularOutOfService: Boolean = false,
    val isCellularSearching: Boolean = false,
    val wifiScanAvailable: Boolean = false,
    val nearbyWifiNetworks: List<NearbyWifiNetwork> = emptyList(),
    val scanTimestampMillis: Long? = null,
    val deviceSummary: String = "",
    val availabilityNotes: List<String> = emptyList(),
    val timestampMillis: Long = System.currentTimeMillis()
) {
    /**
     * Primary technology-specific cellular dBm when available, else generic dBm.
     */
    val primaryCellularDbm: Int?
        get() = nrSsRsrpDbm ?: lteRsrpDbm ?: cellularGenericDbm

    val primaryCellularMetricLabel: String
        get() = when {
            nrSsRsrpDbm != null -> "5G NR SS-RSRP"
            lteRsrpDbm != null -> "LTE RSRP"
            cellularGenericDbm != null -> "Generic Cellular Signal"
            else -> "Cellular Signal"
        }

    val cellularQuality: SignalQuality
        get() = when {
            nrSsRsrpDbm != null -> classifyRsrpDbm(nrSsRsrpDbm)
            lteRsrpDbm != null -> classifyRsrpDbm(lteRsrpDbm)
            cellularLevel != null -> classifyCellularLevel(cellularLevel)
            else -> SignalQuality.UNAVAILABLE
        }
}

data class SpeedTestEndpoint(
    val id: String,
    val label: String,
    val downloadUrl: String,
    val fallbackDownloadUrl: String,
    val uploadUrl: String?,
    val fallbackUploadUrl: String?,
    val supportsDownload: Boolean = true,
    val supportsUpload: Boolean = true,
    val supportsLatency: Boolean = true
)

enum class SpeedTestPhase(val label: String) {
    IDLE("Ready"),
    PREPARING("Preparing test…"),
    PING("Measuring latency…"),
    DOWNLOAD("Download Testing"),
    UPLOAD("Upload Testing"),
    FINALIZING("Calculating final averages…"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled"),
    ERROR("Test failed");

    val isActive: Boolean
        get() = this == PREPARING || this == PING || this == DOWNLOAD || this == UPLOAD || this == FINALIZING
}

data class ThroughputPoint(
    val downloadMbps: Double,
    val uploadMbps: Double,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class SpeedTestUiState(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val progress: Float = 0f,
    val phaseProgress: Float = 0f,
    val remainingSeconds: Int = 0,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val downloadDurationSeconds: Double = 0.0,
    val uploadDurationSeconds: Double = 0.0,
    val pingMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPercent: Double? = null,
    val networkTypeLabel: String? = null,
    val endpointLabel: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val userError: UserVisibleError? = null,
    val lastCompletedMillis: Long? = null,
    val autoSavedToRoom: Boolean = false
)

data class PingProbeSample(
    val seq: Int,
    val host: String,
    val rttMs: Double?,
    val succeeded: Boolean
)

data class PingDiagnosticsState(
    val host: String = "1.1.1.1",
    val isRunning: Boolean = false,
    val samples: List<PingProbeSample> = emptyList(),
    val minMs: Double? = null,
    val medianMs: Double? = null,
    val avgMs: Double? = null,
    val maxMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPercent: Double? = null,
    val errorMessage: String? = null
)

data class DnsDiagnosticsState(
    val hostname: String = "dns.google",
    val isRunning: Boolean = false,
    val resolvedAddresses: List<String> = emptyList(),
    val resolutionTimeMs: Long? = null,
    val errorMessage: String? = null
)

enum class DiagnosticCheckStatus(val label: String) {
    PASS("Pass"),
    WARNING("Warning"),
    FAIL("Fail"),
    UNAVAILABLE("Unavailable")
}

data class DiagnosticCheckItem(
    val code: String,
    val title: String,
    val status: DiagnosticCheckStatus,
    val measuredValue: String,
    val explanation: String,
    val recommendation: String? = null
)

data class DiagnosticsSuiteState(
    val isRunning: Boolean = false,
    val checks: List<DiagnosticCheckItem> = emptyList(),
    val stability: StabilityLevel = StabilityLevel.UNKNOWN,
    val lastRunMillis: Long? = null
)
