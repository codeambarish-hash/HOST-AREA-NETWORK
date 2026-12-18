package com.example.widget

import android.content.Context
import com.example.data.local.NetworkTransport
import com.example.data.local.room.HanDiagnosticsRepository
import com.example.data.telemetry.CellularRadioState
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalQuality
import com.example.data.telemetry.classifyWifiRssi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class WidgetStatusTone {
    ONLINE,
    WEAK,
    OFFLINE,
    TESTING
}

data class WidgetStatusInfo(
    val key: String,
    val label: String,
    val tone: WidgetStatusTone
)

data class HanWidgetState(
    val status: WidgetStatusInfo,
    val isOnline: Boolean,
    val isValidated: Boolean,
    val networkTypeLabel: String,
    val networkName: String,
    // Live device traffic rate (strictly separated from speed test results)
    val liveDownloadMbps: Double?,
    val liveUploadMbps: Double?,
    val isTrafficSupported: Boolean,
    // Real signal strength metrics
    val wifiSignalDbm: Int?,
    val cellularSignalLabel: String?,
    val cellularSignalDbm: Int?,
    val primarySignalText: String,
    // Recent ping (from Room speed test / diagnostic if available)
    val recentPingMs: Double?,
    // Last completed 8-second speed test (strictly from Room speed_tests)
    val lastTestDownloadMbps: Double?,
    val lastTestUploadMbps: Double?,
    val lastTestPingMs: Double?,
    val lastTestTimestampMillis: Long?,
    val lastTestNetworkType: String?,
    val speedTestStatusMessage: String?,
    val isSpeedTestRunning: Boolean,
    // Speedometer observed peak to keep auto-scaling sensible across refreshes
    val observedMaxMbps: Double,
    val lastUpdatedMillis: Long
)

object SpeedometerScale {
    private val STANDARD_SCALES = listOf(10.0, 50.0, 100.0, 250.0, 500.0, 1000.0, 2500.0, 5000.0)

    /**
     * Auto-scales the semicircular dial maximum cleanly to sensible steps
     * (0–10, 0–50, 0–100, 0–250, 0–500, 0–1000+) while keeping headroom so the needle never clips.
     */
    fun resolveMaxMbps(currentMbps: Double?, historicalObservedMbps: Double = 0.0): Double {
        val peak = maxOf(currentMbps ?: 0.0, historicalObservedMbps, 0.0)
        if (peak <= 0.0) return 10.0
        val padded = peak * 1.15
        for (scale in STANDARD_SCALES) {
            if (padded <= scale) return scale
        }
        val roundedUp = kotlin.math.ceil(padded / 1000.0) * 1000.0
        return roundedUp.coerceAtLeast(1000.0)
    }
}

object WidgetStatusFormatter {

