package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NetworkTransport
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.HanDiagnosticsRepository
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SignalDiagnosticEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.data.telemetry.DiagnosticsEngine
import com.example.data.telemetry.NetworkOptimizer
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.OptimizationActionOutcome
import com.example.data.telemetry.OptimizationPhase
import com.example.data.telemetry.calculateArithmeticMeanMbps
import com.example.data.telemetry.calculateThroughputMbps
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric & unit test suite verifying HAN Room offline persistence,
 * append-only history, date/network filters, CSV/JSON export, exact 8-second
 * speed test arithmetic mean math, and safe Android-compliant Network Optimization.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanRoomAndOptimizationTest {

    private fun buildInMemoryRepo(): Pair<HanDatabase, HanDiagnosticsRepository> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, HanDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = HanDiagnosticsRepository(
            diagnosticDao = db.signalDiagnosticDao(),
            speedTestDao = db.speedTestDao(),
            networkEventDao = db.networkEventDao()
        )
        return db to repo
    }

    @Test
    fun roomDatabase_persistsOfflineAcrossReopenAndNeverOverwritesHistory() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "han_restart_test_${System.currentTimeMillis()}.db"
        context.deleteDatabase(dbName)

        try {
            // Session 1: Insert diagnostic, speed test, and network event
            val db1 = Room.databaseBuilder(context, HanDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .build()
            val repo1 = HanDiagnosticsRepository(
                db1.signalDiagnosticDao(),
                db1.speedTestDao(),
                db1.networkEventDao()
            )

            val firstId = repo1.insertDiagnostic(
                SignalDiagnosticEntity(
                    id = 0L,
                    timestamp = 1_700_000_001_000L,
                    networkType = HanDiagnosticsRepository.NETWORK_TYPE_WIFI,
                    wifiSSID = "CampusWiFi",
                    wifiSignalDbm = -58,
                    wifiFrequency = 5180,
                    wifiChannel = 36,
                    wifiLinkSpeed = 433,
                    cellularOperator = null,
                    cellularNetworkType = null,
                    cellularSignalStrength = null,
                    lteRsrp = null,
                    lteRsrq = null,
                    lteSinr = null,
                    downloadSpeedMbps = 84.5,
                    uploadSpeedMbps = null,
                    pingMs = 19.2,
                    jitterMs = 2.1,
                    packetLossPercentage = 0.0,
                    connectionStatus = "Internet Verified",
                    signalQuality = "Good",
                    diagnosticSummary = "8s speed test completed on Wi-Fi"
                )
            )
            // Even if caller passes firstId, repository forces id = 0L so old record is never overwritten
            val secondId = repo1.insertDiagnostic(
                SignalDiagnosticEntity(
                    id = firstId,
                    timestamp = 1_700_000_009_000L,
                    networkType = HanDiagnosticsRepository.NETWORK_TYPE_MOBILE,
                    wifiSSID = null,
                    wifiSignalDbm = null,
                    wifiFrequency = null,
                    wifiChannel = null,
                    wifiLinkSpeed = null,
                    cellularOperator = "CarrierX",
                    cellularNetworkType = "5G NR",
                    cellularSignalStrength = -94,
                    lteRsrp = null,
                    lteRsrq = null,
                    lteSinr = null,
                    downloadSpeedMbps = 42.25,
                    uploadSpeedMbps = 11.75,
                    pingMs = 34.0,
                    jitterMs = 4.5,
                    packetLossPercentage = 0.0,
                    connectionStatus = "Internet Verified",
                    signalQuality = "Fair",
                    diagnosticSummary = "Mobile data diagnostic"
                )
            )
            assertNotEquals("Each new diagnostic must get a distinct auto-generated ID", firstId, secondId)

            repo1.insertSpeedTest(
                SpeedTestEntity(
                    timestamp = 1_700_000_009_000L,
                    networkType = HanDiagnosticsRepository.NETWORK_TYPE_MOBILE,
                    downloadAverageMbps = 42.25,
                    uploadAverageMbps = 11.75,
                    downloadDurationSeconds = 8.0,
                    uploadDurationSeconds = 8.0,
                    pingMs = 34.0,
                    jitterMs = 4.5,
                    testEndpoint = "Cloudflare Edge",
                    testStatus = "Completed"
                )
            )
            repo1.insertNetworkEvent(
                NetworkEventEntity(
                    timestamp = 1_700_000_009_500L,
                    eventType = HanDiagnosticsRepository.EVENT_OPTIMIZATION,
                    previousNetworkType = HanDiagnosticsRepository.NETWORK_TYPE_WIFI,
                    currentNetworkType = HanDiagnosticsRepository.NETWORK_TYPE_MOBILE,
                    description = "Safe network optimization finished"
                )
            )
            db1.close()

            // Session 2: Reopen database from disk -> all records must survive offline
            val db2 = Room.databaseBuilder(context, HanDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .build()
            val repo2 = HanDiagnosticsRepository(
                db2.signalDiagnosticDao(),
                db2.speedTestDao(),
                db2.networkEventDao()
            )

            val allDiagnostics = repo2.allDiagnostics.first()
            assertEquals(2, allDiagnostics.size)
            assertEquals(secondId, repo2.latestDiagnostic.first()?.id)
            assertEquals(1, repo2.allSpeedTests.first().size)
            assertEquals(1, repo2.allNetworkEvents.first().size)

            // Verify nullable field stays null (never fabricated as 0)
            val wifiRecord = allDiagnostics.first { it.id == firstId }
            assertNull(wifiRecord.uploadSpeedMbps)
            assertNull(wifiRecord.cellularSignalStrength)
            assertEquals(-58, wifiRecord.wifiSignalDbm)

            db2.close()
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun roomQueries_filterByDateAndNetworkTypeDeleteAndExportCsvJson() = runBlocking {
        val (db, repo) = buildInMemoryRepo()
        try {
            val id1 = repo.insertDiagnostic(
                SignalDiagnosticEntity(
                    timestamp = 1_000L,
                    networkType = HanDiagnosticsRepository.NETWORK_TYPE_WIFI,
                    wifiSSID = "Office \"A\", 5G",
                    wifiSignalDbm = -52,
                    wifiFrequency = 5220,
                    wifiChannel = 44,
                    wifiLinkSpeed = 866,
                    cellularOperator = null,
                    cellularNetworkType = null,
                    cellularSignalStrength = null,
                    lteRsrp = null,
                    lteRsrq = null,
                    lteSinr = null,
                    downloadSpeedMbps = 110.5,
                    uploadSpeedMbps = null,
                    pingMs = 15.0,
                    jitterMs = 1.5,
                    packetLossPercentage = 0.0,
                    connectionStatus = "Internet Verified",
                    signalQuality = "Good",
                    diagnosticSummary = "Wi-Fi check"
                )
            )
            val id2 = repo.insertDiagnostic(
                SignalDiagnosticEntity(
                    timestamp = 5_000L,
                    networkType = HanDiagnosticsRepository.NETWORK_TYPE_MOBILE,
                    wifiSSID = null,
                    wifiSignalDbm = null,
                    wifiFrequency = null,
                    wifiChannel = null,
                    wifiLinkSpeed = null,
                    cellularOperator = "TestNet",
                    cellularNetworkType = "LTE",
                    cellularSignalStrength = -102,
                    lteRsrp = -102,
                    lteRsrq = -11,
                    lteSinr = 9,
                    downloadSpeedMbps = 24.4,
                    uploadSpeedMbps = 8.8,
                    pingMs = 45.0,
                    jitterMs = 6.0,
                    packetLossPercentage = 0.0,
                    connectionStatus = "Internet Verified",
                    signalQuality = "Weak",
                    diagnosticSummary = "LTE check"
                )
            )

            // Filter by date range
            val inRange = repo.observeDiagnosticsByDateRange(2_000L, 6_000L).first()
            assertEquals(1, inRange.size)
            assertEquals(id2, inRange.first().id)

            // Filter by network type
            val wifiOnly = repo.observeDiagnosticsByNetworkType(HanDiagnosticsRepository.NETWORK_TYPE_WIFI).first()
            assertEquals(1, wifiOnly.size)
            assertEquals(id1, wifiOnly.first().id)

            val mobileOnly = repo.observeDiagnosticsByNetworkType(HanDiagnosticsRepository.NETWORK_TYPE_MOBILE).first()
            assertEquals(1, mobileOnly.size)
            assertEquals(id2, mobileOnly.first().id)

            // Offline CSV export preserves nullable values as blank cells and escapes commas/quotes
            val csv = repo.buildRoomCsvExport()
            val lines = csv.trim().lines()
            assertEquals(3, lines.size)
            assertTrue(lines[0].startsWith("id,timestamp_utc,network_type,wifi_ssid"))
            val wifiLine = lines.first { it.contains("Office") }
            assertTrue(wifiLine.contains("\"Office \"\"A\"\", 5G\""))
            assertTrue("Null uploadSpeedMbps must stay empty in CSV", wifiLine.contains(",110.50,,15.00,"))

            // Offline JSON export contains valid arrays for all tables
            val jsonStr = repo.buildRoomJsonExport()
            val root = JSONObject(jsonStr)
            assertEquals("han-room-history-export", root.getString("format"))
            assertEquals(2, root.getJSONArray("signalDiagnostics").length())

            // Delete individual record
            repo.deleteDiagnostic(id1)
            assertEquals(1, repo.allDiagnostics.first().size)
            assertEquals(id2, repo.allDiagnostics.first().first().id)

            // Delete all history
            repo.deleteAllHistory()
            assertTrue(repo.allDiagnostics.first().isEmpty())
            assertTrue(repo.allSpeedTests.first().isEmpty())
            assertTrue(repo.allNetworkEvents.first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun speedTestMath_eightSecondArithmeticMeanIsExactAndFiltersInvalidSamples() {
        // Formula: (Transferred Bytes * 8) / (Elapsed Seconds * 1,000,000)
        // 1,250,000 bytes over 0.5s = 20.0 Mbps
        val sample1 = calculateThroughputMbps(1_250_000L, 0.5)!!
        val sample2 = calculateThroughputMbps(2_500_000L, 0.5)!! // 40.0 Mbps
        val sample3 = calculateThroughputMbps(3_750_000L, 0.5)!! // 60.0 Mbps
        assertEquals(20.0, sample1, 0.0001)
        assertEquals(40.0, sample2, 0.0001)
        assertEquals(60.0, sample3, 0.0001)

        // Arithmetic mean of valid samples = (20 + 40 + 60) / 3 = 40.0 Mbps
        val mean = calculateArithmeticMeanMbps(
            listOf(sample1, 0.0, -5.0, Double.NaN, Double.POSITIVE_INFINITY, sample2, sample3)
        )
        assertNotNull(mean)
        assertEquals(40.0, mean!!, 0.0001)
        assertNull(calculateArithmeticMeanMbps(emptyList()))
        assertNull(calculateArithmeticMeanMbps(listOf(0.0, -1.0, Double.NaN)))
    }

    @Test
    fun networkOptimizer_runsSafeChecksDetectsWeakWifiAndNeverClaimsAutoAirplaneToggle() = runBlocking {
        val optimizer = NetworkOptimizer(DiagnosticsEngine())
        val weakWifiSnapshot = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiSsid = "WeakRouter",
            wifiRssiDbm = -82,
            gatewayAddress = null,
            timestampMillis = 100_000L
        )

        var resumed = false
        val result = optimizer.runSafeOptimization(
            beforeSnapshot = weakWifiSnapshot,
            refreshSnapshot = { weakWifiSnapshot.copy(wifiRssiDbm = -79, timestampMillis = 101_000L) },
            resumeMonitoring = { resumed = true },
            dnsHostname = "127.0.0.1"
        )

        assertTrue("Monitoring must be resumed during optimization", resumed)
        assertEquals(OptimizationPhase.COMPLETED, result.phase)
        assertNotNull(result.beforeSnapshot)
        assertNotNull(result.afterSnapshot)
        assertEquals(-82, result.beforeSnapshot?.wifiSignalDbm)
        assertEquals(-79, result.afterSnapshot?.wifiSignalDbm)

        // Weak Wi-Fi condition detected with suggestion to move closer to router
        assertTrue(
            "Weak Wi-Fi should trigger move-closer recommendation",
            result.recommendations.any { it.contains("Move closer to the router", ignoreCase = true) }
        )

        // Airplane Mode MUST always be reported as manual intervention required (never falsely automated)
        val airplaneItem = result.actionsAttempted.firstOrNull { it.code == "AIRPLANE_MODE_RESTRICTION" }
        assertNotNull("Airplane Mode honesty item must be present", airplaneItem)
        assertEquals(OptimizationActionOutcome.MANUAL_REQUIRED, airplaneItem!!.outcome)
        assertTrue(airplaneItem.detail.contains("does not allow", ignoreCase = true))
        assertFalse(result.actionsCompleted.any { it.code == "AIRPLANE_MODE_RESTRICTION" })
    }

    @Test
    fun feedbackManager_deduplicatesNotificationsAndHandlesLoadingAndAutoDismiss() {
        val manager = com.example.ui.components.HanFeedbackManager()

        manager.showLoading("Optimizing network…")
        val loading = manager.currentFeedback.value
        assertNotNull(loading)
        assertEquals(com.example.ui.components.FeedbackType.LOADING, loading!!.type)
        assertNull("Loading notification must remain visible until dismissed or replaced", loading.durationMillis)

        // Duplicate notification with same message and type must not emit a new ID
        manager.showLoading("Optimizing network…")
        assertEquals(loading.id, manager.currentFeedback.value?.id)

        // Replacing loading with short success message sets auto-dismiss duration
        manager.showSuccess("Optimization completed")
        val success = manager.currentFeedback.value
        assertNotNull(success)
        assertEquals(com.example.ui.components.FeedbackType.SUCCESS, success!!.type)
        assertEquals("Optimization completed", success.message)
        assertNotNull(success.durationMillis)
        assertTrue(success.durationMillis!! in 2000L..3000L)

        // Dismiss clears notification
        manager.dismiss(success.id)
        assertNull(manager.currentFeedback.value)
    }

    @Test
    fun networkStatusTracker_distinguishesConditionsAvoidsFalseNoSignalAndNotifiesRecovery() {
        val tracker = com.example.data.telemetry.NetworkStatusNotificationTracker()

        // 1. Healthy Wi-Fi online baseline -> no unsolicited alert
        val healthyWifi = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiRssiDbm = -58,
            wifiStatus = com.example.data.local.MetricStatus.ACTUAL,
            isWifiEnabled = true
        )
        assertNull(tracker.evaluateTransition(healthyWifi))

        // 2. Weak Wi-Fi signal emits amber warning ONCE, then does NOT repeat while unchanged
        val weakWifi = healthyWifi.copy(wifiRssiDbm = -80)
        val weakAlert = tracker.evaluateTransition(weakWifi)
        assertNotNull(weakAlert)
        assertEquals("Weak Wi-Fi signal", weakAlert!!.message)
        assertEquals(com.example.ui.components.FeedbackType.WARNING, weakAlert.type)
        assertNull("Unchanged weak Wi-Fi must not repeat notification", tracker.evaluateTransition(weakWifi.copy(wifiRssiDbm = -79)))

        // 3. Missing permission / unavailable metric MUST NEVER emit "No Wi-Fi signal" or "No mobile signal"
        val wifiNoPerm = healthyWifi.copy(
            wifiRssiDbm = null,
            wifiStatus = com.example.data.local.MetricStatus.PERMISSION_DENIED,
            hasLocationPermission = false
        )
        assertNull("Missing permission must never trigger No Wi-Fi signal", tracker.evaluateTransition(wifiNoPerm))

        val wifiRefreshNoPerm = com.example.data.telemetry.NetworkStatusNotificationTracker.evaluateWifiRefresh(wifiNoPerm)
        assertEquals("Permission required", wifiRefreshNoPerm.message)

        val wifiLocOff = wifiNoPerm.copy(hasLocationPermission = true, isLocationServicesEnabled = false)
        assertEquals("Location is off", com.example.data.telemetry.NetworkStatusNotificationTracker.evaluateWifiRefresh(wifiLocOff).message)

        // 4. Wi-Fi disconnect -> offline -> Airplane Mode -> Connection restored (green)
        val wifiDisconnected = healthyWifi.copy(
            isOnline = false,
            isValidated = false,
            transport = NetworkTransport.NONE,
            wifiConnected = false
        )
        val discAlert = tracker.evaluateTransition(wifiDisconnected)
        assertEquals("Wi-Fi disconnected", discAlert?.message)

        val airplaneOn = wifiDisconnected.copy(isAirplaneModeOn = true)
        val airAlert = tracker.evaluateTransition(airplaneOn)
        assertEquals("Airplane Mode is on", airAlert?.message)
        assertEquals(com.example.ui.components.FeedbackType.WARNING, airAlert?.type)

        val restored = healthyWifi.copy(isAirplaneModeOn = false)
        val restoredAlert = tracker.evaluateTransition(restored)
        assertNotNull(restoredAlert)
        assertEquals("Connection restored", restoredAlert!!.message)
        assertEquals(com.example.ui.components.FeedbackType.SUCCESS, restoredAlert.type)

        // 5. Device/mobile checks: no telephony hardware vs SIM absent vs out of service
        val noTelephony = NetworkSnapshot(
            hasTelephonyHardware = false,
            cellularState = com.example.data.telemetry.CellularRadioState.NO_TELEPHONY_HARDWARE
        )
        assertEquals("Feature not supported", com.example.data.telemetry.NetworkStatusNotificationTracker.evaluateMobileRefresh(noTelephony).message)

        val noSim = NetworkSnapshot(
            hasTelephonyHardware = true,
            cellularState = com.example.data.telemetry.CellularRadioState.NO_SIM
        )
        assertEquals("SIM not detected", com.example.data.telemetry.NetworkStatusNotificationTracker.evaluateMobileRefresh(noSim).message)

        // 6. Speed test condition mapping
        assertEquals(
            "Test interrupted",
            com.example.data.telemetry.NetworkStatusNotificationTracker.evaluateSpeedTestError(
                com.example.data.telemetry.HanError.TestInterrupted("Switched"),
                healthyWifi
            ).message
        )
        assertEquals(
            "Connection too slow",
            com.example.data.telemetry.NetworkStatusNotificationTracker.evaluateSpeedTestError(
                com.example.data.telemetry.HanError.ConnectionTooSlow("Timed out"),
                healthyWifi
            ).message
        )
        assertEquals(
            "Speed test unavailable",
            com.example.data.telemetry.NetworkStatusNotificationTracker.evaluateSpeedTestError(
                com.example.data.telemetry.HanError.EndpointUnavailable("Edge"),
                healthyWifi
            ).message
        )
        assertEquals(
            "Connection too slow",
            com.example.data.telemetry.NetworkStatusNotificationTracker.evaluateSpeedTestSuccess(
                com.example.data.telemetry.SpeedTestSummary(0.2, 0.1, 180.0, 40.0, 5.0, 16_000L, "Edge")
            ).message
        )
        assertEquals(
            "Test completed",
            com.example.data.telemetry.NetworkStatusNotificationTracker.evaluateSpeedTestSuccess(
                com.example.data.telemetry.SpeedTestSummary(45.0, 18.0, 22.0, 3.0, 0.0, 16_000L, "Edge")
            ).message
        )
    }
}
