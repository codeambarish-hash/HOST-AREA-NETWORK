package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.alerts.AlertCategory
import com.example.alerts.AlertRuleRepository
import com.example.alerts.AlertRuleSettings
import com.example.alerts.AlertSensitivity
import com.example.alerts.AlertSeverity
import com.example.alerts.AlertStatus
import com.example.alerts.EvaluatedAlertEvent
import com.example.alerts.NetworkAlertEngine
import com.example.alerts.NotificationHistoryRepository
import com.example.alerts.QuietHoursEvaluator
import com.example.data.local.MetricStatus
import com.example.data.local.NetworkTransport
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticEntity
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.data.telemetry.CellularRadioState
import com.example.data.telemetry.NetworkSnapshot
import com.example.monitoring.NetworkEventTypes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanPhase7AlertsTest {

    private fun timeAt(hour: Int, minute: Int): Long = Calendar.getInstance().apply {
        set(Calendar.YEAR, 2026)
        set(Calendar.MONTH, Calendar.JUNE)
        set(Calendar.DAY_OF_MONTH, 15)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun connectedWifiSnapshot(rssi: Int = -55): NetworkSnapshot = NetworkSnapshot(
        isOnline = true,
        isValidated = true,
        transport = NetworkTransport.WIFI,
        activeTransport = "Wi-Fi",
        wifiConnected = true,
        wifiRssiDbm = rssi,
        wifiStatus = MetricStatus.ACTUAL,
        hasTelephonyHardware = true,
        cellularState = CellularRadioState.STANDBY,
        isAirplaneModeOn = false
    )

    @Test
    fun quietHoursEvaluator_handlesOvernightDaytimeAndCriticalExceptions() {
        val disabled = AlertRuleSettings(quietHoursEnabled = false)
        assertFalse(QuietHoursEvaluator.shouldSuppressNotification(disabled, AlertSeverity.LOW, timeAt(23, 30)))

        val overnight = AlertRuleSettings(
            quietHoursEnabled = true,
            quietStartHour = 22,
            quietStartMinute = 0,
            quietEndHour = 7,
            quietEndMinute = 0,
            allowCriticalDuringQuietHours = true
        )
        assertTrue(QuietHoursEvaluator.isInQuietHours(overnight, timeAt(23, 0)))
        assertTrue(QuietHoursEvaluator.isInQuietHours(overnight, timeAt(6, 59)))
        assertFalse(QuietHoursEvaluator.isInQuietHours(overnight, timeAt(7, 0)))
        assertFalse(QuietHoursEvaluator.isInQuietHours(overnight, timeAt(14, 0)))

        // Critical bypasses quiet hours when enabled; non-critical is suppressed
        assertFalse(QuietHoursEvaluator.shouldSuppressNotification(overnight, AlertSeverity.CRITICAL, timeAt(23, 0)))
        assertTrue(QuietHoursEvaluator.shouldSuppressNotification(overnight, AlertSeverity.HIGH, timeAt(23, 0)))

        val strictOvernight = overnight.copy(allowCriticalDuringQuietHours = false)
        assertTrue(QuietHoursEvaluator.shouldSuppressNotification(strictOvernight, AlertSeverity.CRITICAL, timeAt(23, 0)))

        // Same-day window
        val daytime = AlertRuleSettings(
            quietHoursEnabled = true,
            quietStartHour = 13,
            quietStartMinute = 0,
            quietEndHour = 15,
            quietEndMinute = 30
        )
        assertTrue(QuietHoursEvaluator.isInQuietHours(daytime, timeAt(14, 15)))
        assertFalse(QuietHoursEvaluator.isInQuietHours(daytime, timeAt(16, 0)))

        // Identical start and end means inactive
        assertFalse(QuietHoursEvaluator.isMinuteInRange(600, 10, 0, 10, 0))
    }

    @Test
    fun alertEngine_debouncesDeduplicatesAndResolvesInternetLost() {
        val engine = NetworkAlertEngine()
        val rules = AlertRuleSettings(minIssueDurationSec = 10, cooldownMinutes = 10)
        val offline = NetworkSnapshot(isOnline = false, isValidated = false, transport = NetworkTransport.NONE)
        val t0 = 1_700_000_000_000L

        // First sighting starts debounce timer; no alert yet
        assertTrue(engine.evaluate(offline, rules, nowMillis = t0).isEmpty())
        assertTrue(engine.evaluate(offline, rules, nowMillis = t0 + 5_000L).isEmpty())

        // After minIssueDurationSec, fires once
        val fired = engine.evaluate(offline, rules, nowMillis = t0 + 10_000L)
        assertEquals(1, fired.size)
        assertEquals("internet_lost", fired.first().alertKey)
        assertEquals(AlertSeverity.CRITICAL, fired.first().severity)
        assertFalse(fired.first().isResolution)

        // Repeated evaluation while still offline is deduplicated
        assertTrue(engine.evaluate(offline, rules, nowMillis = t0 + 30_000L).isEmpty())

        // Recovery emits resolution event
        val recovered = engine.evaluate(connectedWifiSnapshot(), rules, nowMillis = t0 + 40_000L)
        val resolved = recovered.firstOrNull { it.alertKey == "internet_lost" && it.isResolution }
        assertNotNull(resolved)
        assertEquals("Internet Restored", resolved?.title)
    }

    @Test
    fun alertEngine_enforcesCooldownAndPausedState() {
        val engine = NetworkAlertEngine()
        val rules = AlertRuleSettings(minIssueDurationSec = 0, cooldownMinutes = 15)
        val offline = NetworkSnapshot(isOnline = false, isValidated = false, transport = NetworkTransport.NONE)
        val t0 = 1_700_000_000_000L

        // Paused monitoring never emits
        assertTrue(engine.evaluate(offline, rules.copy(monitoringPaused = true), nowMillis = t0).isEmpty())

        // Fires once
        assertEquals(1, engine.evaluate(offline, rules, nowMillis = t0).size)
        // Recovers
        val back = engine.evaluate(connectedWifiSnapshot(), rules, nowMillis = t0 + 2_000L)
        assertTrue(back.any { it.isResolution })

        // Drops again within cooldown window -> suppressed
        val withinCooldown = engine.evaluate(offline, rules, nowMillis = t0 + 60_000L)
        assertFalse(withinCooldown.any { it.alertKey == "internet_lost" && !it.isResolution })

        // Drops again after cooldown window -> allowed
        val afterCooldown = engine.evaluate(offline, rules, nowMillis = t0 + 16L * 60_000L)
        assertTrue(afterCooldown.any { it.alertKey == "internet_lost" && !it.isResolution })
    }

    @Test
    fun alertEngine_detectsWifiTransitionsWeakSignalAndIgnoresMissingPermission() {
        val engine = NetworkAlertEngine()
        val rules = AlertRuleSettings(minIssueDurationSec = 0, cooldownMinutes = 1, sensitivity = AlertSensitivity.BALANCED)
        val t0 = 1_700_000_000_000L

        // Seed connected Wi-Fi
        assertTrue(engine.evaluate(connectedWifiSnapshot(rssi = -55), rules, nowMillis = t0).isEmpty())

        // Weak Wi-Fi detected
        val weakEvents = engine.evaluate(connectedWifiSnapshot(rssi = -82), rules, nowMillis = t0 + 1_000L)
        assertTrue(weakEvents.any { it.alertKey == "weak_wifi_signal" && !it.isResolution })

        // Transition to mobile with PERMISSION_DENIED + outOfService must NOT claim "no_cellular_signal"
        val deniedMobile = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.CELLULAR,
            activeTransport = "Mobile Data",
            wifiConnected = false,
            hasTelephonyHardware = true,
            cellularState = CellularRadioState.PERMISSION_DENIED,
            isCellularOutOfService = true
        )
        val transitionEvents = engine.evaluate(deniedMobile, rules, nowMillis = t0 + 2_000L)
        assertTrue(transitionEvents.any { it.alertKey == "wifi_disconnected" })
        assertFalse(transitionEvents.any { it.alertKey == "no_cellular_signal" })

        // Transition back to Wi-Fi emits wifi_connected
        val backWifi = engine.evaluate(connectedWifiSnapshot(rssi = -58), rules, nowMillis = t0 + 120_000L)
        assertTrue(backWifi.any { it.alertKey == "wifi_connected" && it.isResolution })
    }

    @Test
    fun alertEngine_detectsDiagnosticDnsInstabilityAndSlowSpeedRules() {
        val engine = NetworkAlertEngine()
        val rules = AlertRuleSettings(
            minIssueDurationSec = 0,
            cooldownMinutes = 1,
            sensitivity = AlertSensitivity.BALANCED
        )
        val now = 1_700_000_000_000L

        val diag = DiagnosticSessionEntity(
            id = 42L,
            timestamp = now - 60_000L,
            networkType = "Wi-Fi",
            internetStatus = "Internet Available",
            overallStatus = "Unstable",
            averageLatency = 165.0,
            averageJitter = 48.0,
            packetLossOrProbeFailureRate = 0.0,
            probeMethodLabel = "Probe failure rate",
            dnsStatus = "Failed",
            gatewayStatus = "Reachable",
            httpsStatus = "HTTP 204",
            summary = "High latency and jitter"
        )
        val singleDnsFailure = listOf(
            DnsDiagnosticEntity(
                sessionId = 42L,
                resolverAddress = "1.1.1.1",
                domain = "example.com",
                responseTime = null,
                resolvedAddress = null,
                success = false,
                timestamp = now - 30_000L
            )
        )
        val twoDnsFailures = singleDnsFailure + DnsDiagnosticEntity(
            sessionId = 42L,
            resolverAddress = "8.8.8.8",
            domain = "dns.google",
            responseTime = null,
            resolvedAddress = null,
            success = false,
            timestamp = now - 20_000L
        )
        val drops = (1..3).map {
            NetworkEventEntity(
                timestamp = now - it * 10_000L,
                eventType = NetworkEventTypes.CONNECTION_LOST,
                description = "Drop $it"
            )
        }
        val slowTests = listOf(
            SpeedTestEntity(
                id = 1L,
                timestamp = now - 10_000L,
                networkType = "Wi-Fi",
                downloadAverageMbps = 4.2,
                uploadAverageMbps = 2.0,
                testEndpoint = "https://example.com",
                testStatus = "Completed"
            ),
            SpeedTestEntity(
                id = 2L,
                timestamp = now - 20_000L,
                networkType = "Wi-Fi",
                downloadAverageMbps = 6.0,
                uploadAverageMbps = 2.5,
                testEndpoint = "https://example.com",
                testStatus = "Completed"
            )
        )

        // Single DNS failure should NOT fire dns_failure
        val firstPass = engine.evaluate(
            snapshot = connectedWifiSnapshot(),
            rules = rules,
            recentDiagnostics = listOf(diag),
            recentDns = singleDnsFailure,
            recentEvents = drops,
            recentSpeedTests = slowTests,
            nowMillis = now
        )
        val keys1 = firstPass.map { it.alertKey }.toSet()
        assertTrue("high_latency" in keys1)
        assertTrue("high_jitter" in keys1)
        assertTrue("network_instability" in keys1)
        assertTrue("slow_speed" in keys1)
        assertFalse("dns_failure" in keys1)

        // Two DNS failures fire dns_failure
        val secondPass = engine.evaluate(
            snapshot = connectedWifiSnapshot(),
            rules = rules,
            recentDiagnostics = listOf(diag),
            recentDns = twoDnsFailures,
            recentEvents = drops,
            recentSpeedTests = slowTests,
            nowMillis = now + 5_000L
        )
        assertTrue(secondPass.any { it.alertKey == "dns_failure" })

        // Disabled category is excluded
        engine.reset()
        val restrictedRules = rules.copy(enabledCategories = setOf(AlertCategory.CONNECTIVITY))
        val restrictedPass = engine.evaluate(
            snapshot = connectedWifiSnapshot(),
            rules = restrictedRules,
            recentDiagnostics = listOf(diag),
            recentDns = twoDnsFailures,
            recentEvents = drops,
            recentSpeedTests = slowTests,
            nowMillis = now + 10_000L
        )
        assertTrue(restrictedPass.isEmpty())
    }

    @Test
    fun alertRuleRepository_persistsRulesAndWidgetPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = AlertRuleRepository(context)
        repo.updateRules {
            it.copy(
                sensitivity = AlertSensitivity.HIGH,
                minIssueDurationSec = 25,
                cooldownMinutes = 30,
                quietHoursEnabled = true,
                quietStartHour = 21,
                quietEndHour = 6,
                allowCriticalDuringQuietHours = false,
                backgroundMonitoringEnabled = true,
                batteryConsciousMode = false,
                backgroundCheckIntervalMinutes = 30
            )
        }
        repo.updateWidgetPrefs {
            it.copy(
                showTrafficSourceLabel = false,
                showUploadOnSpeedometer = false,
                showSignalOnCompact = true,
                showTimestampOnCompact = false,
                staleThresholdMinutes = 45
            )
        }

        // Reload from a fresh repository instance to verify persistence
        val reloaded = AlertRuleRepository(context)
        val rules = reloaded.getRules()
        assertEquals(AlertSensitivity.HIGH, rules.sensitivity)
        assertEquals(25, rules.minIssueDurationSec)
        assertEquals(30, rules.cooldownMinutes)
        assertTrue(rules.quietHoursEnabled)
        assertEquals(21, rules.quietStartHour)
        assertEquals(6, rules.quietEndHour)
        assertFalse(rules.allowCriticalDuringQuietHours)
        assertTrue(rules.backgroundMonitoringEnabled)
        assertFalse(rules.batteryConsciousMode)
        assertEquals(30, rules.backgroundCheckIntervalMinutes)

        val wPrefs = reloaded.getWidgetPrefs()
        assertFalse(wPrefs.showTrafficSourceLabel)
        assertFalse(wPrefs.showUploadOnSpeedometer)
        assertTrue(wPrefs.showSignalOnCompact)
        assertFalse(wPrefs.showTimestampOnCompact)
        assertEquals(45, wPrefs.staleThresholdMinutes)
    }

    @Test
    fun notificationHistoryRepository_deduplicatesResolvesDeletesAndClears() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, HanDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = NotificationHistoryRepository(db.networkAlertDao())
            val startEvent = EvaluatedAlertEvent(
                alertKey = "internet_lost",
                category = AlertCategory.CONNECTIVITY,
                title = "Internet Disconnected",
                message = "Check your network connection.",
                networkType = "Offline",
                severity = AlertSeverity.CRITICAL,
                timestampMillis = 1_700_000_000_000L
            )
            val id1 = repo.recordEvent(startEvent, notified = true, suppressedByQuietHours = false)
            val id2 = repo.recordEvent(startEvent.copy(timestampMillis = 1_700_000_010_000L), notified = false, suppressedByQuietHours = false)
            assertEquals(id1, id2)
            assertEquals(1, repo.observeActive().first().size)

            // Resolving marks active row RESOLVED and records recovery entry
            repo.recordEvent(
                startEvent.copy(
                    title = "Internet Restored",
                    message = "Connection is back.",
                    isResolution = true,
                    timestampMillis = 1_700_000_060_000L
                ),
                notified = true,
                suppressedByQuietHours = false
            )
            assertTrue(repo.observeActive().first().isEmpty())
            val history = repo.observeRecent().first()
            assertEquals(2, history.size)
            assertTrue(history.all { it.status == AlertStatus.RESOLVED.storageKey })

            // Suppressed alert recorded with SUPPRESSED status
            val supId = repo.recordEvent(
                EvaluatedAlertEvent(
                    alertKey = "weak_wifi_signal",
                    category = AlertCategory.WIFI,
                    title = "Weak Wi-Fi Signal",
                    message = "Signal strength is low (-80 dBm).",
                    networkType = "Wi-Fi",
                    severity = AlertSeverity.LOW,
                    timestampMillis = 1_700_000_100_000L
                ),
                notified = false,
                suppressedByQuietHours = true
            )
            assertNotNull(supId)
            assertEquals(3, repo.observeRecent().first().size)

            repo.deleteAlert(supId!!)
            assertEquals(2, repo.observeRecent().first().size)

            repo.clearAll()
            assertTrue(repo.observeRecent().first().isEmpty())
        } finally {
            db.close()
        }
    }
}
