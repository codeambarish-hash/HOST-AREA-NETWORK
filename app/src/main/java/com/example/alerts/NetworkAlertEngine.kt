package com.example.alerts

import com.example.data.local.MetricStatus
import com.example.data.local.NetworkTransport
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.data.telemetry.CellularRadioState
import com.example.data.telemetry.NetworkSnapshot
import com.example.monitoring.NetworkEventTypes

/**
 * Stateful, intelligent local network alert engine for HAN Phase 7.
 *
 * Guarantees:
 * - Uses only real Android telemetry and Phase 1-6 records (never invents missing values).
 * - Never emits "no signal" when permission is missing or modem/hardware is unsupported.
 * - Tracks minimum issue duration to eliminate false alarms from momentary transitions.
 * - Deduplicates ongoing issues and enforces configurable cooldown periods.
 * - Detects both start and resolution of each tracked condition.
 */
class NetworkAlertEngine {

    private val pendingSinceMillis = mutableMapOf<String, Long>()
    private val activeKeys = mutableSetOf<String>()
    private val lastEmittedMillis = mutableMapOf<String, Long>()
    private var previousSnapshot: NetworkSnapshot? = null

    fun reset() {
        pendingSinceMillis.clear()
        activeKeys.clear()
        lastEmittedMillis.clear()
        previousSnapshot = null
    }

