package com.example.data.telemetry

import com.example.data.local.NetworkTransport
import com.example.data.local.room.HanDiagnosticsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.util.Locale

enum class OptimizationPhase {
    IDLE,
    RUNNING,
    AWAITING_RECONNECT,
    COMPLETED
}

enum class OptimizationActionOutcome(val label: String) {
    COMPLETED("Completed"),
    MANUAL_REQUIRED("Manual Intervention Required"),
    WARNING("Attention Needed"),
    UNAVAILABLE("Unavailable")
}

data class OptimizationActionItem(
    val code: String,
    val title: String,
    val detail: String,
    val outcome: OptimizationActionOutcome
)

data class OptimizationSnapshotSummary(
    val networkType: String,
    val primaryNetworkName: String,
    val connectionStatus: String,
    val wifiSignalDbm: Int?,
    val cellularSignalDbm: Int?,
    val signalQualityLabel: String,
    val capturedAtMillis: Long
) {
    val primarySignalDisplay: String
        get() = when {
            wifiSignalDbm != null && networkType == HanDiagnosticsRepository.NETWORK_TYPE_WIFI ->
                "$wifiSignalDbm dBm (Wi-Fi)"
            cellularSignalDbm != null && networkType == HanDiagnosticsRepository.NETWORK_TYPE_MOBILE ->
                "$cellularSignalDbm dBm (Cellular)"
            wifiSignalDbm != null -> "$wifiSignalDbm dBm (Wi-Fi)"
            cellularSignalDbm != null -> "$cellularSignalDbm dBm (Cellular)"
            else -> "Unavailable"
        }

    companion object {
        fun fromSnapshot(snapshot: NetworkSnapshot, timestampMillis: Long = snapshot.timestampMillis): OptimizationSnapshotSummary =
            OptimizationSnapshotSummary(
                networkType = HanDiagnosticsRepository.normalizeNetworkType(snapshot.transport),
                primaryNetworkName = snapshot.primaryNetworkName,
                connectionStatus = HanDiagnosticsRepository.connectionStatusLabel(snapshot),
                wifiSignalDbm = snapshot.wifiRssiDbm,
                cellularSignalDbm = snapshot.primaryCellularDbm,
                signalQualityLabel = HanDiagnosticsRepository.overallSignalQuality(snapshot).label,
                capturedAtMillis = timestampMillis
            )
    }
}

data class NetworkOptimizationState(
    val phase: OptimizationPhase = OptimizationPhase.IDLE,
    val beforeSnapshot: OptimizationSnapshotSummary? = null,
    val afterSnapshot: OptimizationSnapshotSummary? = null,
    val actionsAttempted: List<OptimizationActionItem> = emptyList(),
    val recommendations: List<String> = emptyList(),
    val airplaneGuideLaunched: Boolean = false,
    val connectivityReturnDetected: Boolean = false,
    val completedAtMillis: Long? = null,
    val savedToRoom: Boolean = false,
    val summaryText: String = ""
) {
    val actionsCompleted: List<OptimizationActionItem>
        get() = actionsAttempted.filter { it.outcome == OptimizationActionOutcome.COMPLETED }

    val actionsRequiringManualIntervention: List<OptimizationActionItem>
        get() = actionsAttempted.filter { it.outcome == OptimizationActionOutcome.MANUAL_REQUIRED }
}

/**
 * Performs genuine, Android-policy-compliant network optimization & recovery diagnostics.
 *
 * IMPORTANT ANDROID RESTRICTION:
 * Third-party Android apps cannot programmatically toggle Airplane Mode or radio hardware
 * switches. This optimizer never fakes or claims automatic Airplane Mode toggles; it runs
 * real diagnostic checks, detects weak signal / disconnected Wi-Fi, guides the user safely
 * through Android System Settings, and verifies connectivity recovery via ConnectivityManager.
 */
