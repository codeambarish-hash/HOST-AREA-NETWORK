package com.example.data.telemetry

import com.example.data.local.MetricStatus
import com.example.data.local.NetworkTransport
import com.example.ui.components.FeedbackType

/**
 * Single minimalist notification emitted by [NetworkStatusNotificationTracker].
 */
data class NetworkStatusAlert(
    val key: String,
    val message: String,
    val type: FeedbackType
)

/**
 * Stateful, Android-API-backed notification evaluator for HAN.
 *
 * Guarantees:
 * - Never claims "No Wi-Fi signal" or "No mobile signal" when a metric is merely unsupported
 *   or permission is missing.
 * - Cleanly distinguishes no signal, weak signal, no internet, Airplane Mode, SIM absent,
 *   searching/reconnecting, and unavailable metrics.
 * - Never repeats the same notification while the condition remains unchanged.
 * - Emits "Connection restored" (green) only when connectivity genuinely returns from offline.
 */
class NetworkStatusNotificationTracker {

    private var previousSnapshot: NetworkSnapshot? = null
    private var lastConditionKey: String? = null
    private var wasOffline: Boolean = false

    fun reset() {
        previousSnapshot = null
        lastConditionKey = null
        wasOffline = false
    }

    /**
     * Evaluates a newly captured [NetworkSnapshot] and returns a [NetworkStatusAlert]
     * only when a meaningful network or signal condition changes.
     */
    fun evaluateTransition(current: NetworkSnapshot): NetworkStatusAlert? {
        val prev = previousSnapshot
        previousSnapshot = current

        val isEffectivelyOnline = current.isOnline && current.transport != NetworkTransport.NONE

        // 1. Recovery detection: genuinely restored from offline
        if (wasOffline && isEffectivelyOnline && current.isValidated) {
            wasOffline = false
            return emitIfChanged(
                NetworkStatusAlert(
                    key = "CONNECTION_RESTORED",
                    message = "Connection restored",
                    type = FeedbackType.SUCCESS
                )
            )
        }

        // First observation on startup: seed baseline and only surface genuine blocking states
        if (prev == null) {
            if (!isEffectivelyOnline) {
                wasOffline = true
                val initialAlert = evaluateOfflineCondition(current, prev = null)
                return initialAlert?.let { emitIfChanged(it) }
            }
            if (current.isOnline && !current.isValidated) {
                wasOffline = true
                return emitIfChanged(
                    NetworkStatusAlert("NO_INTERNET", "No internet connection", FeedbackType.ERROR)
                )
            }
            if (current.hasTelephonyHardware && current.cellularState == CellularRadioState.NO_SIM && !current.isAirplaneModeOn) {
                return emitIfChanged(
                    NetworkStatusAlert("SIM_NOT_DETECTED", "SIM not detected", FeedbackType.WARNING)
                )
            }
            return null
        }

        // 2. Active Wi-Fi disconnection transition
        if (prev.wifiConnected && !current.wifiConnected) {
            if (current.isAirplaneModeOn) {
                wasOffline = true
                return emitIfChanged(
                    NetworkStatusAlert("AIRPLANE_MODE", "Airplane Mode is on", FeedbackType.WARNING)
                )
            }
            if (!isEffectivelyOnline) {
                wasOffline = true
            }
            return emitIfChanged(
                NetworkStatusAlert("WIFI_DISCONNECTED", "Wi-Fi disconnected", FeedbackType.WARNING)
            )
        }

        // 3. Transitioned from offline to reconnecting / searching
        if (!isEffectivelyOnline) {
            wasOffline = true
            val offlineAlert = evaluateOfflineCondition(current, prev)
            return offlineAlert?.let { emitIfChanged(it) }
        }

        // 4. Connected to a network interface, but internet is not validated yet
        if (!current.isValidated) {
            val alert = if (wasOffline) {
                NetworkStatusAlert("RECONNECTING", "Reconnecting...", FeedbackType.INFO)
            } else {
                wasOffline = true
                NetworkStatusAlert("NO_INTERNET", "No internet connection", FeedbackType.ERROR)
            }
            return emitIfChanged(alert)
        }

        // 5. Device is online and validated -> check genuine signal quality alerts
        //    (Strictly NEVER emit no-signal if permission is missing or metric is unsupported!)
        val signalAlert = evaluateActiveSignalCondition(current)
        if (signalAlert != null) {
            return emitIfChanged(signalAlert)
        }

        // 6. SIM removed while on Wi-Fi (genuine hardware SIM_STATE_ABSENT)
        if (current.hasTelephonyHardware &&
            current.cellularState == CellularRadioState.NO_SIM &&
            prev.cellularState != CellularRadioState.NO_SIM &&
            !current.isAirplaneModeOn
        ) {
            return emitIfChanged(
                NetworkStatusAlert("SIM_NOT_DETECTED", "SIM not detected", FeedbackType.WARNING)
            )
        }

        // Condition cleared back to healthy normal state; reset dedup key so future regressions notify
        if (lastConditionKey != null && lastConditionKey != "CONNECTION_RESTORED") {
            lastConditionKey = null
        }
        return null
    }

