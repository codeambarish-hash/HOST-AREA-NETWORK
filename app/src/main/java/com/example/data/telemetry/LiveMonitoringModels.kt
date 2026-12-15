package com.example.data.telemetry

import com.example.data.local.NetworkTransport

/**
 * Spec Section 26.2: Continuous live monitoring state machine.
 */
enum class MonitoringState(val label: String) {
    STOPPED("Monitoring stopped"),
    STARTING("Starting monitoring…"),
    RUNNING_PASSIVE("Passive signal monitoring"),
    RUNNING_ACTIVE_TEST("Active speed test running"),
    PAUSED("Monitoring paused"),
    CONNECTION_LOST("Connection lost"),
    PERMISSION_REQUIRED("Permission required"),
    FAILED("Monitoring error");

    val isRunning: Boolean
        get() = this == STARTING || this == RUNNING_PASSIVE || this == RUNNING_ACTIVE_TEST || this == CONNECTION_LOST
}

/**
 * Spec Section 26.3: Configurable passive & active monitoring settings with validation rules.
 */
data class MonitoringConfig(
    val passiveSignalIntervalSeconds: Long = 5L,
    val activeSpeedMonitoringEnabled: Boolean = false,
    val activeTestIntervalMinutes: Long = 15L,
    val activeTestDurationSeconds: Long = 10L,
    val runDownloadTests: Boolean = true,
    val runUploadTests: Boolean = true,
    val runPingTests: Boolean = true,
    val allowMobileData: Boolean = false,
    val allowMeteredNetwork: Boolean = false,
    val pauseWhenScreenIsOff: Boolean = true,
    val pauseWhenBatteryIsLow: Boolean = true,
    val lowBatteryThresholdPercent: Int = 20,
    val retainLivePoints: Int = 120,
    val dataUseNoticeAccepted: Boolean = false
) {
    fun validate(): List<String> = buildList {
        if (passiveSignalIntervalSeconds < MIN_PASSIVE_INTERVAL_SEC) {
            add("Passive signal interval must be at least $MIN_PASSIVE_INTERVAL_SEC seconds.")
        }
        if (activeTestIntervalMinutes < MIN_ACTIVE_INTERVAL_MIN) {
            add("Active test interval must be at least $MIN_ACTIVE_INTERVAL_MIN minute.")
        }
        if (activeTestDurationSeconds < MIN_ACTIVE_DURATION_SEC) {
            add("Active test duration must be at least $MIN_ACTIVE_DURATION_SEC seconds.")
        }
        if (retainLivePoints !in MIN_RETAIN_POINTS..MAX_RETAIN_POINTS) {
            add("Live chart retention must be between $MIN_RETAIN_POINTS and $MAX_RETAIN_POINTS points.")
        }
        if (lowBatteryThresholdPercent !in 5..50) {
            add("Low battery threshold must be between 5% and 50%.")
        }
    }

    val isValid: Boolean
        get() = validate().isEmpty()

    companion object {
        const val MIN_PASSIVE_INTERVAL_SEC = 2L
        const val MIN_ACTIVE_INTERVAL_MIN = 1L
        const val MIN_ACTIVE_DURATION_SEC = 5L
        const val MIN_RETAIN_POINTS = 10
        const val MAX_RETAIN_POINTS = 500
    }
}

/**
 * Spec Section 26.10: Source of each point plotted on live signal/speed charts.
 * Failed attempts are stored explicitly and NEVER converted to 0.
 */
enum class LivePointSource(val label: String) {
    PASSIVE_ANDROID_OBSERVATION("Passive Android API"),
    ACTIVE_SPEED_TEST("Active HTTP Test"),
    MIXED("Passive + Active"),
    FAILED_ATTEMPT("Failed Attempt")
}

data class LiveMeasurementPoint(
    val timestampMillis: Long = System.currentTimeMillis(),
    val wifiRssiDbm: Int? = null,
    val cellularSignalDbm: Int? = null,
    val lteRsrpDbm: Int? = null,
    val nrSsRsrpDbm: Int? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val pingMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPercent: Double? = null,
    val source: LivePointSource = LivePointSource.PASSIVE_ANDROID_OBSERVATION,
    val failureReason: String? = null
)

/**
 * Spec Section 26.12: Independent freshness thresholds per metric group.
 */
data class FreshnessPolicy(
    val passiveSignalMaxAgeSeconds: Long = 15L,
    val activeSpeedMaxAgeSeconds: Long = 300L,
    val diagnosticsMaxAgeSeconds: Long = 300L
) {
    fun isPassiveSignalStale(lastUpdatedMillis: Long?, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (lastUpdatedMillis == null) return false
        return (nowMillis - lastUpdatedMillis) > passiveSignalMaxAgeSeconds * 1000L
    }

    fun isActiveSpeedStale(lastUpdatedMillis: Long?, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (lastUpdatedMillis == null) return false
        return (nowMillis - lastUpdatedMillis) > activeSpeedMaxAgeSeconds * 1000L
    }

    fun isDiagnosticsStale(lastUpdatedMillis: Long?, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (lastUpdatedMillis == null) return false
        return (nowMillis - lastUpdatedMillis) > diagnosticsMaxAgeSeconds * 1000L
    }
}

data class MetricGroupTimestamps(
    val wifiUpdatedAtMillis: Long? = null,
    val cellularUpdatedAtMillis: Long? = null,
    val speedUpdatedAtMillis: Long? = null,
    val diagnosticsUpdatedAtMillis: Long? = null
)

