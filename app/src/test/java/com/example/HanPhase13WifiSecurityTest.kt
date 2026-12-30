package com.example

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NetworkTransport
import com.example.data.telemetry.NetworkSnapshot
import com.example.security.WifiConnectionCategory
import com.example.security.WifiNetworkBaseline
import com.example.security.WifiNetworkType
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
 * Covers Phase 13 and Phase 13.1 Wi-Fi classification & security scenarios.
 * Strictly validates separation of Network Type (Trusted Personal / Public / Unknown)
 * from Security Risk (Low / Moderate / Elevated / High / Critical / Unknown).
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

    private fun keyFor(snapshot: NetworkSnapshot): String = engine.deriveNetworkKey(snapshot)

    // 1. User's password-protected home Wi-Fi
    @Test
    fun phase13_1_01_trustedHomeWpa2_lowRiskNoPublicWarning() {
        val snap = baseWifiSnapshot(ssid = "MyHome_5G", security = "WPA/WPA2-PSK")
        val baseline = WifiNetworkBaseline(
            networkKey = keyFor(snap),
            displayName = "MyHome_5G",
            trustLevel = WifiTrustLevel.TRUSTED,
            networkType = WifiNetworkType.TRUSTED_PERSONAL,
            isUserClassified = true,
            knownGateways = setOf("192.168.1.1"),
            knownDnsServers = setOf("192.168.1.1"),
            knownSecurityTypes = setOf("WPA/WPA2-PSK")
        )
        val result = engine.evaluate(WifiSecurityEngine.EvaluationInput(snapshot = snap, baseline = baseline))
        assertEquals(WifiNetworkType.TRUSTED_PERSONAL, result.networkType)
        assertEquals(WifiConnectionCategory.TRUSTED_HOME, result.connectionCategory)
        assertEquals(WifiRiskLevel.LOW, result.riskLevel)
        assertTrue(result.findings.isEmpty())
        assertFalse(WifiSecurityNotifier.shouldEmitContextualAlert(result, riskThreshold = 61))
    }

    // 2. User's WPA3 home Wi-Fi
    @Test
    fun phase13_1_02_trustedHomeWpa3_lowRiskLowerThanWpa2() {
        val snap2 = baseWifiSnapshot(ssid = "Home2", security = "WPA/WPA2-PSK")
        val snap3 = baseWifiSnapshot(ssid = "Home3", security = "WPA3-SAE")
        val base2 = WifiNetworkBaseline(keyFor(snap2), "Home2", WifiTrustLevel.TRUSTED, WifiNetworkType.TRUSTED_PERSONAL, true)
        val base3 = WifiNetworkBaseline(keyFor(snap3), "Home3", WifiTrustLevel.TRUSTED, WifiNetworkType.TRUSTED_PERSONAL, true)
        val r2 = engine.evaluate(WifiSecurityEngine.EvaluationInput(snap2, base2))
        val r3 = engine.evaluate(WifiSecurityEngine.EvaluationInput(snap3, base3))
        assertEquals(WifiRiskLevel.LOW, r3.riskLevel)
        assertTrue(r3.riskScore!! < r2.riskScore!!)
        assertFalse(WifiSecurityNotifier.shouldEmitContextualAlert(r3, riskThreshold = 61))
    }

    // 3. Open railway station Wi-Fi
    @Test
    fun phase13_1_03_openRailwayStationWifi_classifiedPublicOpenElevatedRisk() {
        val snap = baseWifiSnapshot(ssid = "RailWire_Station", security = "Open")
        val result = engine.evaluate(WifiSecurityEngine.EvaluationInput(snapshot = snap, baseline = null))
        assertEquals(WifiNetworkType.PUBLIC, result.networkType)
        assertEquals(WifiConnectionCategory.PUBLIC_OPEN, result.connectionCategory)
        assertEquals(WifiRiskLevel.ELEVATED, result.riskLevel)
        assertTrue(result.findings.any { it.id == WifiSecurityEngine.FINDING_OPEN_NETWORK })
        assertTrue(WifiSecurityNotifier.shouldEmitContextualAlert(result, riskThreshold = 61))
        assertEquals("PUBLIC WI-FI", WifiSecurityNotifier.buildAlertTitle(result))
        assertEquals("Unsecured network detected. Review before connecting.", WifiSecurityNotifier.buildAlertBody(result))
    }

    // 4. Password-protected railway station Wi-Fi (SSID alone does not classify; user-marked Public works)
    @Test
    fun phase13_1_04_passwordProtectedRailwayWifi_notPrivateWhenMarkedPublic() {
        val snap = baseWifiSnapshot(ssid = "Railway_Station_WPA2", security = "WPA/WPA2-PSK")
        // Without user classification or captive portal: remains UNKNOWN (never assumes public from SSID alone)
        val unclassified = engine.evaluate(WifiSecurityEngine.EvaluationInput(snap, null))
        assertEquals(WifiNetworkType.UNKNOWN, unclassified.networkType)
        assertTrue(unclassified.classificationNeedsReview)

        // When user explicitly classifies as Public:
        val pubBase = WifiNetworkBaseline(keyFor(snap), "Railway_Station_WPA2", WifiTrustLevel.PUBLIC, WifiNetworkType.PUBLIC, true)
        val classified = engine.evaluate(WifiSecurityEngine.EvaluationInput(snap, pubBase))
        assertEquals(WifiNetworkType.PUBLIC, classified.networkType)
        assertEquals(WifiConnectionCategory.PUBLIC_PROTECTED, classified.connectionCategory)
        assertEquals(WifiRiskLevel.MODERATE, classified.riskLevel)
        assertEquals("PUBLIC WI-FI", WifiSecurityNotifier.buildAlertTitle(classified))
        assertEquals("Shared network detected. Security assessment available.", WifiSecurityNotifier.buildAlertBody(classified))
    }

    // 5. Open bus stand Wi-Fi
    @Test
    fun phase13_1_05_openBusStandWifi_classifiedPublicOpen() {
        val snap = baseWifiSnapshot(ssid = "Free Bus Stand WiFi", security = "Open")
        val result = engine.evaluate(WifiSecurityEngine.EvaluationInput(snap, null))
        assertEquals(WifiNetworkType.PUBLIC, result.networkType)
        assertEquals(WifiConnectionCategory.PUBLIC_OPEN, result.connectionCategory)
        assertEquals(WifiRiskLevel.ELEVATED, result.riskLevel)
    }

    // 6. Password-protected hotel Wi-Fi (captive portal OR user classification)
    @Test
    fun phase13_1_06_passwordProtectedHotelWifi_captivePortalClassifiesPublicProtected() {
        val snap = baseWifiSnapshot(ssid = "GrandHotel_5G", security = "WPA/WPA2-PSK", isCaptivePortal = true, isValidated = false)
        val result = engine.evaluate(WifiSecurityEngine.EvaluationInput(snap, null))
        assertEquals(WifiNetworkType.PUBLIC, result.networkType)
        assertEquals(WifiConnectionCategory.PUBLIC_PROTECTED, result.connectionCategory)
        assertTrue(result.findings.any { it.id == WifiSecurityEngine.FINDING_CAPTIVE_PORTAL })
        assertTrue(result.riskLevel == WifiRiskLevel.MODERATE || result.riskLevel == WifiRiskLevel.ELEVATED)
    }

    // 7. Public shopping mall Wi-Fi
    @Test
    fun phase13_1_07_shoppingMallWifi_userOrPortalClassifiedPublic() {
        val snap = baseWifiSnapshot(ssid = "CityMall", security = "Open", isCaptivePortal = true, isValidated = false)
        val result = engine.evaluate(WifiSecurityEngine.EvaluationInput(snap, null))
        assertEquals(WifiNetworkType.PUBLIC, result.networkType)
        assertEquals(WifiConnectionCategory.PUBLIC_OPEN, result.connectionCategory)
        assertTrue(result.publicIndicators.size >= 2)
    }

    // 8. Unknown Wi-Fi (neutral WPA2, unclassified — NOT labelled malicious)
    @Test
    fun phase13_1_08_unknownWifi_lowRiskNeedsReviewNotMalicious() {
        val snap = baseWifiSnapshot(ssid = "Router_4821", security = "WPA/WPA2-PSK")
        val result = engine.evaluate(WifiSecurityEngine.EvaluationInput(snap, null))
        assertEquals(WifiNetworkType.UNKNOWN, result.networkType)
        assertEquals(WifiConnectionCategory.UNKNOWN, result.connectionCategory)
        assertEquals(WifiRiskLevel.LOW, result.riskLevel)
        assertTrue(result.classificationNeedsReview)
        assertEquals("UNKNOWN WI-FI", WifiSecurityNotifier.buildAlertTitle(result))
        assertEquals("Review network trust.", WifiSecurityNotifier.buildAlertBody(result))
    }

    // 9. User-marked trusted network still checks genuine security issues
    @Test
    fun phase13_1_09_userMarkedTrusted_stillDetectsDowngradeAndGatewayChange() {
        val snap = baseWifiSnapshot(ssid = "MyHome", security = "Open", gateway = "10.0.0.99")
        val base = WifiNetworkBaseline(
            networkKey = keyFor(snap),
            displayName = "MyHome",
            trustLevel = WifiTrustLevel.TRUSTED,
            networkType = WifiNetworkType.TRUSTED_PERSONAL,
            isUserClassified = true,
            knownGateways = setOf("192.168.1.1"),
            knownSecurityTypes = setOf("WPA/WPA2-PSK")
        )
        val result = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = snap,
                baseline = base,
                previousNetworkKey = keyFor(snap),
                previousGateway = "192.168.1.1"
            )
        )
        assertEquals(WifiNetworkType.TRUSTED_PERSONAL, result.networkType)
        assertTrue(result.findings.any { it.id == WifiSecurityEngine.FINDING_SECURITY_DOWNGRADE })
        assertTrue(result.findings.any { it.id == WifiSecurityEngine.FINDING_GATEWAY_CHANGE })
        assertTrue(result.riskLevel.isHighOrCritical)
        assertTrue(WifiSecurityNotifier.shouldEmitContextualAlert(result, riskThreshold = 61))
    }

    // 10. User-marked public network persists locally and never auto-converts to private
    @Test
    fun phase13_1_10_userMarkedPublic_persistsAndOverridesWpa3Assumption() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val store = WifiSecurityStore(ctx)
        val snap = baseWifiSnapshot(ssid = "Cafe_WPA3", security = "WPA3-SAE")
        val key = keyFor(snap)
        assertFalse(key.contains("cafe", ignoreCase = true)) // Privacy-conscious hashed identifier

        store.setNetworkClassification(key, "Cafe_WPA3", WifiNetworkType.PUBLIC)
        val loaded = store.getBaseline(key)
        assertNotNull(loaded)
        assertEquals(WifiNetworkType.PUBLIC, loaded!!.networkType)
        assertTrue(loaded.isUserClassified)

        val result = engine.evaluate(WifiSecurityEngine.EvaluationInput(snap, loaded))
        assertEquals(WifiNetworkType.PUBLIC, result.networkType)
        assertEquals(WifiConnectionCategory.PUBLIC_PROTECTED, result.connectionCategory)
        assertEquals(WifiRiskLevel.MODERATE, result.riskLevel)
    }

    // 11. Network identity changes (switching networks does not compare wrong baselines)
    @Test
    fun phase13_1_11_networkSwitching_noCrossNetworkBaselinePollution() {
        val home = baseWifiSnapshot(ssid = "Home", gateway = "192.168.1.1", dns = listOf("192.168.1.1"))
        val office = baseWifiSnapshot(ssid = "Office", security = "WPA3-SAE", gateway = "10.10.0.1", dns = listOf("10.10.0.2"))
        val officeBase = WifiNetworkBaseline(
            networkKey = keyFor(office),
            displayName = "Office",
            networkType = WifiNetworkType.TRUSTED_PERSONAL,
            isUserClassified = true,
            knownGateways = setOf("10.10.0.1"),
            knownDnsServers = setOf("10.10.0.2"),
            knownSecurityTypes = setOf("WPA3-SAE")
        )
        val result = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = office,
                baseline = officeBase,
                previousNetworkKey = keyFor(home),
                previousGateway = "192.168.1.1",
                previousDnsServers = listOf("192.168.1.1")
            )
        )
        assertTrue(result.findings.isEmpty())
        assertEquals(WifiRiskLevel.LOW, result.riskLevel)
    }

    // 12. Security configuration changes (DNS change caveat + WEP + disconnected Unknown)
    @Test
    fun phase13_1_12_securityConfigChangesAndPermissionLimitations() {
        val snap = baseWifiSnapshot(dns = listOf("8.8.8.8"))
        val base = WifiNetworkBaseline(
            networkKey = keyFor(snap),
            displayName = "HomeFiber",
            knownDnsServers = setOf("192.168.1.1"),
            knownSecurityTypes = setOf("WPA/WPA2-PSK")
        )
        val dnsResult = engine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = snap,
                baseline = base,
                previousNetworkKey = keyFor(snap),
                previousDnsServers = listOf("192.168.1.1")
            )
        )
        val dnsFinding = dnsResult.findings.firstOrNull { it.id == WifiSecurityEngine.FINDING_DNS_CHANGE }
        assertNotNull(dnsFinding)
        assertTrue(dnsFinding!!.evidence.contains("does not confirm malicious", ignoreCase = true))

        val wep = engine.evaluate(WifiSecurityEngine.EvaluationInput(baseWifiSnapshot(security = "WEP"), null))
        assertEquals(WifiRiskLevel.HIGH, wep.riskLevel)

        val hidden = engine.evaluate(WifiSecurityEngine.EvaluationInput(baseWifiSnapshot(ssid = null, bssid = null, security = null, hasLocationPermission = false), null))
        assertEquals(WifiRiskLevel.UNKNOWN, hidden.riskLevel)
        assertNull(hidden.riskScore)
        assertTrue(hidden.unavailableChecks.any { it.contains("Manual classification", ignoreCase = true) })

        val disconnected = engine.evaluate(WifiSecurityEngine.EvaluationInput(NetworkSnapshot(wifiConnected = false, transport = NetworkTransport.NONE), null))
        assertEquals(WifiConnectionCategory.DISCONNECTED, disconnected.connectionCategory)
        assertEquals(WifiRiskLevel.UNKNOWN, disconnected.riskLevel)
    }

    // Cooldown gating, settings persistence, history clearing, and Android disconnect intents
    @Test
    fun storeSettingsHistoryCooldownAndDisconnectIntents() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val store = WifiSecurityStore(ctx)
        store.resetCooldowns()
        store.clearHistory()

        store.saveSettings(WifiSecuritySettings(automaticProtectionEnabled = true, riskThreshold = 41))
        assertTrue(store.loadSettings().automaticProtectionEnabled)
        assertEquals(41, store.loadSettings().riskThreshold)

        assertTrue(store.shouldNotifyWithCooldown("fp_test", cooldownMinutes = 5, nowMillis = 10_000L))
        assertFalse(store.shouldNotifyWithCooldown("fp_test", cooldownMinutes = 5, nowMillis = 60_000L))
        assertTrue(store.shouldNotifyWithCooldown("fp_test", cooldownMinutes = 5, nowMillis = 400_000L))

        store.appendHistoryEvent(
            WifiSecurityEvent("e1", 1000L, "net:abc", "Cafe", 48, WifiRiskLevel.ELEVATED, "OPEN NETWORK", "Alert Sent", "Notified")
        )
        assertEquals(1, store.loadHistory().size)
        store.clearHistory()
        assertTrue(store.loadHistory().isEmpty())

        val intents = WifiSecurityProtector.buildDisconnectSettingsIntents(forActivityResult = true)
        assertEquals(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, intents.first().action)
        assertTrue(intents.any { it.action == Settings.ACTION_WIFI_SETTINGS })
    }

    @Test
    fun savedWifiRiskScorePersistenceAndRemoval() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val store = WifiSecurityStore(ctx)
        val snap = baseWifiSnapshot(ssid = "Airport_Public", bssid = "aa:bb:cc:dd:ee:02", security = "Open")
        val key = keyFor(snap)

        val saved = store.recordObservation(
            networkKey = key,
            displayName = "Airport_Public",
            gateway = snap.gatewayAddress,
            dnsServers = snap.dnsServers,
            securityType = snap.wifiSecurityType,
            bssid = snap.wifiBssid,
            riskScore = 64,
            riskLevel = WifiRiskLevel.HIGH
        )
        assertEquals(64, saved.lastRiskScore)
        assertEquals(WifiRiskLevel.HIGH, saved.lastRiskLevel)

        val reloaded = store.getBaseline(key)
        assertNotNull(reloaded)
        assertEquals(64, reloaded!!.lastRiskScore)
        assertEquals(WifiRiskLevel.HIGH, reloaded.lastRiskLevel)

        store.setNetworkClassification(key, "Airport_Public", WifiNetworkType.PUBLIC)
        val classified = store.getBaseline(key)
        assertEquals(WifiNetworkType.PUBLIC, classified?.networkType)
        assertEquals(64, classified?.lastRiskScore)

        store.removeBaseline(key)
        assertNull(store.getBaseline(key))
    }
}