    private fun evaluateOfflineCondition(
        current: NetworkSnapshot,
        prev: NetworkSnapshot?
    ): NetworkStatusAlert? {
        return when {
            current.isAirplaneModeOn -> NetworkStatusAlert(
                key = "AIRPLANE_MODE",
                message = "Airplane Mode is on",
                type = FeedbackType.WARNING
            )
            current.isWifiReconnecting -> NetworkStatusAlert(
                key = "RECONNECTING",
                message = "Reconnecting...",
                type = FeedbackType.INFO
            )
            current.isCellularSearching -> NetworkStatusAlert(
                key = "SEARCHING_NETWORK",
                message = "Searching for network...",
                type = FeedbackType.INFO
            )
            current.hasTelephonyHardware &&
                current.cellularState == CellularRadioState.NO_SIM &&
                !current.wifiConnected -> NetworkStatusAlert(
                key = "SIM_NOT_DETECTED",
                message = "SIM not detected",
                type = FeedbackType.WARNING
            )
            current.hasTelephonyHardware &&
                current.isMobileDataEnabled == false &&
                !current.wifiConnected &&
                (prev == null || prev.isOnline || prev.isMobileDataEnabled != false) -> NetworkStatusAlert(
                key = "MOBILE_DATA_OFF",
                message = "Mobile data is off",
                type = FeedbackType.WARNING
            )
            current.hasTelephonyHardware &&
                current.isCellularOutOfService &&
                !current.wifiConnected &&
                current.cellularState != CellularRadioState.PERMISSION_DENIED -> NetworkStatusAlert(
                key = "NO_MOBILE_SIGNAL",
                message = "No mobile signal",
                type = FeedbackType.ERROR
            )
            current.wifiConnected -> NetworkStatusAlert(
                key = "NO_INTERNET",
                message = "No internet connection",
                type = FeedbackType.ERROR
            )
            else -> NetworkStatusAlert(
                key = "NO_INTERNET",
                message = "No internet connection",
                type = FeedbackType.ERROR
            )
        }
    }

    private fun evaluateActiveSignalCondition(current: NetworkSnapshot): NetworkStatusAlert? {
        // Active Wi-Fi signal checks (ONLY when Wi-Fi RSSI is genuinely measured)
        if (current.transport == NetworkTransport.WIFI && current.wifiConnected) {
            val rssi = current.wifiRssiDbm
            if (rssi != null && current.wifiStatus == MetricStatus.ACTUAL) {
                return when {
                    rssi <= -95 -> NetworkStatusAlert(
                        key = "NO_WIFI_SIGNAL",
                        message = "No Wi-Fi signal",
                        type = FeedbackType.ERROR
                    )
                    rssi <= -75 -> NetworkStatusAlert(
                        key = "WEAK_WIFI_SIGNAL",
                        message = "Weak Wi-Fi signal",
                        type = FeedbackType.WARNING
                    )
                    else -> null
                }
            }
            return null
        }

        // Active Cellular signal checks (ONLY when telephony hardware & permissions provide actual radio state)
        if (current.transport == NetworkTransport.CELLULAR &&
            current.hasTelephonyHardware &&
            current.cellularState != CellularRadioState.PERMISSION_DENIED &&
            current.cellularState != CellularRadioState.NO_TELEPHONY_HARDWARE &&
            current.cellularState != CellularRadioState.NO_SIM &&
            current.cellularState != CellularRadioState.AIRPLANE_MODE
        ) {
            if (current.isCellularOutOfService) {
                return NetworkStatusAlert(
                    key = "NO_MOBILE_SIGNAL",
                    message = "No mobile signal",
                    type = FeedbackType.ERROR
                )
            }
            if (current.cellularStatus == MetricStatus.ACTUAL) {
                val quality = current.cellularQuality
                if (current.cellularLevel == 0 && current.primaryCellularDbm == null) {
                    return NetworkStatusAlert(
                        key = "NO_MOBILE_SIGNAL",
                        message = "No mobile signal",
                        type = FeedbackType.ERROR
                    )
                }
                if (quality == SignalQuality.WEAK || quality == SignalQuality.POOR) {
                    return NetworkStatusAlert(
                        key = "WEAK_MOBILE_SIGNAL",
                        message = "Weak mobile signal",
                        type = FeedbackType.WARNING
                    )
                }
            }
        }

        return null
    }

