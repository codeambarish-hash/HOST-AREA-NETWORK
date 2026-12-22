package com.example.monitoring

import android.os.SystemClock
import com.example.data.local.NetworkTransport
import com.example.data.local.room.HanDiagnosticsRepository
import com.example.data.telemetry.NetworkSnapshot

/**
 * Pure connection-intelligence observer that translates raw Android [NetworkSnapshot]
 * observations into canonical [NetworkConnectionState] values.
 *
 * Strictly separates physical/transport connectivity (Wi-Fi / Mobile / Ethernet)
 * from validated internet availability so strong Wi-Fi without internet is never
 * misclassified as online.
 */
object NetworkStateObserver {

    fun classify(
        snapshot: NetworkSnapshot,
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime()
    ): NetworkConnectionState {
        val nowMillis = snapshot.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
        val hasInterface = snapshot.transport != NetworkTransport.NONE ||
            snapshot.wifiConnected ||
            snapshot.isOnline

        val resolvedTransport = when {
            snapshot.transport != NetworkTransport.NONE -> snapshot.transport
            snapshot.wifiConnected -> NetworkTransport.WIFI
            else -> NetworkTransport.NONE
        }

        val networkTypeLabel = when (resolvedTransport) {
            NetworkTransport.WIFI -> HanDiagnosticsRepository.NETWORK_TYPE_WIFI
            NetworkTransport.CELLULAR -> HanDiagnosticsRepository.NETWORK_TYPE_MOBILE
            NetworkTransport.ETHERNET -> HanDiagnosticsRepository.NETWORK_TYPE_ETHERNET
            NetworkTransport.VPN -> "VPN"
            NetworkTransport.BLUETOOTH -> "Bluetooth"
            NetworkTransport.UNKNOWN -> "Unknown"
            NetworkTransport.NONE -> HanDiagnosticsRepository.NETWORK_TYPE_NONE
        }

        val status = if (hasInterface && resolvedTransport != NetworkTransport.NONE) {
            ConnectionStatus.CONNECTED
        } else {
            ConnectionStatus.DISCONNECTED
        }

        val internetAvailability = when {
            status == ConnectionStatus.DISCONNECTED -> InternetAvailability.NO_INTERNET
            snapshot.isValidated -> InternetAvailability.VALIDATED
            snapshot.isOnline && !snapshot.isValidated -> InternetAvailability.NOT_VALIDATED
            snapshot.wifiConnected || snapshot.cellularAvailable -> InternetAvailability.NO_INTERNET
            else -> InternetAvailability.UNKNOWN
        }

        return NetworkConnectionState(
            status = status,
            transport = resolvedTransport,
            networkTypeLabel = networkTypeLabel,
            internetAvailability = internetAvailability,
            isMetered = snapshot.isMetered,
            isVpnActive = snapshot.isVpnActive,
            isAirplaneModeOn = snapshot.isAirplaneModeOn,
            timestampMillis = nowMillis,
            elapsedRealtimeMs = elapsedRealtimeMs
        )
    }
}
