package com.example.security

import com.example.data.telemetry.NetworkSnapshot
import java.security.MessageDigest
import java.util.Locale

/**
 * Pure, deterministic local Wi-Fi classification & security risk engine (Phase 13 + 13.1).
 *
 * Core Separation:
 * - [WifiNetworkType] (Trusted Personal / Public / Unknown) is evaluated independently of
 *   [WifiRiskLevel] (Low / Moderate / Elevated / High / Critical / Unknown).
 * - Never classifies every password-protected network as Private/Home.
 * - Never classifies a network as Public solely from its SSID name.
 * - Never claims WPA2/WPA3 guarantees safety or that Open Wi-Fi proves malicious intent.
 * - Trusted networks receive NO unnecessary public-network warnings, yet continue monitoring
 *   for genuine security changes (downgrades, gateway/DNS shifts, BSSID changes, disconnects).
 * - Uses privacy-conscious SHA-256 network identifiers instead of raw SSID/BSSID keys.
 */
class WifiSecurityEngine {

    data class EvaluationInput(
        val snapshot: NetworkSnapshot,
        val baseline: WifiNetworkBaseline?,
        val previousGateway: String? = null,
        val previousDnsServers: List<String> = emptyList(),
        val previousBssid: String? = null,
        val previousNetworkKey: String? = null,
        val recentUnexpectedDisconnectCount: Int = 0,
        val nowMillis: Long = System.currentTimeMillis()
    )

    /**
     * Generates a privacy-conscious local identifier using SHA-256 instead of raw SSID/BSSID strings.
     */
    fun deriveNetworkKey(snapshot: NetworkSnapshot): String {
        val ssid = snapshot.wifiSsid?.trim()?.takeIf { it.isNotEmpty() }
        val bssid = snapshot.wifiBssid?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
        val gw = snapshot.gatewayAddress?.trim()?.takeIf { it.isNotEmpty() }
        val rawMaterial = when {
            ssid != null -> "ssid:${ssid.lowercase(Locale.US)}"
            bssid != null -> "bssid:$bssid"
            gw != null -> "gw:$gw"
            snapshot.wifiConnected -> "wifi:active_unknown"
            else -> return "none"
        }
        return "net:${sha256Short(rawMaterial)}"
    }

    fun deriveDisplayName(snapshot: NetworkSnapshot): String = when {
        !snapshot.wifiConnected -> "Not connected to Wi-Fi"
        !snapshot.wifiSsid.isNullOrBlank() -> snapshot.wifiSsid
        !snapshot.hasLocationPermission -> "Connected Wi-Fi (Identity Hidden)"
        !snapshot.gatewayAddress.isNullOrBlank() -> "Wi-Fi (${snapshot.gatewayAddress})"
        else -> "Connected Wi-Fi"
    }

