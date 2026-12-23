package com.example.overlay

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.data.local.NetworkTransport
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalQuality
import com.example.data.telemetry.classifyWifiRssi
import com.example.monitoring.ConnectionStatus
import com.example.monitoring.InternetAvailability
import com.example.monitoring.LiveStabilityStatus
import com.example.monitoring.Phase1EngineStatus
import com.example.monitoring.Phase1Formatters
import com.example.monitoring.Phase1MonitoringState

/**
 * Pure state resolver & Android overlay permission helper for Phase 11.
 * Shares HAN's single authoritative [Phase1MonitoringState] + [NetworkSnapshot].
 */
object OverlayStateResolver {

    fun checkPermission(context: Context): OverlayPermissionStatus {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (Settings.canDrawOverlays(context)) {
                OverlayPermissionStatus.GRANTED
            } else {
                OverlayPermissionStatus.DENIED
            }
        } else {
            OverlayPermissionStatus.GRANTED
        }
    }

    fun openOverlayPermissionSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        val pkgUri = Uri.parse("package:${context.packageName}")
        val overlayIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatching {
            context.startActivity(overlayIntent)
            true
        }.getOrDefault(false)
        if (opened) return true

        val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(detailsIntent)
            true
        }.getOrDefault(false)
    }

    fun resolve(
        phase1State: Phase1MonitoringState,
        snapshot: NetworkSnapshot,
        isOverlayEnabled: Boolean,
        isOverlayVisible: Boolean,
        isUsingNotificationFallback: Boolean,
        permissionStatus: OverlayPermissionStatus
    ): OverlayUiSnapshot {
        val isMonitoringActive = phase1State.engineStatus == Phase1EngineStatus.ACTIVE ||
            phase1State.engineStatus == Phase1EngineStatus.BACKGROUND

        val conn = phase1State.connectionState
        val isConnected = conn.status == ConnectionStatus.CONNECTED ||
            (phase1State.engineStatus == Phase1EngineStatus.STOPPED && snapshot.isOnline)
        val effectiveInternet = if (phase1State.activeSessionId != null || isMonitoringActive) {
            conn.internetAvailability
        } else {
            when {
                snapshot.isValidated -> InternetAvailability.VALIDATED
                snapshot.isOnline -> InternetAvailability.NOT_VALIDATED
                else -> InternetAvailability.NO_INTERNET
            }
        }

        val transport = if (conn.transport != NetworkTransport.NONE) conn.transport else snapshot.transport
        val isWifi = transport == NetworkTransport.WIFI
        val isMobile = transport == NetworkTransport.CELLULAR
        val connectionTypeLabel = when (transport) {
            NetworkTransport.WIFI -> "Wi-Fi"
            NetworkTransport.CELLULAR -> "Mobile"
            NetworkTransport.ETHERNET -> "Ethernet"
            NetworkTransport.VPN -> "VPN"
            NetworkTransport.BLUETOOTH -> "Bluetooth"
            NetworkTransport.NONE -> "Offline"
            NetworkTransport.UNKNOWN -> snapshot.activeTransport.ifBlank { "Network" }
        }

        val wifiQuality = classifyWifiRssi(snapshot.wifiRssiDbm)
        val cellularQuality = snapshot.cellularQuality
        val isWeakSignal = when (transport) {
            NetworkTransport.WIFI -> wifiQuality == SignalQuality.WEAK || wifiQuality == SignalQuality.POOR
            NetworkTransport.CELLULAR -> cellularQuality == SignalQuality.WEAK || cellularQuality == SignalQuality.POOR
            else -> false
        }
        val isUnstable = phase1State.stability.status == LiveStabilityStatus.UNSTABLE ||
            phase1State.stability.status == LiveStabilityStatus.POOR ||
            snapshot.isWifiReconnecting ||
            snapshot.isCaptivePortal ||
            (isConnected && effectiveInternet == InternetAvailability.NOT_VALIDATED)

        val visualState = when {
            !isMonitoringActive -> OverlayVisualState.MONITORING_OFF
            !isConnected || effectiveInternet == InternetAvailability.NO_INTERNET ->
                OverlayVisualState.DISCONNECTED
            isUnstable -> OverlayVisualState.UNSTABLE
            isWeakSignal -> OverlayVisualState.WEAK_SIGNAL
            else -> OverlayVisualState.CONNECTED
        }

        // Never present stale speed values as current when disconnected or monitoring is off
        val showLiveRates = visualState != OverlayVisualState.DISCONNECTED &&
            visualState != OverlayVisualState.MONITORING_OFF
        val dlDisplay = if (showLiveRates && phase1State.trafficRate.isDeviceTrafficSupported) {
            phase1State.trafficRate.downloadBytesPerSec?.let {
                Phase1Formatters.formatBytesPerSecond(it, isSupported = true)
            } ?: "Unavailable"
        } else {
            "Unavailable"
        }
        val ulDisplay = if (showLiveRates && phase1State.trafficRate.isDeviceTrafficSupported) {
            phase1State.trafficRate.uploadBytesPerSec?.let {
                Phase1Formatters.formatBytesPerSecond(it, isSupported = true)
            } ?: "Unavailable"
        } else {
            "Unavailable"
        }

        val signalDisplay = when (transport) {
            NetworkTransport.WIFI -> snapshot.wifiRssiDbm?.let { "$it dBm (${wifiQuality.label})" } ?: "Unavailable"
            NetworkTransport.CELLULAR -> snapshot.primaryCellularDbm?.let { "$it dBm (${cellularQuality.label})" } ?: "Unavailable"
            else -> "Unavailable"
        }

        val internetLabel = when {
            snapshot.isCaptivePortal -> "Sign-in Required"
            !isConnected || effectiveInternet == InternetAvailability.NO_INTERNET -> "No Internet"
            effectiveInternet == InternetAvailability.VALIDATED -> "Internet Available"
            effectiveInternet == InternetAvailability.NOT_VALIDATED -> "Not Validated"
            else -> "Unknown"
        }

        val healthStatusLabel = when (visualState) {
            OverlayVisualState.CONNECTED -> "Healthy"
            OverlayVisualState.DISCONNECTED -> "No Internet"
            OverlayVisualState.WEAK_SIGNAL -> "Weak Signal"
            OverlayVisualState.UNSTABLE -> if (snapshot.isCaptivePortal) "Captive Portal" else "Unstable"
            OverlayVisualState.MONITORING_OFF -> "Monitoring Off"
        }

        val compactStatusText = when (visualState) {
            OverlayVisualState.CONNECTED -> if (dlDisplay == "Unavailable") "Unavailable" else "↓ $dlDisplay"
            OverlayVisualState.DISCONNECTED -> "No Internet"
            OverlayVisualState.WEAK_SIGNAL -> "Weak Signal"
            OverlayVisualState.UNSTABLE -> "Unstable"
            OverlayVisualState.MONITORING_OFF -> "Monitoring Off"
        }

        return OverlayUiSnapshot(
            visualState = visualState,
            connectionTypeLabel = connectionTypeLabel,
            isWifi = isWifi,
            isMobile = isMobile,
            compactStatusText = compactStatusText,
            downloadDisplay = dlDisplay,
            uploadDisplay = ulDisplay,
            signalDisplay = signalDisplay,
            internetLabel = internetLabel,
            healthStatusLabel = healthStatusLabel,
            isMonitoringActive = isMonitoringActive,
            isOverlayEnabled = isOverlayEnabled,
            isOverlayVisible = isOverlayVisible,
            isUsingNotificationFallback = isUsingNotificationFallback,
            permissionStatus = permissionStatus
        )
    }
}