    fun evaluate(
        snapshot: NetworkSnapshot,
        rules: AlertRuleSettings,
        recentDiagnostics: List<DiagnosticSessionEntity> = emptyList(),
        recentDns: List<DnsDiagnosticEntity> = emptyList(),
        recentEvents: List<NetworkEventEntity> = emptyList(),
        recentSpeedTests: List<SpeedTestEntity> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ): List<EvaluatedAlertEvent> {
        if (!rules.alertsMasterEnabled || rules.monitoringPaused) {
            previousSnapshot = snapshot
            return emptyList()
        }

        val prev = previousSnapshot
        previousSnapshot = snapshot

        val events = mutableListOf<EvaluatedAlertEvent>()
        val detectedNow = LinkedHashMap<String, EvaluatedAlertEvent>()
        val networkLabel = networkTypeLabel(snapshot)
        val allowCurrentNetwork = isTransportMonitored(snapshot.transport, rules)

        // 1. Connectivity lost / prolonged offline
        val isOnline = snapshot.isOnline && snapshot.transport != NetworkTransport.NONE
        if (!isOnline || !snapshot.isValidated) {
            val title = if (!isOnline) "Internet Disconnected" else "No Internet Access"
            val msg = if (!isOnline) {
                "Check your network connection."
            } else {
                "Connected to $networkLabel without internet."
            }
            detectedNow["internet_lost"] = EvaluatedAlertEvent(
                alertKey = "internet_lost",
                category = AlertCategory.CONNECTIVITY,
                title = title,
                message = msg,
                networkType = networkLabel,
                severity = AlertSeverity.CRITICAL,
                timestampMillis = nowMillis
            )
        }

        // 2. Wi-Fi disconnected / connected transitions
        if (rules.monitorWifi && prev != null) {
            if (prev.wifiConnected && !snapshot.wifiConnected) {
                emitOneShotIfAllowed(
                    alertKey = "wifi_disconnected",
                    category = AlertCategory.WIFI,
                    title = "Wi-Fi Disconnected",
                    message = "Wi-Fi connection was lost.",
                    networkType = networkLabel,
                    severity = AlertSeverity.MEDIUM,
                    rules = rules,
                    nowMillis = nowMillis,
                    out = events
                )
            } else if (!prev.wifiConnected && snapshot.wifiConnected) {
                emitOneShotIfAllowed(
                    alertKey = "wifi_connected",
                    category = AlertCategory.WIFI,
                    title = "Wi-Fi Connected",
                    message = "Connected to Wi-Fi.",
                    networkType = "Wi-Fi",
                    severity = AlertSeverity.INFO,
                    isResolution = true,
                    rules = rules,
                    nowMillis = nowMillis,
                    out = events
                )
            }
        }

        // 3. Mobile network unavailable / no cellular signal (only when hardware & permission exist)
        if (rules.monitorMobile &&
            snapshot.hasTelephonyHardware &&
            !snapshot.isAirplaneModeOn &&
            snapshot.cellularState != CellularRadioState.PERMISSION_DENIED &&
            snapshot.cellularState != CellularRadioState.NO_TELEPHONY_HARDWARE &&
            snapshot.cellularState != CellularRadioState.NO_SIM
        ) {
            if (snapshot.isCellularOutOfService) {
                detectedNow["no_cellular_signal"] = EvaluatedAlertEvent(
                    alertKey = "no_cellular_signal",
                    category = AlertCategory.CELLULAR,
                    title = "No Mobile Signal",
                    message = "Cellular service is unavailable.",
                    networkType = "Mobile Data",
                    severity = AlertSeverity.HIGH,
                    timestampMillis = nowMillis
                )
            } else if (snapshot.transport == NetworkTransport.CELLULAR && snapshot.cellularStatus == MetricStatus.ACTUAL) {
                val cellDbm = snapshot.nrSsRsrpDbm ?: snapshot.lteRsrpDbm ?: snapshot.cellularGenericDbm
                if (cellDbm != null && cellDbm <= rules.sensitivity.weakCellularThresholdDbm) {
                    detectedNow["weak_mobile_signal"] = EvaluatedAlertEvent(
                        alertKey = "weak_mobile_signal",
                        category = AlertCategory.CELLULAR,
                        title = "Weak Mobile Signal",
                        message = "Cellular signal is low ($cellDbm dBm).",
                        networkType = "Mobile Data",
                        severity = AlertSeverity.LOW,
                        timestampMillis = nowMillis
                    )
                }
            }
        }

        // 4. Weak Wi-Fi signal (only when actual RSSI is measured)
        if (rules.monitorWifi &&
            snapshot.transport == NetworkTransport.WIFI &&
            snapshot.wifiConnected &&
            snapshot.wifiStatus == MetricStatus.ACTUAL &&
            snapshot.wifiRssiDbm != null &&
            snapshot.wifiRssiDbm <= rules.sensitivity.weakWifiThresholdDbm
        ) {
            detectedNow["weak_wifi_signal"] = EvaluatedAlertEvent(
                alertKey = "weak_wifi_signal",
                category = AlertCategory.WIFI,
                title = "Weak Wi-Fi Signal",
                message = "Signal strength is low (${snapshot.wifiRssiDbm} dBm).",
                networkType = "Wi-Fi",
                severity = AlertSeverity.LOW,
                timestampMillis = nowMillis
            )
        }

        val recentWindowCutoff = nowMillis - 24L * 60L * 60L * 1000L

        // 5. Repeated connection drops / instability (from real Phase 1 events)
        if (allowCurrentNetwork) {
            val drops = recentEvents.count {
                it.timestamp >= recentWindowCutoff && (
                    it.eventType == NetworkEventTypes.CONNECTION_LOST ||
                        it.eventType == NetworkEventTypes.INTERNET_UNAVAILABLE ||
                        it.eventType == NetworkEventTypes.REPEATED_DISCONNECTION
                    )
            }
            if (drops >= rules.sensitivity.dropCountThreshold) {
                detectedNow["network_instability"] = EvaluatedAlertEvent(
                    alertKey = "network_instability",
                    category = AlertCategory.STABILITY,
                    title = "Network Instability",
                    message = "$drops connection drops recorded recently.",
                    networkType = networkLabel,
                    severity = if (drops >= rules.sensitivity.dropCountThreshold * 2) AlertSeverity.HIGH else AlertSeverity.MEDIUM,
                    timestampMillis = nowMillis
                )
            }
        }

        // 6. High latency & high jitter (from real Phase 3 diagnostic sessions)
        if (allowCurrentNetwork) {
            val latestDiag = recentDiagnostics.firstOrNull { it.timestamp >= recentWindowCutoff }
            if (latestDiag != null) {
                val lat = latestDiag.averageLatency
                if (lat != null && lat >= rules.sensitivity.highLatencyMs) {
                    detectedNow["high_latency"] = EvaluatedAlertEvent(
                        alertKey = "high_latency",
                        category = AlertCategory.PERFORMANCE,
                        title = "High Latency",
                        message = "Measured latency is ${Math.round(lat)} ms.",
                        networkType = latestDiag.networkType,
                        severity = if (lat >= rules.sensitivity.highLatencyMs * 1.5) AlertSeverity.HIGH else AlertSeverity.MEDIUM,
                        relatedRecordId = latestDiag.id,
                        timestampMillis = nowMillis
                    )
                }
                val jit = latestDiag.averageJitter
                if (jit != null && jit >= rules.sensitivity.highJitterMs) {
                    detectedNow["high_jitter"] = EvaluatedAlertEvent(
                        alertKey = "high_jitter",
                        category = AlertCategory.PERFORMANCE,
                        title = "High Jitter",
                        message = "Response jitter is ${Math.round(jit)} ms.",
                        networkType = latestDiag.networkType,
                        severity = AlertSeverity.MEDIUM,
                        relatedRecordId = latestDiag.id,
                        timestampMillis = nowMillis
                    )
                }
            }
        }

        // 7. Repeated DNS failures (require >= 2 failed records to avoid single transient glitch)
        if (allowCurrentNetwork) {
            val recentDnsList = recentDns.filter { it.timestamp >= recentWindowCutoff }
            val failedCount = recentDnsList.count { !it.success }
            if (failedCount >= 2) {
                detectedNow["dns_failure"] = EvaluatedAlertEvent(
                    alertKey = "dns_failure",
                    category = AlertCategory.DNS,
                    title = "DNS Lookup Failures",
                    message = "$failedCount recent DNS lookups failed.",
                    networkType = networkLabel,
                    severity = AlertSeverity.HIGH,
                    relatedRecordId = recentDnsList.firstOrNull { !it.success }?.sessionId,
                    timestampMillis = nowMillis
                )
            }
        }

        // 8. Significant download speed degradation (require >= 2 completed speed tests)
        if (allowCurrentNetwork) {
            val tests = recentSpeedTests
                .filter { it.timestamp >= recentWindowCutoff && it.downloadAverageMbps != null }
                .take(4)
            if (tests.size >= 2) {
                val avgDl = tests.mapNotNull { it.downloadAverageMbps }.average()
                if (avgDl < rules.sensitivity.slowDownloadMbps) {
                    detectedNow["slow_speed"] = EvaluatedAlertEvent(
                        alertKey = "slow_speed",
                        category = AlertCategory.PERFORMANCE,
                        title = "Slow Network Speed",
                        message = "Recent download average is ${String.format(java.util.Locale.US, "%.1f Mbps", avgDl)}.",
                        networkType = tests.first().networkType,
                        severity = AlertSeverity.LOW,
                        relatedRecordId = tests.first().id,
                        timestampMillis = nowMillis
                    )
                }
            }
        }

        // Filter out disabled categories
        val filteredNow = detectedNow.filterValues { it.category in rules.enabledCategories }
        val minDurationMs = rules.minIssueDurationSec.toLong() * 1000L
        val cooldownMs = rules.cooldownMinutes.toLong() * 60_000L

        // Evaluate newly ongoing / duration-qualified conditions
        for ((key, candidate) in filteredNow) {
            val firstSeen = pendingSinceMillis.getOrPut(key) { nowMillis }
            val elapsed = nowMillis - firstSeen
            val qualifiesDuration = key == "internet_lost" && minDurationMs == 0L || elapsed >= minDurationMs
            if (!qualifiesDuration) continue

            if (key !in activeKeys) {
                val lastSent = lastEmittedMillis[key] ?: 0L
                if (nowMillis - lastSent >= cooldownMs || lastSent == 0L) {
                    activeKeys.add(key)
                    lastEmittedMillis[key] = nowMillis
                    events.add(candidate)
                }
            }
        }

        // Resolve cleared conditions
        val keysToClear = (pendingSinceMillis.keys + activeKeys).filter { it !in filteredNow }
        for (key in keysToClear) {
            pendingSinceMillis.remove(key)
            if (activeKeys.remove(key)) {
                val resolutionEvent = when (key) {
                    "internet_lost" -> EvaluatedAlertEvent(
                        alertKey = "internet_lost",
                        category = AlertCategory.CONNECTIVITY,
                        title = "Internet Restored",
                        message = "Connection is back.",
                        networkType = networkLabel,
                        severity = AlertSeverity.INFO,
                        isResolution = true,
                        timestampMillis = nowMillis
                    )
                    "weak_wifi_signal" -> EvaluatedAlertEvent(
                        alertKey = "weak_wifi_signal",
                        category = AlertCategory.WIFI,
                        title = "Wi-Fi Signal Improved",
                        message = "Wi-Fi signal is back to normal.",
                        networkType = "Wi-Fi",
                        severity = AlertSeverity.INFO,
                        isResolution = true,
                        timestampMillis = nowMillis
                    )
                    "weak_mobile_signal", "no_cellular_signal" -> EvaluatedAlertEvent(
                        alertKey = key,
                        category = AlertCategory.CELLULAR,
                        title = "Mobile Signal Restored",
                        message = "Cellular reception improved.",
                        networkType = "Mobile Data",
                        severity = AlertSeverity.INFO,
                        isResolution = true,
                        timestampMillis = nowMillis
                    )
                    "network_instability" -> EvaluatedAlertEvent(
                        alertKey = "network_instability",
                        category = AlertCategory.STABILITY,
                        title = "Connection Stable Again",
                        message = "No recent drops detected.",
                        networkType = networkLabel,
                        severity = AlertSeverity.INFO,
                        isResolution = true,
                        timestampMillis = nowMillis
                    )
                    else -> EvaluatedAlertEvent(
                        alertKey = key,
                        category = categoryForKey(key),
                        title = "Issue Resolved",
                        message = "Network condition returned to normal.",
                        networkType = networkLabel,
                        severity = AlertSeverity.INFO,
                        isResolution = true,
                        timestampMillis = nowMillis
                    )
                }
                events.add(resolutionEvent)
            }
        }

        return events
    }