    fun evaluate(input: EvaluationInput): WifiSecurityAssessment {
        val s = input.snapshot
        val now = input.nowMillis

        if (!s.wifiConnected) {
            return WifiSecurityAssessment(
                networkKey = "none",
                displayName = "Not connected to Wi-Fi",
                securityLabel = "Unknown",
                networkType = WifiNetworkType.UNKNOWN,
                connectionCategory = WifiConnectionCategory.DISCONNECTED,
                classificationReason = "Wi-Fi is disconnected.",
                classificationNeedsReview = false,
                riskScore = null,
                riskLevel = WifiRiskLevel.UNKNOWN,
                isConnectedToWifi = false,
                isInternetValidated = s.isValidated,
                unavailableChecks = buildUnavailableChecks(s, connected = false),
                assessedAtMillis = now,
                alertFingerprint = "disconnected"
            )
        }

        val networkKey = deriveNetworkKey(s)
        val displayName = deriveDisplayName(s)
        val baseline = input.baseline
        val securityRaw = s.wifiSecurityType?.trim()?.takeIf { it.isNotEmpty() }
        val securityLabel = securityRaw ?: "Unknown"
        val upperSec = securityRaw?.uppercase(Locale.US).orEmpty()

        val isOpen = upperSec == "OPEN" || (upperSec.contains("OPEN") && !upperSec.contains("OWE"))
        val isEnhancedOpen = upperSec.contains("OWE") || upperSec.contains("ENHANCED OPEN")
        val isWep = upperSec.contains("WEP")
        val isLegacyWpaOnly = upperSec.contains("WPA-PSK") && !upperSec.contains("WPA2") && !upperSec.contains("WPA3")
        val isWpa3 = upperSec.contains("WPA3") || upperSec.contains("SAE")
        val isWpa2 = upperSec.contains("WPA2") || upperSec.contains("PSK") || upperSec.contains("EAP")
        val isPasswordProtected = isWpa2 || isWpa3 || isWep || isLegacyWpaOnly

        // --- STEP 1: Classify Network Type (OWNERSHIP / EXPOSURE) ---
        val publicIndicators = mutableListOf<String>()
        val hasPublicNameHint = hasPublicVenueNameHint(s.wifiSsid)
        if (isOpen) publicIndicators.add("No wireless encryption (Open)")
        if (s.isCaptivePortal) publicIndicators.add("Captive portal login detected")
        if (hasPublicNameHint) publicIndicators.add("Name resembles a shared venue (not used alone)")

        val userExplicitType = baseline?.takeIf { it.isUserClassified }?.networkType
        val (networkType, classificationReason, isUserClassified) = when {
            userExplicitType != null && userExplicitType != WifiNetworkType.UNKNOWN -> {
                val reason = if (userExplicitType == WifiNetworkType.TRUSTED_PERSONAL) {
                    "Marked as Trusted by user."
                } else {
                    "Marked as Public Wi-Fi by user."
                }
                Triple(userExplicitType, reason, true)
            }
            baseline?.isUserClassified == true && baseline.networkType == WifiNetworkType.UNKNOWN -> {
                Triple(WifiNetworkType.UNKNOWN, "Kept as Unknown by user.", true)
            }
            s.isCaptivePortal -> {
                val reason = if (isOpen) {
                    "Open network with captive portal detected."
                } else {
                    "Captive portal indicates a shared hotspot."
                }
                Triple(WifiNetworkType.PUBLIC, reason, false)
            }
            isOpen && hasPublicNameHint -> {
                Triple(
                    WifiNetworkType.PUBLIC,
                    "Open network with shared-venue indicators detected.",
                    false
                )
            }
            else -> {
                // Do NOT assume password-protected == home/private, and do NOT classify as public
                // from SSID name alone!
                val reason = when {
                    s.wifiSsid.isNullOrBlank() && !s.hasLocationPermission ->
                        "Network identity unavailable — classify manually."
                    isOpen -> "Open network — review whether it is public or personal."
                    hasPublicNameHint -> "Unclassified password-protected network — review trust."
                    else -> "Unclassified network — review trust."
                }
                Triple(WifiNetworkType.UNKNOWN, reason, false)
            }
        }

        val connectionCategory = when {
            networkType == WifiNetworkType.TRUSTED_PERSONAL -> WifiConnectionCategory.TRUSTED_HOME
            networkType == WifiNetworkType.PUBLIC && isOpen -> WifiConnectionCategory.PUBLIC_OPEN
            networkType == WifiNetworkType.PUBLIC && isPasswordProtected -> WifiConnectionCategory.PUBLIC_PROTECTED
            networkType == WifiNetworkType.PUBLIC -> WifiConnectionCategory.PUBLIC_GENERAL
            else -> WifiConnectionCategory.UNKNOWN
        }

        val trustLevel = when (networkType) {
            WifiNetworkType.TRUSTED_PERSONAL -> WifiTrustLevel.TRUSTED
            WifiNetworkType.PUBLIC -> WifiTrustLevel.PUBLIC
            WifiNetworkType.UNKNOWN -> WifiTrustLevel.UNKNOWN
        }

        val classificationNeedsReview = networkType == WifiNetworkType.UNKNOWN

        // --- STEP 2: Evaluate Evidence-Based Security Risk (SEPARATE from Network Type) ---
        val sameNetworkAsPrevious = input.previousNetworkKey != null && input.previousNetworkKey == networkKey
        val unavailableChecks = buildUnavailableChecks(s, connected = true)
        val findingMap = linkedMapOf<String, WifiSecurityFinding>()

        fun addFinding(finding: WifiSecurityFinding) {
            val existing = findingMap[finding.id]
            if (existing == null || finding.points > existing.points) {
                findingMap[finding.id] = finding
            }
        }

        var hasUnknownMetadataOnly = false

        when {
            securityRaw == null -> hasUnknownMetadataOnly = true
            isOpen -> {
                val points = when (networkType) {
                    WifiNetworkType.TRUSTED_PERSONAL -> 42
                    WifiNetworkType.PUBLIC -> 48 // Elevated concern, NOT auto-high/malicious
                    WifiNetworkType.UNKNOWN -> 46
                }
                addFinding(
                    WifiSecurityFinding(
                        id = FINDING_OPEN_NETWORK,
                        title = "OPEN NETWORK",
                        severity = WifiRiskLevel.fromScore(points),
                        evidence = "No wireless encryption reported ($securityLabel). Open networks do not automatically prove malicious activity.",
                        confidence = WifiFindingConfidence.HIGH,
                        recommendedAction = if (networkType == WifiNetworkType.TRUSTED_PERSONAL) {
                            "Enable WPA2/WPA3 on your router when possible."
                        } else {
                            "Avoid sensitive accounts or disconnect if untrusted."
                        },
                        isSuspectedThreat = false,
                        points = points
                    )
                )
            }
            isWep -> {
                val points = if (networkType == WifiNetworkType.TRUSTED_PERSONAL) 52 else 65
                addFinding(
                    WifiSecurityFinding(
                        id = FINDING_WEAK_SECURITY,
                        title = "Weak Wi-Fi Security (WEP)",
                        severity = WifiRiskLevel.fromScore(points),
                        evidence = "Outdated WEP encryption detected; WEP is easily broken.",
                        confidence = WifiFindingConfidence.HIGH,
                        recommendedAction = "Disconnect and prefer WPA2 or WPA3 security.",
                        isSuspectedThreat = false,
                        points = points
                    )
                )
            }
            isLegacyWpaOnly -> {
                val points = if (networkType == WifiNetworkType.TRUSTED_PERSONAL) 24 else 40
                addFinding(
                    WifiSecurityFinding(
                        id = FINDING_WEAK_SECURITY,
                        title = "Outdated Wi-Fi Security (WPA)",
                        severity = WifiRiskLevel.fromScore(points),
                        evidence = "Legacy WPA-only protocol reported without WPA2/WPA3.",
                        confidence = WifiFindingConfidence.MEDIUM,
                        recommendedAction = "Prefer WPA2/WPA3 networks or use a VPN.",
                        isSuspectedThreat = false,
                        points = points
                    )
                )
            }
            isEnhancedOpen -> {
                val points = when (networkType) {
                    WifiNetworkType.TRUSTED_PERSONAL -> 10
                    WifiNetworkType.PUBLIC -> 26
                    WifiNetworkType.UNKNOWN -> 22
                }
                addFinding(
                    WifiSecurityFinding(
                        id = FINDING_ENHANCED_OPEN,
                        title = "Unauthenticated Network (OWE)",
                        severity = WifiRiskLevel.fromScore(points),
                        evidence = "Enhanced Open encrypts radio traffic but does not authenticate the hotspot.",
                        confidence = WifiFindingConfidence.MEDIUM,
                        recommendedAction = "Verify the network identity before entering sensitive data.",
                        isSuspectedThreat = false,
                        points = points
                    )
                )
            }
            isWpa3 -> {
                // Strong modern protocol; never claims guaranteed safety.
            }
            isWpa2 -> {
                // Standard protocol; evaluated alongside actual findings.
            }
        }

        // Shared password-protected public hotspot notice (NOT a malicious claim, NEVER added for Trusted Home)
        if (networkType == WifiNetworkType.PUBLIC && isPasswordProtected && !isWep) {
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_PUBLIC_SHARED_NETWORK,
                    title = "Shared Public Wi-Fi",
                    severity = WifiRiskLevel.MODERATE,
                    evidence = "Password protection ($securityLabel) does not make a shared public hotspot private or automatically trustworthy.",
                    confidence = WifiFindingConfidence.MEDIUM,
                    recommendedAction = "Use HTTPS/VPN and avoid sensitive transactions on shared networks.",
                    isSuspectedThreat = false,
                    points = 18
                )
            )
        }

        // Security protocol downgrade vs baseline (applies EVEN to trusted networks!)
        if (securityRaw != null && baseline != null && baseline.knownSecurityTypes.isNotEmpty()) {
            val previouslyEncrypted = baseline.knownSecurityTypes.any { prev ->
                val p = prev.uppercase(Locale.US)
                p.contains("WPA") || p.contains("SAE") || p.contains("EAP")
            }
            if (previouslyEncrypted && (isOpen || isWep)) {
                addFinding(
                    WifiSecurityFinding(
                        id = FINDING_SECURITY_DOWNGRADE,
                        title = "Security Downgrade Detected",
                        severity = WifiRiskLevel.HIGH,
                        evidence = "Network previously used ${baseline.knownSecurityTypes.joinToString()} and now reports $securityLabel.",
                        confidence = WifiFindingConfidence.HIGH,
                        recommendedAction = "Disconnect immediately and verify the access point.",
                        isSuspectedThreat = true,
                        points = 34
                    )
                )
            }
        }

        // Captive portal / unvalidated internet
        if (s.isCaptivePortal) {
            val isElevatedPortal = isOpen || isWep || findingMap.containsKey(FINDING_SECURITY_DOWNGRADE)
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_CAPTIVE_PORTAL,
                    title = if (isElevatedPortal) "Captive Portal on Unsecure Wi-Fi" else "Captive Portal Detected",
                    severity = if (isElevatedPortal) WifiRiskLevel.ELEVATED else WifiRiskLevel.MODERATE,
                    evidence = "Network intercepts connectivity pending portal sign-in.",
                    confidence = WifiFindingConfidence.HIGH,
                    recommendedAction = "Confirm this portal belongs to the venue before signing in.",
                    isSuspectedThreat = isElevatedPortal,
                    points = if (isElevatedPortal) 18 else 12
                )
            )
        } else if (s.isOnline && !s.isValidated) {
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_UNVALIDATED_INTERNET,
                    title = "Internet Unvalidated",
                    severity = WifiRiskLevel.LOW,
                    evidence = "Connected locally, but internet reachability is not validated.",
                    confidence = WifiFindingConfidence.MEDIUM,
                    recommendedAction = "Wait for validation or verify router connectivity.",
                    isSuspectedThreat = false,
                    points = 8
                )
            )
        } else if (!s.isOnline) {
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_NO_INTERNET,
                    title = "No Internet Access",
                    severity = WifiRiskLevel.LOW,
                    evidence = "Connected to Wi-Fi without an active internet route.",
                    confidence = WifiFindingConfidence.HIGH,
                    recommendedAction = "Check upstream internet or switch to mobile data.",
                    isSuspectedThreat = false,
                    points = 6
                )
            )
        }

        // Unexpected gateway change (live shift during same session OR deviation from baseline)
        val currentGateway = s.gatewayAddress?.trim()?.takeIf { it.isNotEmpty() }
        val gwChangedLive = sameNetworkAsPrevious &&
            !input.previousGateway.isNullOrBlank() &&
            currentGateway != null &&
            currentGateway != input.previousGateway
        val gwChangedFromBaseline = baseline != null &&
            baseline.knownGateways.isNotEmpty() &&
            currentGateway != null &&
            currentGateway !in baseline.knownGateways

        if (gwChangedLive || gwChangedFromBaseline) {
            val prevLabel = if (gwChangedLive) input.previousGateway else baseline?.knownGateways?.joinToString(", ")
            val evidence = if (gwChangedLive) {
                "Default gateway changed during this session ($prevLabel -> $currentGateway). Legitimate router changes can occur."
            } else {
                "Default gateway $currentGateway differs from prior observations ($prevLabel). Legitimate router changes can occur."
            }
            val pts = when {
                gwChangedLive && networkType == WifiNetworkType.TRUSTED_PERSONAL -> 26
                gwChangedLive -> 32
                networkType == WifiNetworkType.TRUSTED_PERSONAL -> 16
                else -> 22
            }
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_GATEWAY_CHANGE,
                    title = "Unexpected Gateway Change",
                    severity = WifiRiskLevel.fromScore(pts),
                    evidence = evidence,
                    confidence = if (gwChangedLive) WifiFindingConfidence.MEDIUM else WifiFindingConfidence.LOW,
                    recommendedAction = "Verify the router change or disconnect if unexpected.",
                    isSuspectedThreat = true,
                    points = pts
                )
            )
        }

        // Unexpected DNS configuration change (without claiming malicious DNS without evidence)
        val currentDns = s.dnsServers.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val prevDnsSet = input.previousDnsServers.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val dnsChangedLive = sameNetworkAsPrevious &&
            prevDnsSet.isNotEmpty() &&
            currentDns.isNotEmpty() &&
            currentDns != prevDnsSet
        val dnsChangedFromBaseline = baseline != null &&
            baseline.knownDnsServers.isNotEmpty() &&
            currentDns.isNotEmpty() &&
            currentDns.any { it !in baseline.knownDnsServers }

        if (dnsChangedLive || dnsChangedFromBaseline) {
            val prevLabel = if (dnsChangedLive) prevDnsSet.sorted().joinToString(", ") else baseline?.knownDnsServers?.sorted()?.joinToString(", ")
            val currLabel = currentDns.sorted().joinToString(", ")
            val pts = when {
                dnsChangedLive && networkType == WifiNetworkType.TRUSTED_PERSONAL -> 18
                dnsChangedLive -> 26
                networkType == WifiNetworkType.TRUSTED_PERSONAL -> 12
                else -> 18
            }
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_DNS_CHANGE,
                    title = "Unexpected DNS Change",
                    severity = WifiRiskLevel.fromScore(pts),
                    evidence = "DNS servers changed ($prevLabel -> $currLabel). Change alone does not confirm malicious DNS.",
                    confidence = if (dnsChangedLive) WifiFindingConfidence.MEDIUM else WifiFindingConfidence.LOW,
                    recommendedAction = "Confirm DNS settings with the network administrator before sensitive activity.",
                    isSuspectedThreat = true,
                    points = pts
                )
            )
        }

        // Access point identity (BSSID) change while same network is active
        val currentBssid = s.wifiBssid?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
        val prevBssid = input.previousBssid?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
        val bssidNewVsBaseline = baseline != null &&
            baseline.knownBssids.isNotEmpty() &&
            currentBssid != null &&
            currentBssid !in baseline.knownBssids
        if (sameNetworkAsPrevious && prevBssid != null && currentBssid != null && currentBssid != prevBssid && bssidNewVsBaseline) {
            val pts = if (networkType == WifiNetworkType.TRUSTED_PERSONAL) 6 else 12
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_BSSID_CHANGE,
                    title = "New Access Point Identity",
                    severity = WifiRiskLevel.LOW,
                    evidence = "Observed new BSSID for this network (mesh roaming can also cause this).",
                    confidence = WifiFindingConfidence.LOW,
                    recommendedAction = "Confirm if you moved between mesh nodes or expected a new router.",
                    isSuspectedThreat = true,
                    points = pts
                )
            )
        }

        // Repeated unexpected disconnects / instability
        if (input.recentUnexpectedDisconnectCount >= 3 || s.isWifiReconnecting) {
            val pts = if (input.recentUnexpectedDisconnectCount >= 3) 14 else 6
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_REPEATED_DISCONNECTS,
                    title = if (input.recentUnexpectedDisconnectCount >= 3) {
                        "Repeated Unexpected Disconnects"
                    } else {
                        "Wi-Fi Reconnecting"
                    },
                    severity = WifiRiskLevel.LOW,
                    evidence = if (input.recentUnexpectedDisconnectCount >= 3) {
                        "${input.recentUnexpectedDisconnectCount} unexpected Wi-Fi disconnects observed recently."
                    } else {
                        "Device is currently re-associating with the Wi-Fi network."
                    },
                    confidence = WifiFindingConfidence.MEDIUM,
                    recommendedAction = "Monitor link stability; interference or deauthentication can cause drops.",
                    isSuspectedThreat = input.recentUnexpectedDisconnectCount >= 3,
                    points = pts
                )
            )
        }

        val hasWeakOrOpen = isOpen || isWep || findingMap.containsKey(FINDING_SECURITY_DOWNGRADE)
        val hasNetworkShift = findingMap.containsKey(FINDING_GATEWAY_CHANGE) || findingMap.containsKey(FINDING_DNS_CHANGE)

        val findings = findingMap.values
            .sortedWith(compareByDescending<WifiSecurityFinding> { it.points }.thenBy { it.title })

        val computedScore: Int? = if (hasUnknownMetadataOnly && findings.isEmpty()) {
            null
        } else {
            val rawSum = findings.sumOf { it.points }
            val synergyBonus = if (hasWeakOrOpen && hasNetworkShift) 10 else 0
            val baseFloor = when {
                networkType == WifiNetworkType.PUBLIC && isWpa3 -> 22
                networkType == WifiNetworkType.PUBLIC && isWpa2 -> 26
                isWpa3 -> 4
                isWpa2 -> 8
                else -> 0
            }
            val total = if (findings.isEmpty()) baseFloor else maxOf(baseFloor, rawSum + synergyBonus)
            total.coerceIn(0, 100)
        }

        val riskLevel = WifiRiskLevel.fromScore(computedScore)
        val recommendedAction = when {
            riskLevel == WifiRiskLevel.CRITICAL -> "Disconnect Wi-Fi immediately and use mobile data."
            riskLevel == WifiRiskLevel.HIGH -> "Disconnect Wi-Fi or verify the network before continuing."
            connectionCategory == WifiConnectionCategory.PUBLIC_OPEN ->
                "Unsecured public hotspot. Review before sensitive activity or disconnect."
            connectionCategory == WifiConnectionCategory.PUBLIC_PROTECTED ->
                "Shared public hotspot. Prefer HTTPS/VPN and avoid sensitive accounts."
            networkType == WifiNetworkType.TRUSTED_PERSONAL && riskLevel == WifiRiskLevel.LOW ->
                "Trusted network — no significant issues detected."
            networkType == WifiNetworkType.UNKNOWN && riskLevel == WifiRiskLevel.LOW ->
                "Review whether this network is Trusted Home or Public Wi-Fi."
            riskLevel == WifiRiskLevel.ELEVATED -> "Review findings carefully; avoid sensitive accounts."
            riskLevel == WifiRiskLevel.MODERATE -> "Proceed with caution and prefer HTTPS connections."
            riskLevel == WifiRiskLevel.UNKNOWN -> "Grant Location permission for full checks or classify manually."
            else -> "No significant issues detected. Continue monitoring."
        }

        val fingerprint = "$networkKey|${networkType.name}|${findings.map { it.id }.sorted().joinToString(",")}|${riskLevel.name}"

        return WifiSecurityAssessment(
            networkKey = networkKey,
            displayName = displayName,
            ssid = s.wifiSsid,
            bssid = currentBssid,
            securityLabel = securityLabel,
            networkType = networkType,
            connectionCategory = connectionCategory,
            classificationReason = classificationReason,
            classificationNeedsReview = classificationNeedsReview,
            isUserClassified = isUserClassified,
            isPasswordProtected = isPasswordProtected,
            isOpenNetwork = isOpen,
            publicIndicators = publicIndicators,
            riskScore = computedScore,
            riskLevel = riskLevel,
            isConnectedToWifi = true,
            isInternetValidated = s.isValidated,
            isCaptivePortal = s.isCaptivePortal,
            gatewayAddress = currentGateway,
            dnsServers = currentDns.sorted(),
            interfaceName = s.interfaceName,
            localIpv4 = s.localIpv4,
            trustLevel = trustLevel,
            findings = findings,
            recommendedAction = recommendedAction,
            unavailableChecks = unavailableChecks,
            assessedAtMillis = now,
            alertFingerprint = fingerprint
        )
    }

    private fun hasPublicVenueNameHint(ssid: String?): Boolean {
        val normalized = ssid?.lowercase(Locale.US)?.trim() ?: return false
        if (normalized.isEmpty()) return false
        val tokens = normalized.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()
        return tokens.any { it in PUBLIC_VENUE_TOKENS } ||
            normalized.contains("bus stand") ||
            normalized.contains("busstand") ||
            normalized.contains("shopping mall") ||
            normalized.contains("railway")
    }

    private fun sha256Short(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun buildUnavailableChecks(snapshot: NetworkSnapshot, connected: Boolean): List<String> {
        val list = mutableListOf<String>()
        if (!snapshot.hasLocationPermission) {
            list.add("SSID and BSSID identity checks require Location permission. Manual classification remains available.")
        }
        if (connected && snapshot.wifiSecurityType.isNullOrBlank()) {
            list.add("Security protocol metadata unavailable on this Android version or link.")
        }
        if (connected && snapshot.gatewayAddress.isNullOrBlank()) {
            list.add("Default gateway baseline unavailable for this link.")
        }
        if (connected && snapshot.dnsServers.isEmpty()) {
            list.add("DNS configuration unavailable for this link.")
        }
        list.add("Direct ARP spoofing table inspection is restricted on modern Android.")
        return list
    }

    companion object {
        private val PUBLIC_VENUE_TOKENS = setOf(
            "railway", "railwire", "station", "bus", "airport", "hotel", "inn", "resort",
            "mall", "plaza", "restaurant", "cafe", "coffee", "library", "metro",
            "transit", "public", "free", "guest", "hotspot", "lobby", "terminal"
        )

        const val FINDING_OPEN_NETWORK = "open_network"
        const val FINDING_WEAK_SECURITY = "weak_security"
        const val FINDING_ENHANCED_OPEN = "enhanced_open"
        const val FINDING_PUBLIC_SHARED_NETWORK = "public_shared_network"
        const val FINDING_SECURITY_DOWNGRADE = "security_downgrade"
        const val FINDING_CAPTIVE_PORTAL = "captive_portal"
        const val FINDING_UNVALIDATED_INTERNET = "unvalidated_internet"
        const val FINDING_NO_INTERNET = "no_internet"
        const val FINDING_GATEWAY_CHANGE = "gateway_change"
        const val FINDING_DNS_CHANGE = "dns_change"
        const val FINDING_BSSID_CHANGE = "bssid_change"
        const val FINDING_REPEATED_DISCONNECTS = "repeated_disconnects"
    }
}