class NetworkOptimizer(
    private val diagnosticsEngine: DiagnosticsEngine
) {
    suspend fun runSafeOptimization(
        beforeSnapshot: NetworkSnapshot,
        refreshSnapshot: suspend () -> NetworkSnapshot,
        resumeMonitoring: suspend () -> Unit,
        dnsHostname: String = "dns.google",
        triggeredAfterAirplaneGuide: Boolean = false,
        connectivityReturnDetected: Boolean = false
    ): NetworkOptimizationState = withContext(Dispatchers.IO) {
        val beforeSummary = OptimizationSnapshotSummary.fromSnapshot(beforeSnapshot)
        val actions = mutableListOf<OptimizationActionItem>()
        val recommendations = mutableListOf<String>()

        // 1. Resume / ensure live signal monitoring is active
        resumeMonitoring()
        actions.add(
            OptimizationActionItem(
                code = "RESUME_MONITORING",
                title = "Resume Signal Monitoring",
                detail = "Active lifecycle-aware Android ConnectivityManager & signal monitoring verified.",
                outcome = OptimizationActionOutcome.COMPLETED
            )
        )

        // 2. Refresh Wi-Fi, cellular, and connectivity measurements
        val refreshed = refreshSnapshot()
        actions.add(
            OptimizationActionItem(
                code = "REFRESH_MEASUREMENTS",
                title = "Refresh Network Measurements",
                detail = buildString {
                    append("Observed ${HanDiagnosticsRepository.normalizeNetworkType(refreshed.transport)}")
                    refreshed.wifiRssiDbm?.let { append(" • Wi-Fi $it dBm") }
                    refreshed.primaryCellularDbm?.let { append(" • Cellular $it dBm") }
                },
                outcome = OptimizationActionOutcome.COMPLETED
            )
        )

        // 3. Recheck internet connectivity
        val connectivityOutcome = when {
            refreshed.isValidated -> OptimizationActionOutcome.COMPLETED
            refreshed.isOnline -> OptimizationActionOutcome.WARNING
            else -> OptimizationActionOutcome.MANUAL_REQUIRED
        }
        actions.add(
            OptimizationActionItem(
                code = "CONNECTIVITY_CHECK",
                title = "Recheck Internet Connectivity",
                detail = when {
                    refreshed.isValidated -> "Android verified active upstream internet capability."
                    refreshed.isOnline -> "Network connected, but upstream internet validation is pending (possible captive portal)."
                    else -> "Device is currently offline. Re-enable Wi-Fi or Mobile Data in Android Settings."
                },
                outcome = connectivityOutcome
            )
        )
        if (!refreshed.isOnline) {
            recommendations.add("No active internet connection detected. Open Android Wi-Fi or Mobile Network settings to reconnect.")
        } else if (!refreshed.isValidated) {
            recommendations.add("Connected without verified internet. Check for a Wi-Fi sign-in page or router WAN outage.")
        }

        // 4. Recheck DNS resolution
        val dns = diagnosticsEngine.runDnsLookup(dnsHostname)
        if (dns.resolvedAddresses.isNotEmpty()) {
            actions.add(
                OptimizationActionItem(
                    code = "DNS_CHECK",
                    title = "Recheck DNS Resolution",
                    detail = "Resolved $dnsHostname in ${dns.resolutionTimeMs ?: 0} ms (${dns.resolvedAddresses.first()}).",
                    outcome = OptimizationActionOutcome.COMPLETED
                )
            )
        } else {
            actions.add(
                OptimizationActionItem(
                    code = "DNS_CHECK",
                    title = "Recheck DNS Resolution",
                    detail = dns.errorMessage ?: "DNS lookup failed on active interface.",
                    outcome = OptimizationActionOutcome.WARNING
                )
            )
            recommendations.add("DNS resolution failed. Try switching Wi-Fi/Mobile Data or verifying router DNS settings.")
        }

        // 5. Recheck gateway reachability where supported
        val gateway = refreshed.gatewayAddress
        if (gateway != null) {
            val gwRttMs = runCatching {
                val startNs = System.nanoTime()
                val ok = InetAddress.getByName(gateway).isReachable(1200)
                if (ok) (System.nanoTime() - startNs) / 1_000_000.0 else null
            }.getOrNull()
            if (gwRttMs != null) {
                actions.add(
                    OptimizationActionItem(
                        code = "GATEWAY_CHECK",
                        title = "Recheck Gateway Reachability",
                        detail = "Gateway $gateway responded in ${String.format(Locale.US, "%.1f", gwRttMs)} ms.",
                        outcome = OptimizationActionOutcome.COMPLETED
                    )
                )
            } else {
                actions.add(
                    OptimizationActionItem(
                        code = "GATEWAY_CHECK",
                        title = "Recheck Gateway Reachability",
                        detail = "Gateway $gateway did not reply to ICMP echo (some routers block ICMP).",
                        outcome = OptimizationActionOutcome.WARNING
                    )
                )
            }
        } else {
            actions.add(
                OptimizationActionItem(
                    code = "GATEWAY_CHECK",
                    title = "Recheck Gateway Reachability",
                    detail = "Gateway address is not exposed on the active interface.",
                    outcome = OptimizationActionOutcome.UNAVAILABLE
                )
            )
        }

        // 6. Detect disconnected Wi-Fi and weak signal conditions
        if (!refreshed.wifiConnected) {
            actions.add(
                OptimizationActionItem(
                    code = "WIFI_STATE_CHECK",
                    title = "Detect Disconnected Wi-Fi",
                    detail = "Wi-Fi is currently disconnected. Open Android Wi-Fi Settings if you expect a local router connection.",
                    outcome = OptimizationActionOutcome.MANUAL_REQUIRED
                )
            )
            recommendations.add("Wi-Fi is disconnected. Use the Android Wi-Fi Settings shortcut to connect to a known access point.")
        } else {
            val wifiQuality = classifyWifiRssi(refreshed.wifiRssiDbm)
            val wifiWeak = wifiQuality == SignalQuality.WEAK || wifiQuality == SignalQuality.POOR
            actions.add(
                OptimizationActionItem(
                    code = "WIFI_SIGNAL_CHECK",
                    title = "Inspect Wi-Fi Signal Condition",
                    detail = refreshed.wifiRssiDbm?.let { rssi ->
                        if (wifiWeak) "Weak Wi-Fi signal detected ($rssi dBm — ${wifiQuality.label})."
                        else "Wi-Fi signal measured at $rssi dBm (${wifiQuality.label})."
                    } ?: "Wi-Fi connected, but RSSI was not exposed by the device.",
                    outcome = if (wifiWeak) OptimizationActionOutcome.WARNING else OptimizationActionOutcome.COMPLETED
                )
            )
            if (wifiWeak) {
                recommendations.add("Weak Wi-Fi signal (${refreshed.wifiRssiDbm} dBm). Move closer to the router, reduce wall obstructions, or switch to a stronger band.")
            } else if (wifiQuality == SignalQuality.FAIR) {
                recommendations.add("Moderate Wi-Fi signal (${refreshed.wifiRssiDbm} dBm). Moving closer to the router may improve stability.")
            }
        }

        val cellQuality = refreshed.cellularQuality
        if (refreshed.transport == NetworkTransport.CELLULAR &&
            (cellQuality == SignalQuality.WEAK || cellQuality == SignalQuality.POOR)
        ) {
            recommendations.add(
                "Weak cellular reception (${refreshed.primaryCellularDbm ?: "low"} dBm). Move near a window or outdoors for cleaner radio reception."
            )
        }

        // 7. Honest reporting of Airplane Mode platform restriction (NEVER claim auto-toggle!)
        actions.add(
            OptimizationActionItem(
                code = "AIRPLANE_MODE_RESTRICTION",
                title = "Airplane Mode Radio Refresh",
                detail = if (triggeredAfterAirplaneGuide && connectivityReturnDetected) {
                    "Connectivity return was detected via ConnectivityManager after opening Android Settings. Airplane Mode toggle itself is controlled manually by you in Android Settings."
                } else {
                    "Android does not allow third-party apps to toggle Airplane Mode automatically. Use the guided Android Settings shortcut below to manually toggle Airplane Mode for ~1 second if a radio reset is needed."
                },
                outcome = OptimizationActionOutcome.MANUAL_REQUIRED
            )
        )

        if (recommendations.isEmpty()) {
            recommendations.add("Connection checks passed. Optimization cannot raise speeds beyond your ISP or carrier link capacity.")
        }

        val completedAt = System.currentTimeMillis()
        val afterSummary = OptimizationSnapshotSummary.fromSnapshot(refreshed, completedAt)
        val completedCount = actions.count { it.outcome == OptimizationActionOutcome.COMPLETED }
        val manualCount = actions.count { it.outcome == OptimizationActionOutcome.MANUAL_REQUIRED }

        val summaryText = buildString {
            append("Optimization completed: $completedCount automated check(s) passed")
            if (manualCount > 0) append(", $manualCount action(s) require manual system settings control")
            append(". Status: ${beforeSummary.connectionStatus} -> ${afterSummary.connectionStatus}.")
        }

        NetworkOptimizationState(
            phase = OptimizationPhase.COMPLETED,
            beforeSnapshot = beforeSummary,
            afterSnapshot = afterSummary,
            actionsAttempted = actions,
            recommendations = recommendations,
            airplaneGuideLaunched = triggeredAfterAirplaneGuide,
            connectivityReturnDetected = connectivityReturnDetected,
            completedAtMillis = completedAt,
            savedToRoom = true,
            summaryText = summaryText
        )
    }
}