/**
 * Spec Section 26.10 & 26.11: Combined live monitoring state with independent metric-group
 * timestamps and explicit separation between passive observations and active HTTP transfers.
 */
data class LiveNetworkSnapshot(
    val capturedAtMillis: Long = System.currentTimeMillis(),
    val monitoringState: MonitoringState = MonitoringState.STOPPED,
    val network: NetworkSnapshot = NetworkSnapshot(),
    val lastActualDownloadMbps: Double? = null,
    val lastActualUploadMbps: Double? = null,
    val lastActualPingMs: Double? = null,
    val lastActualJitterMs: Double? = null,
    val lastActualPacketLossPercent: Double? = null,
    val lastSpeedEndpointLabel: String? = null,
    val lastSpeedTransport: NetworkTransport? = null,
    val lastSpeedAttemptFailed: Boolean = false,
    val lastSpeedFailureReason: String? = null,
    val timestamps: MetricGroupTimestamps = MetricGroupTimestamps(),
    val isPassiveObservation: Boolean = true,
    val activeTestId: String? = null,
    val pauseOrBlockReason: String? = null
) {
    val hasAnyActualObservation: Boolean
        get() = network.wifiRssiDbm != null ||
            network.primaryCellularDbm != null ||
            lastActualDownloadMbps != null ||
            lastActualUploadMbps != null ||
            lastActualPingMs != null ||
            network.isOnline
}

/**
 * Spec Section 26.9: Pure safeguard evaluator for active speed cycles so tests can verify
 * battery, screen, mobile data, and metered network protection deterministically.
 */
object ActiveMonitoringSafeguards {
    fun evaluateSkipReason(
        config: MonitoringConfig,
        snapshot: NetworkSnapshot,
        batteryPercent: Int?,
        isScreenInteractive: Boolean
    ): String? {
        if (!snapshot.isOnline) {
            return "Skipped active test: no active internet-capable network."
        }
        if (config.pauseWhenScreenIsOff && !isScreenInteractive) {
            return "Paused active test while screen is off."
        }
        if (config.pauseWhenBatteryIsLow && batteryPercent != null && batteryPercent <= config.lowBatteryThresholdPercent) {
            return "Paused active test: battery is at $batteryPercent% (threshold ${config.lowBatteryThresholdPercent}%)."
        }
        if (snapshot.transport == NetworkTransport.CELLULAR && !config.allowMobileData) {
            return "Skipped active test on mobile data (Wi-Fi only safeguard enabled)."
        }
        if (snapshot.isMetered && !config.allowMeteredNetwork) {
            return "Skipped active test on metered network (metered protection enabled)."
        }
        if (!config.runPingTests && !config.runDownloadTests && !config.runUploadTests) {
            return "All active speed test phases are disabled in settings."
        }
        return null
    }
}

enum class SignalFluctuationSeries(val label: String) {
    ALL("All"),
    WIFI("Wi-Fi"),
    CELLULAR("Cellular")
}

data class SignalFluctuationSummary(
    val sampleCount: Int = 0,
    val latestDbm: Int? = null,
    val minDbm: Int? = null,
    val maxDbm: Int? = null,
    val avgDbm: Double? = null,
    val fluctuationSwingDb: Int? = null
) {
    val stabilityLabel: String
        get() = when {
            fluctuationSwingDb == null -> "Collecting"
            fluctuationSwingDb <= 4 -> "Steady (Δ${fluctuationSwingDb} dB)"
            fluctuationSwingDb <= 10 -> "Moderate (Δ${fluctuationSwingDb} dB)"
            else -> "Fluctuating (Δ${fluctuationSwingDb} dB)"
        }
}

/**
 * Pure helper for filtering and summarizing real signal fluctuation observations
 * over a rolling 10-minute time window without fabricating missing samples.
 */
object SignalFluctuationAnalytics {
    const val TEN_MINUTES_MILLIS: Long = 10L * 60L * 1000L

    fun filterLastTenMinutes(
        points: List<LiveMeasurementPoint>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<LiveMeasurementPoint> {
        val cutoff = nowMillis - TEN_MINUTES_MILLIS
        return points
            .asSequence()
            .filter { pt ->
                pt.timestampMillis in cutoff..nowMillis &&
                    (pt.wifiRssiDbm != null || pt.cellularSignalDbm != null || pt.source == LivePointSource.FAILED_ATTEMPT)
            }
            .sortedBy { it.timestampMillis }
            .toList()
    }

    fun summarize(
        points: List<LiveMeasurementPoint>,
        series: SignalFluctuationSeries,
        nowMillis: Long = System.currentTimeMillis()
    ): SignalFluctuationSummary {
        val windowed = filterLastTenMinutes(points, nowMillis)
        val values = windowed.mapNotNull { pt ->
            if (pt.source == LivePointSource.FAILED_ATTEMPT) null
            else when (series) {
                SignalFluctuationSeries.WIFI -> pt.wifiRssiDbm
                SignalFluctuationSeries.CELLULAR -> pt.cellularSignalDbm
                SignalFluctuationSeries.ALL -> pt.wifiRssiDbm ?: pt.cellularSignalDbm
            }
        }
        if (values.isEmpty()) return SignalFluctuationSummary()
        val minVal = values.min()
        val maxVal = values.max()
        return SignalFluctuationSummary(
            sampleCount = values.size,
            latestDbm = values.last(),
            minDbm = minVal,
            maxDbm = maxVal,
            avgDbm = values.average(),
            fluctuationSwingDb = maxVal - minVal
        )
    }
}