    /**
     * Evaluates genuine Android connectivity/radio telemetry into short widget status strings.
     * Never reports "No Wi-Fi signal" or "No mobile signal" solely due to missing permissions.
     */
    fun evaluateStatus(snapshot: NetworkSnapshot, isSpeedTestRunning: Boolean = false): WidgetStatusInfo {
        if (isSpeedTestRunning) {
            return WidgetStatusInfo("testing", "Testing…", WidgetStatusTone.TESTING)
        }
        if (snapshot.isAirplaneModeOn && !snapshot.isOnline) {
            return WidgetStatusInfo("airplane_on", "Airplane Mode on", WidgetStatusTone.OFFLINE)
        }
        if (snapshot.isWifiReconnecting || (snapshot.isCellularSearching && !snapshot.isOnline)) {
            return WidgetStatusInfo("reconnecting", "Reconnecting", WidgetStatusTone.WEAK)
        }
        if (!snapshot.isOnline || snapshot.transport == NetworkTransport.NONE) {
            return when {
                snapshot.wifiConnected -> WidgetStatusInfo("no_internet", "No internet", WidgetStatusTone.OFFLINE)
                snapshot.isWifiEnabled && snapshot.isCellularOutOfService ->
                    WidgetStatusInfo("no_mobile_signal", "No mobile signal", WidgetStatusTone.OFFLINE)
                snapshot.hasTelephonyHardware && snapshot.cellularState == CellularRadioState.NO_SIM && !snapshot.isWifiEnabled ->
                    WidgetStatusInfo("network_unavailable", "Network unavailable", WidgetStatusTone.OFFLINE)
                snapshot.isCellularOutOfService && !snapshot.isWifiEnabled ->
                    WidgetStatusInfo("no_mobile_signal", "No mobile signal", WidgetStatusTone.OFFLINE)
                !snapshot.isWifiEnabled && snapshot.isMobileDataEnabled == false ->
                    WidgetStatusInfo("no_internet", "No internet", WidgetStatusTone.OFFLINE)
                else -> WidgetStatusInfo("no_internet", "No internet", WidgetStatusTone.OFFLINE)
            }
        }

        // Online transport active
        if (snapshot.transport == NetworkTransport.WIFI) {
            if (snapshot.wifiRssiDbm == null && snapshot.wifiStatus == com.example.data.local.MetricStatus.UNAVAILABLE) {
                return WidgetStatusInfo("wifi_no_signal", "No Wi-Fi signal", WidgetStatusTone.OFFLINE)
            }
            val q = classifyWifiRssi(snapshot.wifiRssiDbm)
            if (q == SignalQuality.WEAK || q == SignalQuality.POOR) {
                return WidgetStatusInfo("weak_wifi", "Weak signal", WidgetStatusTone.WEAK)
            }
        } else if (snapshot.transport == NetworkTransport.CELLULAR) {
            if (snapshot.isCellularOutOfService) {
                return WidgetStatusInfo("no_mobile_signal", "No mobile signal", WidgetStatusTone.OFFLINE)
            }
            val q = snapshot.cellularQuality
            if (q == SignalQuality.WEAK || q == SignalQuality.POOR) {
                return WidgetStatusInfo("weak_mobile", "Weak signal", WidgetStatusTone.WEAK)
            }
        }

        return if (snapshot.isValidated) {
            WidgetStatusInfo("online", "Online", WidgetStatusTone.ONLINE)
        } else {
            WidgetStatusInfo("connected_no_internet", "No internet", WidgetStatusTone.WEAK)
        }
    }

    fun formatTrafficRate(mbps: Double?, isSupported: Boolean, compact: Boolean = false): String {
        if (!isSupported || mbps == null) {
            return if (compact) "--" else "Speed unavailable"
        }
        return formatMbpsNumber(mbps) + " Mbps"
    }

    fun formatMbpsNumber(mbps: Double?): String {
        if (mbps == null || !mbps.isFinite() || mbps < 0.0) return "--"
        return when {
            mbps == 0.0 -> "0"
            mbps < 0.01 -> "0"
            mbps < 10.0 -> String.format(Locale.US, "%.2f", mbps).trimEnd('0').trimEnd('.')
            mbps < 100.0 -> String.format(Locale.US, "%.1f", mbps).trimEnd('0').trimEnd('.')
            else -> String.format(Locale.US, "%.0f", mbps)
        }
    }

    fun formatSpeedTestValue(mbps: Double?): String {
        if (mbps == null || !mbps.isFinite() || mbps < 0.0) return "--"
        return String.format(Locale.US, "%.1f Mbps", mbps)
    }

    fun formatPing(pingMs: Double?): String {
        if (pingMs == null || !pingMs.isFinite() || pingMs < 0.0) return "--"
        return String.format(Locale.US, "%.0f ms", pingMs)
    }

    fun formatTimestamp(millis: Long?): String {
        if (millis == null || millis <= 0L) return "Never"
        val now = System.currentTimeMillis()
        val sdf = if (now - millis < 20L * 60L * 60L * 1000L) {
            SimpleDateFormat("HH:mm", Locale.getDefault())
        } else {
            SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        }
        return sdf.format(Date(millis))
    }

