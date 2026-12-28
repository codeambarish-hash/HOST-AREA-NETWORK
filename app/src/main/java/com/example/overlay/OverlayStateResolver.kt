package com.example.overlay

import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Log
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

    private const val TAG = "HanOverlayPermission"

    fun checkPermission(context: Context): OverlayPermissionStatus {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return OverlayPermissionStatus.GRANTED
        }
        val canDrawResult = runCatching { Settings.canDrawOverlays(context) }
        if (canDrawResult.isSuccess) {
            return if (canDrawResult.getOrDefault(false)) {
                OverlayPermissionStatus.GRANTED
            } else {
                OverlayPermissionStatus.DENIED
            }
        }
        Log.w(TAG, "Settings.canDrawOverlays threw; checking AppOps", canDrawResult.exceptionOrNull())
        // Only fall back to strict AppOps MODE_ALLOWED when Settings.canDrawOverlays itself failed with an exception.
        return if (isSystemAlertWindowAllowedInAppOps(context)) {
            OverlayPermissionStatus.GRANTED
        } else {
            OverlayPermissionStatus.DENIED
        }
    }

    private fun isSystemAlertWindowAllowedInAppOps(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        return runCatching {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.onFailure {
            Log.w(TAG, "AppOps OPSTR_SYSTEM_ALERT_WINDOW check failed", it)
        }.getOrDefault(false)
    }

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    /**
     * Ordered fallback list for opening overlay permission settings across stock Android 6–16,
     * OEM ROMs (Samsung, Xiaomi, Oppo, Vivo), and emulators.
     *
     * When [forActivityResult] is `true`, `FLAG_ACTIVITY_NEW_TASK` is omitted so
     * `ActivityResultLauncher` waits properly until the user returns from Settings.
     */
    fun buildOverlaySettingsIntents(
        context: Context,
        forActivityResult: Boolean = false
    ): List<Intent> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return emptyList()
        val pkgUri = Uri.fromParts("package", context.packageName, null)
        val addNewTask = !forActivityResult && findActivity(context) == null

        fun Intent.applyTaskFlag(): Intent = apply {
            if (addNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return listOf(
            // 1. Direct per-package "Display over other apps" screen
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri).applyTaskFlag(),
            // 2. General "Display over other apps" list (reliable fallback on Android 11+ & OEM ROMs)
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).applyTaskFlag(),
            // 3. App Info page (also required for Android 13–15+ "Allow restricted settings")
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).applyTaskFlag(),
            // 4. Last-resort system Settings root
            Intent(Settings.ACTION_SETTINGS).applyTaskFlag()
        )
    }

    fun buildAppDetailsIntent(
        context: Context,
        forActivityResult: Boolean = false
    ): Intent {
        val pkgUri = Uri.fromParts("package", context.packageName, null)
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).apply {
            if (!forActivityResult && findActivity(context) == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun openOverlayPermissionSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        val launchContext = findActivity(context) ?: context
        for (intent in buildOverlaySettingsIntents(launchContext)) {
            val opened = runCatching {
                launchContext.startActivity(intent)
                true
            }.onFailure {
                Log.w(TAG, "Failed to launch overlay settings intent: ${intent.action}", it)
            }.getOrDefault(false)
            if (opened) return true
        }
        return false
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