    private fun emitOneShotIfAllowed(
        alertKey: String,
        category: AlertCategory,
        title: String,
        message: String,
        networkType: String,
        severity: AlertSeverity,
        isResolution: Boolean = false,
        rules: AlertRuleSettings,
        nowMillis: Long,
        out: MutableList<EvaluatedAlertEvent>
    ) {
        if (category !in rules.enabledCategories) return
        val cooldownMs = rules.cooldownMinutes.toLong() * 60_000L
        val lastSent = lastEmittedMillis[alertKey] ?: 0L
        if (lastSent > 0L && nowMillis - lastSent < cooldownMs) return
        lastEmittedMillis[alertKey] = nowMillis
        out.add(
            EvaluatedAlertEvent(
                alertKey = alertKey,
                category = category,
                title = title,
                message = message,
                networkType = networkType,
                severity = severity,
                isResolution = isResolution,
                timestampMillis = nowMillis
            )
        )
    }

    private fun isTransportMonitored(transport: NetworkTransport, rules: AlertRuleSettings): Boolean = when (transport) {
        NetworkTransport.WIFI -> rules.monitorWifi
        NetworkTransport.CELLULAR -> rules.monitorMobile
        NetworkTransport.ETHERNET -> rules.monitorEthernet
        else -> true
    }

    private fun networkTypeLabel(snapshot: NetworkSnapshot): String = when (snapshot.transport) {
        NetworkTransport.WIFI -> "Wi-Fi"
        NetworkTransport.CELLULAR -> "Mobile Data"
        NetworkTransport.ETHERNET -> "Ethernet"
        NetworkTransport.NONE -> "Offline"
        else -> snapshot.activeTransport
    }

    private fun categoryForKey(key: String): AlertCategory = when (key) {
        "dns_failure" -> AlertCategory.DNS
        "high_latency", "high_jitter", "slow_speed" -> AlertCategory.PERFORMANCE
        "weak_wifi_signal", "wifi_disconnected", "wifi_connected" -> AlertCategory.WIFI
        "weak_mobile_signal", "no_cellular_signal" -> AlertCategory.CELLULAR
        "network_instability" -> AlertCategory.STABILITY
        else -> AlertCategory.CONNECTIVITY
    }
}