    fun formatTimestampWithSeconds(millis: Long): String {
        return SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(millis))
    }

    fun buildNetworkTypeLabel(snapshot: NetworkSnapshot): String = when (snapshot.transport) {
        NetworkTransport.WIFI -> snapshot.wifiStandard ?: "Wi-Fi"
        NetworkTransport.CELLULAR -> snapshot.cellularType ?: "Mobile Data"
        NetworkTransport.ETHERNET -> "Ethernet"
        NetworkTransport.VPN -> "VPN"
        NetworkTransport.BLUETOOTH -> "Bluetooth"
        NetworkTransport.NONE -> "Offline"
        NetworkTransport.UNKNOWN -> HanDiagnosticsRepository.normalizeNetworkType(snapshot.transport)
    }

    fun buildPrimarySignalText(snapshot: NetworkSnapshot): String = when (snapshot.transport) {
        NetworkTransport.WIFI -> snapshot.wifiRssiDbm?.let { "$it dBm" } ?: "--"
        NetworkTransport.CELLULAR -> when {
            snapshot.nrSsRsrpDbm != null -> "${snapshot.nrSsRsrpDbm} dBm"
            snapshot.lteRsrpDbm != null -> "${snapshot.lteRsrpDbm} dBm"
            snapshot.cellularGenericDbm != null -> "${snapshot.cellularGenericDbm} dBm"
            snapshot.cellularLevel != null -> "Lvl ${snapshot.cellularLevel}/4"
            else -> "--"
        }
        NetworkTransport.ETHERNET -> "Wired"
        else -> snapshot.wifiRssiDbm?.let { "$it dBm" }
            ?: snapshot.primaryCellularDbm?.let { "$it dBm" }
            ?: "--"
    }

    fun buildCellularLabel(snapshot: NetworkSnapshot): String? {
        if (snapshot.cellularState == CellularRadioState.NO_TELEPHONY_HARDWARE) return "N/A"
        if (snapshot.cellularState == CellularRadioState.AIRPLANE_MODE) return "Off"
        if (snapshot.cellularState == CellularRadioState.NO_SIM) return "No SIM"
        return when {
            snapshot.nrSsRsrpDbm != null -> "${snapshot.nrSsRsrpDbm} dBm (5G)"
            snapshot.lteRsrpDbm != null -> "${snapshot.lteRsrpDbm} dBm (LTE)"
            snapshot.cellularGenericDbm != null -> "${snapshot.cellularGenericDbm} dBm"
            snapshot.cellularLevel != null -> "Level ${snapshot.cellularLevel}/4"
            else -> null
        }
    }
}

class HanWidgetPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var isSpeedTestRunning: Boolean
        get() = prefs.getBoolean(KEY_TEST_RUNNING, false)
        set(value) { prefs.edit().putBoolean(KEY_TEST_RUNNING, value).apply() }

    var lastSpeedTestStatusMessage: String?
        get() = prefs.getString(KEY_TEST_STATUS_MSG, null)
        set(value) { prefs.edit().putString(KEY_TEST_STATUS_MSG, value).apply() }

    var observedMaxMbps: Double
        get() = prefs.getFloat(KEY_OBSERVED_MAX_MBPS, 0f).toDouble()
        set(value) { prefs.edit().putFloat(KEY_OBSERVED_MAX_MBPS, value.toFloat()).apply() }

    var lastNotifiedConditionKey: String?
        get() = prefs.getString(KEY_LAST_CONDITION_KEY, null)
        set(value) { prefs.edit().putString(KEY_LAST_CONDITION_KEY, value).apply() }

    var wasOffline: Boolean
        get() = prefs.getBoolean(KEY_WAS_OFFLINE, false)
        set(value) { prefs.edit().putBoolean(KEY_WAS_OFFLINE, value).apply() }

    var lastSpeedTestFeedbackMillis: Long
        get() = prefs.getLong(KEY_TEST_FEEDBACK_TS, 0L)
        set(value) { prefs.edit().putLong(KEY_TEST_FEEDBACK_TS, value).apply() }

    companion object {
        private const val PREFS_NAME = "han_widget_state_prefs"
        private const val KEY_TEST_RUNNING = "speed_test_running"
        private const val KEY_TEST_STATUS_MSG = "speed_test_status_msg"
        private const val KEY_OBSERVED_MAX_MBPS = "observed_max_mbps"
        private const val KEY_LAST_CONDITION_KEY = "last_condition_key"
        private const val KEY_WAS_OFFLINE = "was_offline"
        private const val KEY_TEST_FEEDBACK_TS = "test_feedback_ts"
    }
}
