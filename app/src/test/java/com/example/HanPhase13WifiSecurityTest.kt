package com.example

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NetworkTransport
import com.example.data.telemetry.NetworkSnapshot
import com.example.security.WifiNetworkBaseline
import com.example.security.WifiRiskLevel
import com.example.security.WifiSecurityEngine
import com.example.security.WifiSecurityEvent
import com.example.security.WifiSecurityNotifier
import com.example.security.WifiSecurityProtector
import com.example.security.WifiSecuritySettings
import com.example.security.WifiSecurityStore
import com.example.security.WifiTrustLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Covers all 17 HAN Phase 13 Wi-Fi Security test scenarios using safe local fixtures.
 * Never generates fake live threats in production code.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanPhase13WifiSecurityTest {

    private val engine = WifiSecurityEngine()

    private fun baseWifiSnapshot(
        ssid: String? = "HomeFiber",
        bssid: String? = "aa:bb:cc:dd:ee:01",
        security: String? = "WPA/WPA2-PSK",
        gateway: String? = "192.168.1.1",
        dns: List<String> = listOf("192.168.1.1"),
        isOnline: Boolean = true,
        isValidated: Boolean = true,
        isCaptivePortal: Boolean = false,
        hasLocationPermission: Boolean = true
    ) = NetworkSnapshot(
        isOnline = isOnline,
        isValidated = isValidated,
        isCaptivePortal = isCaptivePortal,
        transport = NetworkTransport.WIFI,
        activeTransport = "Wi-Fi",
        wifiConnected = true,
        wifiSsid = ssid,
        wifiBssid = bssid,
        wifiSecurityType = security,
        gatewayAddress = gateway,
        dnsServers = dns,
        hasLocationPermission = hasLocationPermission
    )

    // 1. Secured WPA2 Wi-Fi
    @Test
    fun scenario01_securedWpa2Wifi_lowRiskNoFindings() {
        val result = engine.evaluate(WifiSecurityEngine.EvaluationInput(snapshot = baseWifiSnapshot(security = "WPA/WPA2-PSK"), baseline = null))
        assertEquals(WifiRiskLevel.LOW, result.riskLevel)
        assertTrue(result.riskScore!! in 0..20)
        assertTrue(result.findings.isEmpty())
    }

    // 2. Secured WPA3 Wi-Fi
    @Test
    fun scenario02_securedWpa3Wifi_lowRiskLowerThanWpa2() {
        val wpa2 = engine.evaluate(WifiSecurityEngine.EvaluationInput(snapshot = baseWifiSnapshot(security = "WPA/WPA2-PSK"), baseline = null))
        val wpa3 = engine.evaluate(WifiSecurityEngine.EvaluationInput(snapshot = baseWifiSnapshot(security = "WPA3-SAE"), baseline = null))
        assertEquals(WifiRiskLevel.LOW, wpa3.riskLevel)
        assertTrue(wpa3.riskScore!! < wpa2.riskScore!!)
    }

    // 3. Open Wi-Fi
    @Test
    fun scenario03_openWifi_highRiskOpenNetworkFinding() {
        val result = engine.evaluate(WifiSecurityEngine.EvaluationInput(snapshot = baseWifiSnapshot(security = "Open"), baseline = null))
        assertEquals(WifiRiskLevel.HIGH, result.riskLevel)
        assertTrue(result.findings.any { it.id == WifiSecurityEngine.FINDING_OPEN_NETWORK && it.title == "OPEN NETWORK" })
    }

    // 4. Weak Wi-Fi security (WEP)
    @Test
    fun scenario04_weakWepSecurity_highRiskFinding() {
        val result = engine.evaluate(WifiSecurityEngine.EvaluationInput(snapshot = baseWifiSnapshot(security = "WEP"), baseline = null))
        assertEquals(WifiRiskLevel.HIGH, result.riskLevel)
        assertTrue(result.findings.any { it.id == WifiSecurityEngine.FINDING_WEAK_SECURITY })
    }

    // 5. DNS configuration changes
    @Test
    fun scenario05_dnsChange_detectedWithoutClaimingMalicious() {
        val baseline = WifiNetworkBaseline(
            networkKey = "ssid:homefiber",
            displayName = "HomeFiber",
            knownGateways = setOf("192.168.1.1"),
            knownDnsServers = setOf("192.168.1.1"),
            knownSecurityTypes = setOf("WPA/WPA2-PSK")
        )
        val result = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = baseWifiSnapshot(dns = listOf("8.8.8.8", "1.1.1.1")),
                baseline = baseline,
                previousNetworkKey = "ssid:homefiber",
                previousGateway = "192.168.1.1",
                previousDnsServers = listOf("192.168.1.1")
            )
        )
        val finding = result.findings.firstOrNull { it.id == WifiSecurityEngine.FINDING_DNS_CHANGE }
        assertNotNull(finding)
        assertTrue(finding!!.evidence.contains("does not confirm malicious", ignoreCase = true))
        assertTrue(finding.isSuspectedThreat)
    }

    // 6. Gateway changes
    @Test
    fun scenario06_gatewayChange_flaggedWithRouterChangeCaveat() {
        val baseline = WifiNetworkBaseline(
            networkKey = "ssid:homefiber",
            displayName = "HomeFiber",
            knownGateways = setOf("192.168.1.1"),
            knownDnsServers = setOf("192.168.1.1"),
            knownSecurityTypes = setOf("WPA/WPA2-PSK")
        )
        val result = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = baseWifiSnapshot(gateway = "10.0.0.1"),
                baseline = baseline,
                previousNetworkKey = "ssid:homefiber",
                previousGateway = "192.168.1.1"
            )
        )
        val finding = result.findings.firstOrNull { it.id == WifiSecurityEngine.FINDING_GATEWAY_CHANGE }
        assertNotNull(finding)
        assertTrue(finding!!.evidence.contains("Legitimate router changes", ignoreCase = true))
    }

    // 7. Captive portal
    @Test
    fun scenario07_captivePortal_elevatedOnOpenWifi() {
        val securePortal = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(snapshot = baseWifiSnapshot(security = "WPA/WPA2-PSK", isCaptivePortal = true, isValidated = false), baseline = null)
        )
        val openPortal = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(snapshot = baseWifiSnapshot(security = "Open", isCaptivePortal = true, isValidated = false), baseline = null)
        )
        assertTrue(securePortal.findings.any { it.id == WifiSecurityEngine.FINDING_CAPTIVE_PORTAL })
        assertTrue(openPortal.riskScore!! > securePortal.riskScore!!)
        assertEquals(WifiRiskLevel.CRITICAL, openPortal.riskLevel)
    }

    // 8. Internet unavailable
    @Test
    fun scenario08_internetUnavailable_lowRiskFinding() {
        val result = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = baseWifiSnapshot(isOnline = false, isValidated = false),
                baseline = null
            )
        )
        assertEquals(WifiRiskLevel.LOW, result.riskLevel)
        assertTrue(result.findings.any { it.id == WifiSecurityEngine.FINDING_NO_INTERNET })
    }

    // 9. Wi-Fi disconnection
    @Test
    fun scenario09_wifiDisconnected_classifiesAsUnknownNotSafeOrDangerous() {
        val snap = NetworkSnapshot(wifiConnected = false, isOnline = false, transport = NetworkTransport.NONE)
        val result = engine.evaluate(WifiSecurityEngine.EvaluationInput(snapshot = snap, baseline = null))
        assertFalse(result.isConnectedToWifi)
        assertNull(result.riskScore)
        assertEquals(WifiRiskLevel.UNKNOWN, result.riskLevel)
    }

    // 10. Network switching (does not compare gateway of Home against Office)
    @Test
    fun scenario10_networkSwitching_noCrossNetworkFalsePositive() {
        val officeBaseline = WifiNetworkBaseline(
            networkKey = "ssid:office",
            displayName = "Office",
            knownGateways = setOf("10.10.0.1"),
            knownDnsServers = setOf("10.10.0.2"),
            knownSecurityTypes = setOf("WPA3-SAE")
        )
        val result = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = baseWifiSnapshot(ssid = "Office", security = "WPA3-SAE", gateway = "10.10.0.1", dns = listOf("10.10.0.2")),
                baseline = officeBaseline,
                previousNetworkKey = "ssid:homefiber",
                previousGateway = "192.168.1.1",
                previousDnsServers = listOf("192.168.1.1")
            )
        )
        assertTrue(result.findings.isEmpty())
        assertEquals(WifiRiskLevel.LOW, result.riskLevel)
    }

    // 11. Permission denied (SSID/BSSID hidden & unavailable checks reported)
    @Test
    fun scenario11_locationPermissionDenied_reportsUnavailableChecksAndUnknownSecurity() {
        val result = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = baseWifiSnapshot(ssid = null, bssid = null, security = null, hasLocationPermission = false),
                baseline = null
            )
        )
        assertEquals(WifiRiskLevel.UNKNOWN, result.riskLevel)
        assertNull(result.riskScore)
        assertTrue(result.unavailableChecks.any { it.contains("Location permission", ignoreCase = true) })
    }

    // 12. Permission revoked after prior baseline
    @Test
    fun scenario12_permissionRevoked_handlesGracefullyWithoutCrashing() {
        val result = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = baseWifiSnapshot(ssid = null, bssid = null, hasLocationPermission = false),
                baseline = null,
                previousNetworkKey = "ssid:homefiber",
                previousGateway = "192.168.1.1"
            )
        )
        assertTrue(result.displayName.contains("hidden", ignoreCase = true))
        assertTrue(result.unavailableChecks.isNotEmpty())
    }

    // 13 & 14. Automatic protection enabled vs disabled persisted cleanly
    @Test
    fun scenario13_14_automaticProtectionTogglePersistsLocally() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val store = WifiSecurityStore(ctx)
        store.saveSettings(WifiSecuritySettings(automaticProtectionEnabled = true, riskThreshold = 41))
        val loadedOn = store.loadSettings()
        assertTrue(loadedOn.automaticProtectionEnabled)
        assertEquals(41, loadedOn.riskThreshold)

        store.saveSettings(loadedOn.copy(automaticProtectionEnabled = false))
        val loadedOff = store.loadSettings()
        assertFalse(loadedOff.automaticProtectionEnabled)
    }

    // 15. Android disconnection restrictions (Settings Panel intent first, never lies)
    @Test
    fun scenario15_androidDisconnectRestrictions_usesSupportedSettingsIntents() {
        val intents = WifiSecurityProtector.buildDisconnectSettingsIntents(forActivityResult = true)
        assertTrue(intents.isNotEmpty())
        assertEquals(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, intents.first().action)
        assertTrue(intents.any { it.action == Settings.ACTION_WIFI_SETTINGS })
    }

    // 16. Background monitoring baseline & history persistence (never auto-trusts)
    @Test
    fun scenario16_storePersistsBaselinesAndHistoryWithoutAutoTrust() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val store = WifiSecurityStore(ctx)
        store.clearHistory()

        val recorded = store.recordObservation(
            networkKey = "ssid:cafe",
            displayName = "CafeWifi",
            gateway = "172.16.0.1",
            dnsServers = listOf("1.1.1.1"),
            securityType = "Open",
            bssid = "11:22:33:44:55:66"
        )
        assertEquals(WifiTrustLevel.UNKNOWN, recorded.trustLevel)

        store.appendHistoryEvent(
            WifiSecurityEvent(
                id = "evt_1",
                timestampMillis = 1000L,
                networkKey = "ssid:cafe",
                networkDisplayName = "CafeWifi",
                riskScore = 62,
                riskLevel = WifiRiskLevel.HIGH,
                conditionSummary = "OPEN NETWORK",
                protectiveAction = "Alert Sent",
                actionResult = "Notified"
            )
        )
        assertEquals(1, store.loadHistory().size)
        store.clearHistory()
        assertTrue(store.loadHistory().isEmpty())
    }

    // 17. Notification delivery copy & cooldown gating
    @Test
    fun scenario17_notificationTitlesAndCooldownGating() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val store = WifiSecurityStore(ctx)
        store.resetCooldowns()

        val openAssessment = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(snapshot = baseWifiSnapshot(security = "Open"), baseline = null)
        )
        assertEquals("UNSECURE WI-FI", WifiSecurityNotifier.buildAlertTitle(openAssessment))

        val fp = openAssessment.alertFingerprint
        assertTrue(store.shouldNotifyWithCooldown(fp, cooldownMinutes = 5, nowMillis = 10_000L))
        assertFalse(store.shouldNotifyWithCooldown(fp, cooldownMinutes = 5, nowMillis = 60_000L))
        assertTrue(store.shouldNotifyWithCooldown(fp, cooldownMinutes = 5, nowMillis = 400_000L))
    }

    // Bonus: Trusted network reduces warning severity slightly but still monitors & flags security downgrade
    @Test
    fun trustLevel_reducesOpenScoreButNeverDisablesDowngradeCheck() {
        val trustedBaseline = WifiNetworkBaseline(
            networkKey = "ssid:homefiber",
            displayName = "HomeFiber",
            trustLevel = WifiTrustLevel.TRUSTED,
            knownGateways = setOf("192.168.1.1"),
            knownDnsServers = setOf("192.168.1.1"),
            knownSecurityTypes = setOf("WPA/WPA2-PSK")
        )
        val result = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = baseWifiSnapshot(security = "Open"),
                baseline = trustedBaseline
            )
        )
        assertTrue(result.findings.any { it.id == WifiSecurityEngine.FINDING_OPEN_NETWORK })
        assertTrue(result.findings.any { it.id == WifiSecurityEngine.FINDING_SECURITY_DOWNGRADE })
        assertTrue(result.riskLevel.isHighOrCritical)
    }

    // Bonus: Deduplication prevents counting the same finding twice
    @Test
    fun engine_deduplicatesIdenticalFindings() {
        val result = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = baseWifiSnapshot(security = "Open", gateway = "10.0.0.99", dns = listOf("9.9.9.9")),
                baseline = WifiNetworkBaseline(
                    networkKey = "ssid:homefiber",
                    displayName = "HomeFiber",
                    knownGateways = setOf("192.168.1.1"),
                    knownDnsServers = setOf("192.168.1.1"),
                    knownSecurityTypes = setOf("Open")
                ),
                previousNetworkKey = "ssid:homefiber",
                previousGateway = "192.168.1.1",
                previousDnsServers = listOf("192.168.1.1")
            )
        )
        val ids = result.findings.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }
}
