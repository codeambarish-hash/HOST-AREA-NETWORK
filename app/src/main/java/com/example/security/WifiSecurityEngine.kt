package com.example.security

import com.example.data.telemetry.NetworkSnapshot
import java.util.Locale

/**
 * Pure, deterministic local Wi-Fi security risk engine (Phase 13).
 *
 * Principles:
 * - Zero AI claims, zero simulated threats, zero external uploads.
 * - Never claims WPA2/WPA3 guarantees a network is safe.
 * - Classifies missing data as Unknown rather than assuming safe or dangerous.
 * - Clearly distinguishes detected behaviors from suspected threats.
 * - Deduplicates findings by ID so no issue is counted twice.
 * - Trust reduces minor warning noise but NEVER disables checks or suppresses critical risks.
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

    fun deriveNetworkKey(snapshot: NetworkSnapshot): String {
        val ssid = snapshot.wifiSsid?.trim()?.takeIf { it.isNotEmpty() }
        val bssid = snapshot.wifiBssid?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
        val gw = snapshot.gatewayAddress?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            ssid != null -> "ssid:${ssid.lowercase(Locale.US)}"
            bssid != null -> "bssid:$bssid"
            gw != null -> "gw:$gw"
            snapshot.wifiConnected -> "wifi:active_unknown"
            else -> "none"
        }
    }

    fun deriveDisplayName(snapshot: NetworkSnapshot): String = when {
        !snapshot.wifiConnected -> "Not connected to Wi-Fi"
        !snapshot.wifiSsid.isNullOrBlank() -> snapshot.wifiSsid
        !snapshot.hasLocationPermission -> "Connected Wi-Fi (SSID hidden)"
        !snapshot.gatewayAddress.isNullOrBlank() -> "Wi-Fi (${snapshot.gatewayAddress})"
        else -> "Connected Wi-Fi"
    }

    fun evaluate(input: EvaluationInput): WifiSecurityAssessment {
        val s = input.snapshot
        val now = input.nowMillis

        if (!s.wifiConnected) {
            val unavailable = buildUnavailableChecks(s, connected = false)
            return WifiSecurityAssessment(
                networkKey = "none",
                displayName = "Not connected to Wi-Fi",
                securityLabel = "Unknown",
                riskScore = null,
                riskLevel = WifiRiskLevel.UNKNOWN,
                isConnectedToWifi = false,
                isInternetValidated = s.isValidated,
                isCaptivePortal = false,
                gatewayAddress = null,
                dnsServers = emptyList(),
                interfaceName = s.interfaceName,
                localIpv4 = s.localIpv4,
                trustLevel = WifiTrustLevel.UNKNOWN,
                findings = emptyList(),
                recommendedAction = "Connect to a Wi-Fi network to assess security.",
                unavailableChecks = unavailable,
                assessedAtMillis = now,
                alertFingerprint = "disconnected"
            )
        }

        val networkKey = deriveNetworkKey(s)
        val displayName = deriveDisplayName(s)
        val trust = input.baseline?.trustLevel ?: WifiTrustLevel.UNKNOWN
        val securityRaw = s.wifiSecurityType?.trim()?.takeIf { it.isNotEmpty() }
        val securityLabel = securityRaw ?: "Unknown"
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

        // 1. Security protocol evaluation
        val upperSec = securityRaw?.uppercase(Locale.US).orEmpty()
        val isOpen = upperSec == "OPEN" || (upperSec.contains("OPEN") && !upperSec.contains("OWE"))
        val isEnhancedOpen = upperSec.contains("OWE") || upperSec.contains("ENHANCED OPEN")
        val isWep = upperSec.contains("WEP")
        val isLegacyWpaOnly = upperSec.contains("WPA-PSK") && !upperSec.contains("WPA2") && !upperSec.contains("WPA3")
        val isWpa3 = upperSec.contains("WPA3") || upperSec.contains("SAE")
        val isWpa2 = upperSec.contains("WPA2") || upperSec.contains("PSK") || upperSec.contains("EAP")

        when {
            securityRaw == null -> {
                hasUnknownMetadataOnly = true
            }
            isOpen -> {
                val points = if (trust == WifiTrustLevel.TRUSTED) 45 else 62
                addFinding(
                    WifiSecurityFinding(
                        id = FINDING_OPEN_NETWORK,
                        title = "OPEN NETWORK",
                        severity = if (points >= 61) WifiRiskLevel.HIGH else WifiRiskLevel.ELEVATED,
                        evidence = "No wireless encryption or authentication reported ($securityLabel).",
                        confidence = WifiFindingConfidence.HIGH,
                        recommendedAction = if (trust == WifiTrustLevel.TRUSTED) {
                            "Use HTTPS/VPN or switch to an encrypted network."
                        } else {
                            "Disconnect from this unencrypted network if untrusted."
                        },
                        isSuspectedThreat = false,
                        points = points
                    )
                )
            }
            isWep -> {
                addFinding(
                    WifiSecurityFinding(
                        id = FINDING_WEAK_SECURITY,
                        title = "Weak Wi-Fi Security (WEP)",
                        severity = WifiRiskLevel.HIGH,
                        evidence = "Outdated WEP encryption detected; WEP is easily broken.",
                        confidence = WifiFindingConfidence.HIGH,
                        recommendedAction = "Disconnect and upgrade router security to WPA2 or WPA3.",
                        isSuspectedThreat = false,
                        points = if (trust == WifiTrustLevel.TRUSTED) 48 else 65
                    )
                )
            }
            isLegacyWpaOnly -> {
                addFinding(
                    WifiSecurityFinding(
                        id = FINDING_WEAK_SECURITY,
                        title = "Outdated Wi-Fi Security (WPA)",
                        severity = WifiRiskLevel.ELEVATED,
                        evidence = "Legacy WPA-only protocol reported without WPA2/WPA3.",
                        confidence = WifiFindingConfidence.MEDIUM,
                        recommendedAction = "Prefer WPA2/WPA3 networks or use a VPN.",
                        isSuspectedThreat = false,
                        points = if (trust == WifiTrustLevel.TRUSTED) 24 else 42
                    )
                )
            }
            isEnhancedOpen -> {
                addFinding(
                    WifiSecurityFinding(
                        id = FINDING_ENHANCED_OPEN,
                        title = "Unauthenticated Network (OWE)",
                        severity = WifiRiskLevel.MODERATE,
                        evidence = "Enhanced Open encrypts radio traffic but does not authenticate the hotspot.",
                        confidence = WifiFindingConfidence.MEDIUM,
                        recommendedAction = "Verify the network identity before entering sensitive data.",
                        isSuspectedThreat = false,
                        points = if (trust == WifiTrustLevel.TRUSTED) 12 else 28
                    )
                )
            }
            isWpa3 -> {
                // Strong modern protocol, but never claims guaranteed safety.
            }
            isWpa2 -> {
                // Standard protocol, minor baseline score only when no other issues exist.
            }
        }

        // 2. Security protocol downgrade / change vs baseline
        val baseline = input.baseline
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
                        recommendedAction = "Disconnect immediately and verify you are connected to the legitimate access point.",
                        isSuspectedThreat = true,
                        points = 34
                    )
                )
            }
        }

        // 3. Captive portal / unvalidated internet
        if (s.isCaptivePortal) {
            val isElevatedPortal = isOpen || isWep || findingMap.containsKey(FINDING_SECURITY_DOWNGRADE)
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_CAPTIVE_PORTAL,
                    title = if (isElevatedPortal) "Captive Portal on Unsecure Wi-Fi" else "Captive Portal Detected",
                    severity = if (isElevatedPortal) WifiRiskLevel.ELEVATED else WifiRiskLevel.MODERATE,
                    evidence = "Network intercepts connectivity pending portal sign-in.",
                    confidence = WifiFindingConfidence.HIGH,
                    recommendedAction = "Avoid entering sensitive credentials; confirm this portal belongs to the venue.",
                    isSuspectedThreat = isElevatedPortal,
                    points = if (isElevatedPortal) 22 else 18
                )
            )
        } else if (s.isOnline && !s.isValidated) {
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_UNVALIDATED_INTERNET,
                    title = "Internet Unvalidated",
                    severity = WifiRiskLevel.LOW,
                    evidence = "Wi-Fi is connected locally, but internet reachability is not validated.",
                    confidence = WifiFindingConfidence.MEDIUM,
                    recommendedAction = "Check router connectivity or wait for validation before sensitive use.",
                    isSuspectedThreat = false,
                    points = if (trust == WifiTrustLevel.TRUSTED) 6 else 12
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
                    points = if (trust == WifiTrustLevel.TRUSTED) 5 else 10
                )
            )
        }

        // 4. Unexpected gateway change (live shift during same session OR deviation from baseline)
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
            val prevLabel = when {
                gwChangedLive -> input.previousGateway
                else -> baseline?.knownGateways?.joinToString(", ")
            }.orEmpty()
            val evidence = if (gwChangedLive) {
                "Default gateway changed during this session ($prevLabel -> $currentGateway). Legitimate router changes can occur."
            } else {
                "Default gateway $currentGateway differs from prior observations ($prevLabel). Legitimate router changes can occur."
            }
            val pts = when {
                gwChangedLive && trust == WifiTrustLevel.TRUSTED -> 26
                gwChangedLive -> 32
                trust == WifiTrustLevel.TRUSTED -> 14
                else -> 22
            }
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_GATEWAY_CHANGE,
                    title = "Unexpected Gateway Change",
                    severity = if (pts >= 28) WifiRiskLevel.ELEVATED else WifiRiskLevel.MODERATE,
                    evidence = evidence,
                    confidence = if (gwChangedLive) WifiFindingConfidence.MEDIUM else WifiFindingConfidence.LOW,
                    recommendedAction = "Verify the router change or disconnect if unexpected.",
                    isSuspectedThreat = true,
                    points = pts
                )
            )
        }

        // 5. Unexpected DNS configuration change (without claiming malicious DNS without evidence)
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
            val prevLabel = when {
                dnsChangedLive -> prevDnsSet.sorted().joinToString(", ")
                else -> baseline?.knownDnsServers?.sorted()?.joinToString(", ")
            }.orEmpty()
            val currLabel = currentDns.sorted().joinToString(", ")
            val pts = when {
                dnsChangedLive && trust == WifiTrustLevel.TRUSTED -> 18
                dnsChangedLive -> 26
                trust == WifiTrustLevel.TRUSTED -> 10
                else -> 18
            }
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_DNS_CHANGE,
                    title = "Unexpected DNS Change",
                    severity = if (pts >= 24) WifiRiskLevel.ELEVATED else WifiRiskLevel.MODERATE,
                    evidence = "DNS servers changed ($prevLabel -> $currLabel). Change alone does not confirm malicious DNS.",
                    confidence = if (dnsChangedLive) WifiFindingConfidence.MEDIUM else WifiFindingConfidence.LOW,
                    recommendedAction = "Confirm DNS settings with the network administrator before sensitive activity.",
                    isSuspectedThreat = true,
                    points = pts
                )
            )
        }

        // 6. Access point identity (BSSID) change while same SSID is active
        val currentBssid = s.wifiBssid?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
        val prevBssid = input.previousBssid?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
        val bssidNewVsBaseline = baseline != null &&
            baseline.knownBssids.isNotEmpty() &&
            currentBssid != null &&
            currentBssid !in baseline.knownBssids
        if (sameNetworkAsPrevious && prevBssid != null && currentBssid != null && currentBssid != prevBssid && bssidNewVsBaseline) {
            addFinding(
                WifiSecurityFinding(
                    id = FINDING_BSSID_CHANGE,
                    title = "New Access Point Identity",
                    severity = WifiRiskLevel.LOW,
                    evidence = "Observed new BSSID $currentBssid for this network (mesh roaming can also cause this).",
                    confidence = WifiFindingConfidence.LOW,
                    recommendedAction = "Confirm if you moved between mesh nodes or expected a new router.",
                    isSuspectedThreat = true,
                    points = if (trust == WifiTrustLevel.TRUSTED) 6 else 12
                )
            )
        }

        // 7. Repeated unexpected disconnections / instability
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
                    recommendedAction = "Monitor link stability; interference or deauthentication can cause repeated drops.",
                    isSuspectedThreat = input.recentUnexpectedDisconnectCount >= 3,
                    points = if (trust == WifiTrustLevel.TRUSTED) (pts / 2).coerceAtLeast(3) else pts
                )
            )
        }

        // 8. Combined critical risk indicator: Open/WEP + gateway or DNS shift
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
                isWpa3 -> 4
                isWpa2 -> 8
                else -> 0
            }
            val total = if (findings.isEmpty()) baseFloor else rawSum + synergyBonus
            total.coerceIn(0, 100)
        }

        val riskLevel = WifiRiskLevel.fromScore(computedScore)
        val recommendedAction = when (riskLevel) {
            WifiRiskLevel.CRITICAL -> "Disconnect Wi-Fi immediately and use mobile data."
            WifiRiskLevel.HIGH -> "Disconnect Wi-Fi or verify the network before continuing."
            WifiRiskLevel.ELEVATED -> "Review findings carefully; avoid sensitive accounts."
            WifiRiskLevel.MODERATE -> "Proceed with caution and prefer HTTPS connections."
            WifiRiskLevel.LOW -> "No significant issues detected. Continue standard monitoring."
            WifiRiskLevel.UNKNOWN -> "Grant Location permission on Android for full security details."
        }

        val fingerprint = "$networkKey|${findings.map { it.id }.sorted().joinToString(",")}|${riskLevel.name}"

        return WifiSecurityAssessment(
            networkKey = networkKey,
            displayName = displayName,
            ssid = s.wifiSsid,
            bssid = currentBssid,
            securityLabel = securityLabel,
            riskScore = computedScore,
            riskLevel = riskLevel,
            isConnectedToWifi = true,
            isInternetValidated = s.isValidated,
            isCaptivePortal = s.isCaptivePortal,
            gatewayAddress = currentGateway,
            dnsServers = currentDns.sorted(),
            interfaceName = s.interfaceName,
            localIpv4 = s.localIpv4,
            trustLevel = trust,
            findings = findings,
            recommendedAction = recommendedAction,
            unavailableChecks = unavailableChecks,
            assessedAtMillis = now,
            alertFingerprint = fingerprint
        )
    }

    private fun buildUnavailableChecks(snapshot: NetworkSnapshot, connected: Boolean): List<String> {
        val list = mutableListOf<String>()
        if (!snapshot.hasLocationPermission) {
            list.add("SSID and BSSID identity checks require Location permission.")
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
        const val FINDING_OPEN_NETWORK = "open_network"
        const val FINDING_WEAK_SECURITY = "weak_security"
        const val FINDING_ENHANCED_OPEN = "enhanced_open"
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
