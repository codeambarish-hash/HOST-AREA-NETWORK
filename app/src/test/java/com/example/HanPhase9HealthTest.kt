package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NetworkTransport
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.NetworkHealthReportEntity
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.telemetry.CellularRadioState
import com.example.data.telemetry.NetworkSnapshot
import com.example.health.HealthEvaluationInputs
import com.example.health.HealthProblemDetector
import com.example.health.HealthReportRepository
import com.example.health.HealthStatus
import com.example.health.NetworkHealthScorer
import com.example.health.StabilityAnalyzer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanPhase9HealthTest {

    private lateinit var db: HanDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            HanDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun scorer_offlineReturnsZeroAndNoConnection() {
        val snap = NetworkSnapshot(isOnline = false, isValidated = false, transport = NetworkTransport.NONE)
        val result = NetworkHealthScorer.evaluate(snap, HealthEvaluationInputs())
        assertEquals(0, result.overallScore)
        assertEquals(HealthStatus.NO_CONNECTION, result.status)
    }

    @Test
    fun scorer_excellentWifiWithGoodMetrics() {
        val snap = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiRssiDbm = -48
        )
        val result = NetworkHealthScorer.evaluate(
            snap,
            HealthEvaluationInputs(
                latencyMs = 22.0,
                packetLossPercent = 0.0,
                dnsResolved = true,
                dnsMs = 35L,
                downloadMbps = 120.0,
                uploadMbps = 35.0,
                stabilityPercent = 98.0,
                interruptionCount = 0
            )
        )
        assertTrue("Expected >= 85 but got ${result.overallScore}", result.overallScore >= 85)
        assertEquals(HealthStatus.EXCELLENT, result.status)
        assertEquals(7, result.evaluatedDimensions)
        assertEquals(0, result.unavailableDimensions)
    }

    @Test
    fun scorer_distinguishesUnavailableFromFailed() {
        val snap = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiRssiDbm = -52
        )
        val unavailableResult = NetworkHealthScorer.evaluate(snap, HealthEvaluationInputs())
        val failedResult = NetworkHealthScorer.evaluate(
            snap,
            HealthEvaluationInputs(dnsResolved = false, dnsProbeFailed = true, latencyProbeFailed = true)
        )
        assertTrue(unavailableResult.unavailableDimensions >= 4)
        assertTrue(
            "Unavailable (${unavailableResult.overallScore}) must score higher than failed probes (${failedResult.overallScore})",
            unavailableResult.overallScore > failedResult.overallScore
        )
    }

    @Test
    fun detector_detectsCaptivePortalAndCapsScore() {
        val snap = NetworkSnapshot(
            isOnline = true,
            isValidated = false,
            isCaptivePortal = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiRssiDbm = -55
        )
        val inputs = HealthEvaluationInputs()
        val stability = StabilityAnalyzer.analyze(emptyList(), emptyList(), emptyList())
        val score = NetworkHealthScorer.evaluate(snap, inputs)
        val detection = HealthProblemDetector.detect(snap, inputs, stability)

        assertTrue(score.overallScore <= 45)
        assertTrue(detection.issues.any { it.id == "captive_portal" })
        assertTrue(detection.recommendations.any { it.id == "rec_captive_portal" })
    }

    @Test
    fun detector_respectsPermissionAndHardwareGuardsForCellular() {
        val noPermSnap = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            hasTelephonyHardware = true,
            cellularState = CellularRadioState.PERMISSION_DENIED,
            isCellularOutOfService = true
        )
        val stability = StabilityAnalyzer.analyze(emptyList(), emptyList(), emptyList())
        val detection = HealthProblemDetector.detect(noPermSnap, HealthEvaluationInputs(), stability)
        assertTrue(detection.issues.none { it.id == "no_mobile_signal" })

        val noHwSnap = noPermSnap.copy(hasTelephonyHardware = false, cellularState = CellularRadioState.NO_TELEPHONY_HARDWARE)
        val detection2 = HealthProblemDetector.detect(noHwSnap, HealthEvaluationInputs(), stability)
        assertTrue(detection2.issues.none { it.id == "no_mobile_signal" })
    }

    @Test
    fun stabilityAnalyzer_computesInterruptionsLatencyStdDevAndSignalSpread() {
        val now = 1_700_000_000_000L
        val events = listOf(
            NetworkEventEntity(timestamp = now - 3_600_000L, eventType = "CONNECTION_LOST", description = "Dropped"),
            NetworkEventEntity(timestamp = now - 3_500_000L, eventType = "CONNECTION_RESTORED", description = "Back", currentState = "VALIDATED"),
            NetworkEventEntity(timestamp = now - 2_000_000L, eventType = "WIFI_DISCONNECTED", description = "Drop 2"),
            NetworkEventEntity(timestamp = now - 90_000_000L, eventType = "CONNECTION_LOST", description = "Yesterday drop")
        )
        val signals = listOf(
            SignalMeasurementEntity(timestamp = now - 1_000_000L, networkType = "WIFI", wifiRssi = -52),
            SignalMeasurementEntity(timestamp = now - 500_000L, networkType = "WIFI", wifiRssi = -70)
        )
        val sessions = listOf(
            DiagnosticSessionEntity(timestamp = now - 900_000L, networkType = "WIFI", internetStatus = "Validated", overallStatus = "Healthy", averageLatency = 30.0, packetLossOrProbeFailureRate = 0.0, summary = "ok"),
            DiagnosticSessionEntity(timestamp = now - 300_000L, networkType = "WIFI", internetStatus = "Validated", overallStatus = "Healthy", averageLatency = 50.0, packetLossOrProbeFailureRate = 0.0, summary = "ok")
        )

        val report = StabilityAnalyzer.analyze(events, signals, sessions, nowMillis = now)
        assertEquals(2, report.interruptionCount)
        assertEquals(1, report.recoveryCount)
        assertEquals(90.0, report.stabilityPercent!!, 0.01)
        assertEquals(40.0, report.meanLatencyMs!!, 0.01)
        assertEquals(10.0, report.latencyStdDevMs!!, 0.01)
        assertEquals(-70, report.signalMinDbm)
        assertEquals(-52, report.signalMaxDbm)
        assertEquals(18, report.signalSpreadDbm)
        assertNotNull(report.historicalDeltaPercent)
    }

    @Test
    fun reportRepository_crudAndSideBySideComparison() = runBlocking {
        val repo = HealthReportRepository(db.networkHealthReportDao())
        val olderId = repo.insert(
            NetworkHealthReportEntity(
                timestamp = 1_000L,
                networkType = "Wi-Fi",
                healthScore = 54,
                statusLabel = "Fair",
                stabilityPercent = 72.0,
                latencyMs = 130.0,
                signalDbm = -78,
                summaryText = "Older report"
            )
        )
        val newerId = repo.insert(
            NetworkHealthReportEntity(
                timestamp = 2_000L,
                networkType = "Wi-Fi",
                healthScore = 88,
                statusLabel = "Excellent",
                stabilityPercent = 96.0,
                latencyMs = 34.0,
                signalDbm = -56,
                summaryText = "Newer report"
            )
        )

        val all = repo.getAllSnapshot()
        assertEquals(2, all.size)
        val comparison = HealthReportRepository.compareReports(all[0], all[1])
        assertEquals(34, comparison.scoreDelta)
        assertEquals(24.0, comparison.stabilityDeltaPercent!!, 0.01)
        assertEquals(-96.0, comparison.latencyDeltaMs!!, 0.01)
        assertEquals(22, comparison.signalDeltaDbm)
        assertNull(comparison.packetLossDeltaPercent)

        repo.deleteById(olderId)
        assertEquals(1, repo.getAllSnapshot().size)
        assertEquals(newerId, repo.getLatestSnapshot()?.id)
        repo.deleteAll()
        assertEquals(0, repo.getAllSnapshot().size)
    }
}
