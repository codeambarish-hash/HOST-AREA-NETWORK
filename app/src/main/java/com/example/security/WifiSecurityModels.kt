package com.example.security

/**
 * Application-defined Wi-Fi security risk levels (not certified security audits).
 * Matches HAN Phase 13 score ranges:
 * 0-20 Low, 21-40 Moderate, 41-60 Elevated, 61-80 High, 81-100 Critical.
 */
enum class WifiRiskLevel(val label: String, val shortLabel: String) {
    LOW("Low Risk", "LOW RISK"),
    MODERATE("Moderate Risk", "MODERATE"),
    ELEVATED("Elevated Risk", "ELEVATED"),
    HIGH("High Risk", "HIGH RISK"),
    CRITICAL("Critical Risk", "CRITICAL"),
    UNKNOWN("Unknown", "UNKNOWN");

    val isHighOrCritical: Boolean
        get() = this == HIGH || this == CRITICAL

    companion object {
        fun fromScore(score: Int?): WifiRiskLevel = when {
            score == null -> UNKNOWN
            score <= 20 -> LOW
            score <= 40 -> MODERATE
            score <= 60 -> ELEVATED
            score <= 80 -> HIGH
            else -> CRITICAL
        }
    }
}

enum class WifiTrustLevel(val label: String) {
    TRUSTED("Trusted"),
    UNTRUSTED("Untrusted"),
    UNKNOWN("Unknown")
}

enum class WifiFindingConfidence(val label: String) {
    HIGH("High"),
    MEDIUM("Medium"),
    LOW("Low")
}

/**
 * One deterministic, deduplicated finding produced by [WifiSecurityEngine].
 */
data class WifiSecurityFinding(
    val id: String,
    val title: String,
    val severity: WifiRiskLevel,
    val evidence: String,
    val confidence: WifiFindingConfidence,
    val recommendedAction: String,
    val isSuspectedThreat: Boolean,
    val points: Int
)

/**
 * Locally observed baseline for a specific Wi-Fi network identity.
 * Used to spot unexpected gateway, DNS, security protocol, or BSSID changes
 * without assuming every change is malicious.
 */
data class WifiNetworkBaseline(
    val networkKey: String,
    val displayName: String,
    val trustLevel: WifiTrustLevel = WifiTrustLevel.UNKNOWN,
    val knownGateways: Set<String> = emptySet(),
    val knownDnsServers: Set<String> = emptySet(),
    val knownSecurityTypes: Set<String> = emptySet(),
    val knownBssids: Set<String> = emptySet(),
    val lastSeenMillis: Long = 0L
)

/**
 * Local-only security audit event recorded when conditions change or protective actions run.
 */
data class WifiSecurityEvent(
    val id: String,
    val timestampMillis: Long,
    val networkKey: String,
    val networkDisplayName: String,
    val riskScore: Int?,
    val riskLevel: WifiRiskLevel,
    val conditionSummary: String,
    val protectiveAction: String,
    val actionResult: String
)

/**
 * User-controlled Phase 13 protection settings stored strictly on-device.
 */
data class WifiSecuritySettings(
    val monitoringEnabled: Boolean = true,
    val threatAlertsEnabled: Boolean = true,
    val automaticProtectionEnabled: Boolean = false,
    val riskThreshold: Int = DEFAULT_RISK_THRESHOLD,
    val cooldownMinutes: Int = DEFAULT_COOLDOWN_MINUTES,
    val quietAlertsWhenTrusted: Boolean = true
) {
    companion object {
        const val DEFAULT_RISK_THRESHOLD = 61
        const val DEFAULT_COOLDOWN_MINUTES = 5
    }
}

/**
 * Honest outcome of a protective disconnect action verified against real OS state.
 */
data class WifiDisconnectResult(
    val isDisconnectedConfirmed: Boolean,
    val openedSystemSettings: Boolean,
    val requiresUserAction: Boolean,
    val isManagedDirectControlAvailable: Boolean,
    val statusLabel: String,
    val detail: String,
    val checkedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Complete output of evaluating one Wi-Fi connection snapshot.
 */
data class WifiSecurityAssessment(
    val networkKey: String = "none",
    val displayName: String = "Not connected to Wi-Fi",
    val ssid: String? = null,
    val bssid: String? = null,
    val securityLabel: String = "Unknown",
    val riskScore: Int? = null,
    val riskLevel: WifiRiskLevel = WifiRiskLevel.UNKNOWN,
    val isConnectedToWifi: Boolean = false,
    val isInternetValidated: Boolean = false,
    val isCaptivePortal: Boolean = false,
    val gatewayAddress: String? = null,
    val dnsServers: List<String> = emptyList(),
    val interfaceName: String? = null,
    val localIpv4: String? = null,
    val trustLevel: WifiTrustLevel = WifiTrustLevel.UNKNOWN,
    val findings: List<WifiSecurityFinding> = emptyList(),
    val recommendedAction: String = "Connect to a Wi-Fi network to evaluate security.",
    val unavailableChecks: List<String> = emptyList(),
    val assessedAtMillis: Long = System.currentTimeMillis(),
    val alertFingerprint: String = ""
) {
    val findingsCountLabel: String
        get() = when (findings.size) {
            0 -> "No Findings"
            1 -> "1 Finding"
            else -> "${findings.size} Findings"
        }

    val scoreLabel: String
        get() = riskScore?.let { "$it/100" } ?: "Unknown"
}

/**
 * Authoritative UI state surfaced to Overview, Settings, and WifiSecurityScreen.
 */
data class WifiSecurityUiState(
    val assessment: WifiSecurityAssessment = WifiSecurityAssessment(),
    val settings: WifiSecuritySettings = WifiSecuritySettings(),
    val knownNetworks: List<WifiNetworkBaseline> = emptyList(),
    val history: List<WifiSecurityEvent> = emptyList(),
    val lastDisconnectResult: WifiDisconnectResult? = null,
    val isLocationPermissionGranted: Boolean = false,
    val isNotificationPermissionGranted: Boolean = false,
    val isDeviceOwnerManaged: Boolean = false
)
