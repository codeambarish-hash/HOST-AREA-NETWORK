package com.example.security

/**
 * Ownership / exposure classification of a Wi-Fi network (Phase 13.1).
 * Kept strictly SEPARATE from [WifiRiskLevel].
 */
enum class WifiNetworkType(val label: String, val shortLabel: String) {
    TRUSTED_PERSONAL("Trusted Network", "Trusted"),
    PUBLIC("Public Wi-Fi", "Public"),
    UNKNOWN("Unknown Wi-Fi", "Unknown")
}

/**
 * Specific connection category derived from [WifiNetworkType] + actual encryption indicators.
 */
enum class WifiConnectionCategory(val label: String) {
    TRUSTED_HOME("Trusted Home / Personal Wi-Fi"),
    PUBLIC_OPEN("Open / Unsecured Public Wi-Fi"),
    PUBLIC_PROTECTED("Password-Protected Public Wi-Fi"),
    PUBLIC_GENERAL("Public Wi-Fi"),
    UNKNOWN("Unknown Wi-Fi Network"),
    DISCONNECTED("Not Connected")
}

/**
 * Application-defined Wi-Fi security risk levels (not certified security audits).
 * Matches HAN Phase 13 / 13.1 score ranges:
 * 0-20 Low, 21-40 Moderate, 41-60 Elevated, 61-80 High, 81-100 Critical.
 */
enum class WifiRiskLevel(val label: String, val shortLabel: String) {
    LOW("Low Risk", "LOW RISK"),
    MODERATE("Moderate Risk", "MODERATE RISK"),
    ELEVATED("Elevated Risk", "ELEVATED RISK"),
    HIGH("High Risk", "HIGH RISK"),
    CRITICAL("Critical Risk", "CRITICAL RISK"),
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
    PUBLIC("Public"),
    UNTRUSTED("Untrusted"),
    UNKNOWN("Unknown");

    fun toNetworkType(): WifiNetworkType = when (this) {
        TRUSTED -> WifiNetworkType.TRUSTED_PERSONAL
        PUBLIC, UNTRUSTED -> WifiNetworkType.PUBLIC
        UNKNOWN -> WifiNetworkType.UNKNOWN
    }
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
 * Uses a privacy-conscious hashed [networkKey] rather than raw SSID/BSSID identifiers.
 */
data class WifiNetworkBaseline(
    val networkKey: String,
    val displayName: String,
    val trustLevel: WifiTrustLevel = WifiTrustLevel.UNKNOWN,
    val networkType: WifiNetworkType = trustLevel.toNetworkType(),
    val isUserClassified: Boolean = false,
    val knownGateways: Set<String> = emptySet(),
    val knownDnsServers: Set<String> = emptySet(),
    val knownSecurityTypes: Set<String> = emptySet(),
    val knownBssids: Set<String> = emptySet(),
    val lastSeenMillis: Long = 0L,
    val lastRiskScore: Int? = null,
    val lastRiskLevel: WifiRiskLevel = WifiRiskLevel.UNKNOWN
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
 * User-controlled Phase 13 / 13.1 protection settings stored strictly on-device.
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
 * Strictly separates [networkType] (ownership/exposure) from [riskLevel] / [riskScore].
 */
data class WifiSecurityAssessment(
    val networkKey: String = "none",
    val displayName: String = "Not connected to Wi-Fi",
    val ssid: String? = null,
    val bssid: String? = null,
    val securityLabel: String = "Unknown",
    val networkType: WifiNetworkType = WifiNetworkType.UNKNOWN,
    val connectionCategory: WifiConnectionCategory = WifiConnectionCategory.DISCONNECTED,
    val classificationReason: String = "Not connected to Wi-Fi.",
    val classificationNeedsReview: Boolean = false,
    val isUserClassified: Boolean = false,
    val isPasswordProtected: Boolean = false,
    val isOpenNetwork: Boolean = false,
    val publicIndicators: List<String> = emptyList(),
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

    val hasGenuineSecurityIssue: Boolean
        get() = findings.any {
            it.id != WifiSecurityEngine.FINDING_PUBLIC_SHARED_NETWORK &&
                it.id != WifiSecurityEngine.FINDING_NO_INTERNET &&
                it.id != WifiSecurityEngine.FINDING_UNVALIDATED_INTERNET
        }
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