    private fun emitIfChanged(alert: NetworkStatusAlert): NetworkStatusAlert? {
        if (lastConditionKey == alert.key) return null
        lastConditionKey = alert.key
        return alert
    }

    companion object {
        /**
         * Explicit user refresh on Dashboard / general screens.
         */
        fun evaluateGeneralRefresh(snapshot: NetworkSnapshot): NetworkStatusAlert = when {
            snapshot.isAirplaneModeOn && !snapshot.isOnline ->
                NetworkStatusAlert("REFRESH_AIRPLANE", "Airplane Mode is on", FeedbackType.WARNING)
            !snapshot.isOnline ->
                NetworkStatusAlert("REFRESH_OFFLINE", "No internet connection", FeedbackType.ERROR)
            snapshot.transport == NetworkTransport.WIFI && snapshot.wifiRssiDbm == null ->
                NetworkStatusAlert("REFRESH_SIG_UNAVAIL", "Signal unavailable", FeedbackType.INFO)
            snapshot.transport == NetworkTransport.CELLULAR &&
                snapshot.cellularStatus == MetricStatus.PERMISSION_DENIED ->
                NetworkStatusAlert("REFRESH_PERM", "Permission required", FeedbackType.WARNING)
            snapshot.transport == NetworkTransport.CELLULAR &&
                snapshot.primaryCellularDbm == null && snapshot.cellularLevel == null ->
                NetworkStatusAlert("REFRESH_SIG_UNAVAIL", "Signal unavailable", FeedbackType.INFO)
            else ->
                NetworkStatusAlert("REFRESH_OK", "Signal refreshed", FeedbackType.INFO)
        }

        /**
         * Explicit user refresh on Wi-Fi Analyzer screen.
         * Never claims "No Wi-Fi signal" when permission or location is missing.
         */
        fun evaluateWifiRefresh(snapshot: NetworkSnapshot): NetworkStatusAlert = when {
            snapshot.isAirplaneModeOn && !snapshot.wifiConnected ->
                NetworkStatusAlert("WIFI_AIRPLANE", "Airplane Mode is on", FeedbackType.WARNING)
            !snapshot.hasLocationPermission ->
                NetworkStatusAlert("WIFI_PERM", "Permission required", FeedbackType.WARNING)
            !snapshot.isLocationServicesEnabled ->
                NetworkStatusAlert("WIFI_LOC_OFF", "Location is off", FeedbackType.WARNING)
            !snapshot.isWifiEnabled ->
                NetworkStatusAlert("WIFI_DISCONNECTED", "Wi-Fi disconnected", FeedbackType.WARNING)
            !snapshot.wifiScanAvailable ->
                NetworkStatusAlert("WIFI_SCAN_UNAVAIL", "Wi-Fi scan unavailable", FeedbackType.WARNING)
            !snapshot.wifiConnected && snapshot.nearbyWifiNetworks.isEmpty() ->
                NetworkStatusAlert("WIFI_NONE", "Wi-Fi disconnected", FeedbackType.WARNING)
            snapshot.wifiConnected && snapshot.wifiRssiDbm == null ->
                NetworkStatusAlert("WIFI_SIG_UNAVAIL", "Signal unavailable", FeedbackType.INFO)
            snapshot.wifiConnected && (snapshot.wifiRssiDbm ?: 0) <= -95 ->
                NetworkStatusAlert("WIFI_NO_SIG", "No Wi-Fi signal", FeedbackType.ERROR)
            snapshot.wifiConnected && (snapshot.wifiRssiDbm ?: 0) <= -75 ->
                NetworkStatusAlert("WIFI_WEAK", "Weak Wi-Fi signal", FeedbackType.WARNING)
            else ->
                NetworkStatusAlert("WIFI_OK", "Signal refreshed", FeedbackType.SUCCESS)
        }

        /**
         * Explicit user refresh on Mobile Signal screen.
         * Never claims "No mobile signal" when hardware is absent or permission is denied.
         */
        fun evaluateMobileRefresh(snapshot: NetworkSnapshot): NetworkStatusAlert = when {
            !snapshot.hasTelephonyHardware || snapshot.cellularState == CellularRadioState.NO_TELEPHONY_HARDWARE ->
                NetworkStatusAlert("CELL_UNSUPPORTED", "Feature not supported", FeedbackType.INFO)
            snapshot.isAirplaneModeOn || snapshot.cellularState == CellularRadioState.AIRPLANE_MODE ->
                NetworkStatusAlert("CELL_AIRPLANE", "Airplane Mode is on", FeedbackType.WARNING)
            snapshot.cellularState == CellularRadioState.NO_SIM ->
                NetworkStatusAlert("CELL_NO_SIM", "SIM not detected", FeedbackType.WARNING)
            snapshot.cellularState == CellularRadioState.PERMISSION_DENIED ->
                NetworkStatusAlert("CELL_PERM", "Permission required", FeedbackType.WARNING)
            snapshot.isCellularSearching ->
                NetworkStatusAlert("CELL_SEARCH", "Searching for network...", FeedbackType.INFO)
            snapshot.isCellularOutOfService ->
                NetworkStatusAlert("CELL_NO_SIG", "No mobile signal", FeedbackType.ERROR)
            snapshot.isMobileDataEnabled == false && !snapshot.isOnline ->
                NetworkStatusAlert("CELL_DATA_OFF", "Mobile data is off", FeedbackType.WARNING)
            snapshot.primaryCellularDbm == null && snapshot.cellularLevel == null ->
                NetworkStatusAlert("CELL_UNAVAIL", "Signal unavailable", FeedbackType.INFO)
            snapshot.cellularQuality == SignalQuality.WEAK || snapshot.cellularQuality == SignalQuality.POOR ->
                NetworkStatusAlert("CELL_WEAK", "Weak mobile signal", FeedbackType.WARNING)
            else ->
                NetworkStatusAlert("CELL_OK", "Signal refreshed", FeedbackType.SUCCESS)
        }

        /**
         * Maps speed-test domain errors to exact minimalist speed-test notifications.
         */
        fun evaluateSpeedTestError(error: HanError, snapshot: NetworkSnapshot): NetworkStatusAlert = when {
            snapshot.isAirplaneModeOn && !snapshot.isOnline ->
                NetworkStatusAlert("ST_AIRPLANE", "Airplane Mode is on", FeedbackType.WARNING)
            error is HanError.TestInterrupted || error is HanError.Cancelled ->
                NetworkStatusAlert("ST_INTERRUPTED", "Test interrupted", FeedbackType.WARNING)
            error is HanError.ConnectionTooSlow || error is HanError.Timeout ->
                NetworkStatusAlert("ST_SLOW", "Connection too slow", FeedbackType.WARNING)
            error is HanError.NoActiveNetwork ->
                if (!snapshot.isOnline) {
                    NetworkStatusAlert("ST_NO_INTERNET", "No internet connection", FeedbackType.ERROR)
                } else {
                    NetworkStatusAlert("ST_UNAVAIL", "Speed test unavailable", FeedbackType.ERROR)
                }
            error is HanError.EndpointUnavailable ->
                NetworkStatusAlert("ST_UNAVAIL", "Speed test unavailable", FeedbackType.ERROR)
            else ->
                NetworkStatusAlert("ST_FAILED", "Test failed", FeedbackType.ERROR)
        }

        /**
         * Evaluates completed speed-test result for ultra-slow connections vs normal completion.
         */
        fun evaluateSpeedTestSuccess(summary: SpeedTestSummary): NetworkStatusAlert {
            val dl = summary.downloadMbps
            val ul = summary.uploadMbps
            val extremelySlow = (dl != null && dl < 0.5) && (ul == null || ul < 0.5)
            return if (extremelySlow) {
                NetworkStatusAlert("ST_TOO_SLOW", "Connection too slow", FeedbackType.WARNING)
            } else {
                NetworkStatusAlert("ST_COMPLETED", "Test completed", FeedbackType.SUCCESS)
            }
        }
    }
}
