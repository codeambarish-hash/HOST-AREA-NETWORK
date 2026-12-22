package com.example

import com.example.data.local.NetworkTransport
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.data.telemetry.NetworkSnapshot
import com.example.mapping.LocationNodeCategory
import com.example.mapping.LocationStatsSummary
import com.example.monitoring.NetworkEventTypes
import com.example.optimization.NetworkProblemDetector
import com.example.optimization.OptimizationMeasurementBaseline
import com.example.optimization.OptimizationOutcome
import com.example.optimization.OptimizationPriority
import com.example.optimization.OptimizationRecommendationEngine
import com.example.optimization.OptimizationVerificationEngine
import com.example.optimization.ProblemType
import com.example.optimization.TroubleshootingWorkflowEngine
import com.example.optimization.TroubleshootingWorkflowType
import com.example.optimization.WorkflowStepKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HanPhase6OptimizationTest {

    private val now = 1_750_000_000_000L

    private fun baseSnapshot(
        isOnline: Boolean = true,
        isValidated: Boolean = true,
        transport: NetworkTransport = NetworkTransport.WIFI,
        activeTransport: String = "Wi-Fi",
        wifiConnected: Boolean = true,
        wifiRssiDbm: Int? = -58,
        nrSsRsrpDbm: Int? = null,
        lteRsrpDbm: Int? = null
    ) = NetworkSnapshot(
        isOnline = isOnline,
        isValidated = isValidated,
        transport = transport,
        activeTransport = activeTransport,
        wifiConnected = wifiConnected,
        wifiRssiDbm = wifiRssiDbm,
        nrSsRsrpDbm = nrSsRsrpDbm,
        lteRsrpDbm = lteRsrpDbm
    )

    private fun detect(
        snapshot: NetworkSnapshot = baseSnapshot(),
        signals: List<SignalMeasurementEntity> = emptyList(),
        diagnostics: List<DiagnosticSessionEntity> = emptyList(),
        dns: List<DnsDiagnosticEntity> = emptyList(),
        events: List<NetworkEventEntity> = emptyList(),
        speedTests: List<SpeedTestEntity> = emptyList(),
        locations: List<LocationStatsSummary> = emptyList()
    ) = NetworkProblemDetector.detectProblems(
        snapshot = snapshot,
        recentSignalMeasurements = signals,
        recentDiagnostics = diagnostics,
        recentDnsRecords = dns,
        recentEvents = events,
        recentSpeedTests = speedTests,
        locationSummaries = locations,
        nowMillis = now
    )

    @Test
    fun `detects offline and wifi connected without internet`() {
        val offlineProblems = detect(
            snapshot = baseSnapshot(
                isOnline = false,
                isValidated = false,
                transport = NetworkTransport.NONE,
                activeTransport = "Offline",
                wifiConnected = false,
                wifiRssiDbm = null
            )
        )
        assertTrue(offlineProblems.any { it.type == ProblemType.INTERNET_UNAVAILABLE && it.severity == OptimizationPriority.CRITICAL })

        val noInternetWifi = detect(
            snapshot = baseSnapshot(
                isOnline = true,
                isValidated = false,
                transport = NetworkTransport.WIFI,
                activeTransport = "Wi-Fi",
                wifiConnected = true,
                wifiRssiDbm = -55
            )
        )
        assertTrue(noInternetWifi.any { it.type == ProblemType.WIFI_NO_INTERNET && it.severity == OptimizationPriority.CRITICAL })
    }

    @Test
    fun `detects weak wifi and poor cellular signal`() {
        val weakWifi = detect(
            snapshot = baseSnapshot(wifiRssiDbm = -84)
        )
        val wifiProb = weakWifi.firstOrNull { it.type == ProblemType.WEAK_WIFI }
        assertNotNull(wifiProb)
        assertEquals(OptimizationPriority.HIGH, wifiProb?.severity)

        val poorCell = detect(
            snapshot = baseSnapshot(
                transport = NetworkTransport.CELLULAR,
                activeTransport = "Mobile Data",
                wifiConnected = false,
                wifiRssiDbm = null,
                lteRsrpDbm = -116
            )
        )
        val cellProb = poorCell.firstOrNull { it.type == ProblemType.POOR_CELLULAR }
        assertNotNull(cellProb)
        assertEquals(OptimizationPriority.HIGH, cellProb?.severity)
    }

    @Test
    fun `dns requires repeated failures and ignores single failure`() {
        val singleFailure = detect(
            dns = listOf(
                DnsDiagnosticEntity(
                    sessionId = 1L,
                    resolverAddress = "8.8.8.8",
                    domain = "example.com",
                    responseTime = null,
                    resolvedAddress = null,
                    success = false,
                    timestamp = now - 5_000L
                )
            )
        )
        assertFalse(singleFailure.any { it.type == ProblemType.DNS_FAILURE })

        val repeatedFailures = detect(
            dns = listOf(
                DnsDiagnosticEntity(
                    sessionId = 1L,
                    resolverAddress = "8.8.8.8",
                    domain = "example.com",
                    responseTime = null,
                    resolvedAddress = null,
                    success = false,
                    timestamp = now - 5_000L
                ),
                DnsDiagnosticEntity(
                    sessionId = 2L,
                    resolverAddress = "8.8.8.8",
                    domain = "example.org",
                    responseTime = null,
                    resolvedAddress = null,
                    success = false,
                    timestamp = now - 10_000L
                )
            )
        )
        assertTrue(repeatedFailures.any { it.type == ProblemType.DNS_FAILURE && it.severity == OptimizationPriority.HIGH })
    }

    @Test
    fun `detects high latency, jitter, interruptions, slow download, and weak location`() {
        val problems = detect(
            diagnostics = listOf(
                DiagnosticSessionEntity(
                    timestamp = now - 60_000L,
                    networkType = "Wi-Fi",
                    internetStatus = "Internet Available",
                    overallStatus = "Unstable",
                    averageLatency = 190.0,
                    averageJitter = 55.0,
                    gatewayStatus = "Unreachable",
                    summary = "High delay"
                ),
                DiagnosticSessionEntity(
                    timestamp = now - 120_000L,
                    networkType = "Wi-Fi",
                    internetStatus = "Internet Available",
                    overallStatus = "Unstable",
                    averageLatency = 185.0,
                    averageJitter = 52.0,
                    summary = "High delay"
                )
            ),
            events = (1..4).map {
                NetworkEventEntity(
                    timestamp = now - it * 30_000L,
                    eventType = NetworkEventTypes.CONNECTION_LOST,
                    description = "Drop $it"
                )
            },
            speedTests = listOf(
                SpeedTestEntity(
                    timestamp = now - 10_000L,
                    networkType = "Wi-Fi",
                    downloadAverageMbps = 6.5,
                    testEndpoint = "https://example.com",
                    testStatus = "COMPLETED"
                ),
                SpeedTestEntity(
                    timestamp = now - 20_000L,
                    networkType = "Wi-Fi",
                    downloadAverageMbps = 8.0,
                    testEndpoint = "https://example.com",
                    testStatus = "COMPLETED"
                )
            ),
            locations = listOf(
                LocationStatsSummary(
                    locationId = 7L,
                    locationName = "Bedroom",
                    breadcrumb = "Home > Bedroom",
                    category = LocationNodeCategory.ROOM,
                    totalCount = 3,
                    wifiCount = 3,
                    mobileCount = 0,
                    latestMeasurement = null,
                    lastTestedAt = now - 5_000L,
                    avgWifiRssi = -79.0,
                    bestWifiRssi = -76,
                    avgCellularDbm = null,
                    bestCellularDbm = null,
                    avgDownloadMbps = null,
                    bestDownloadMbps = null,
                    avgUploadMbps = null,
                    bestUploadMbps = null,
                    avgLatencyMs = null,
                    bestLatencyMs = null,
                    avgJitterMs = null,
                    avgProbeFailureRate = null,
                    wifiRssiStdDev = 2.0,
                    unstableCount = 0,
                    firstTestedAt = now - 30_000L,
                    dominantNetwork = "Wi-Fi"
                )
            )
        )

        assertTrue(problems.any { it.type == ProblemType.HIGH_LATENCY })
        assertTrue(problems.any { it.type == ProblemType.HIGH_JITTER })
        assertTrue(problems.any { it.type == ProblemType.GATEWAY_ISSUE })
        assertTrue(problems.any { it.type == ProblemType.UNSTABLE_CONNECTION })
        assertTrue(problems.any { it.type == ProblemType.SLOW_DOWNLOAD })
        assertTrue(problems.any { it.type == ProblemType.LOCATION_WEAK_SIGNAL })
        // Ordered by severity sortRank ascending (most severe first)
        assertEquals(problems.sortedBy { it.severity.sortRank }, problems)
        // Unique problem keys
        assertEquals(problems.size, problems.map { it.problemKey }.toSet().size)
    }

    @Test
    fun `recommendation engine suppresses duplicates and dismissed ids`() {
        val problems = detect(
            snapshot = baseSnapshot(isValidated = false, wifiRssiDbm = -80)
        )
        val duplicated = problems + problems.first()
        val firstRun = OptimizationRecommendationEngine.generate(duplicated, bestSavedLocationHint = "Living Room")
        assertEquals(problems.size, firstRun.size)
        assertEquals(firstRun.sortedBy { it.priority.sortRank }, firstRun)
        firstRun.forEach { rec ->
            assertTrue(rec.evidence.isNotBlank())
            assertTrue(rec.possibleCause.isNotBlank())
            assertTrue(rec.suggestedAction.isNotBlank())
            assertTrue(rec.expectedPurpose.isNotBlank())
            assertTrue(rec.riskLevel.isNotBlank())
            assertTrue(rec.verificationProcedure.isNotBlank())
        }

        val dismissed = firstRun.first().id
        val secondRun = OptimizationRecommendationEngine.generate(duplicated, dismissedIds = setOf(dismissed))
        assertFalse(secondRun.any { it.id == dismissed })
    }

    @Test
    fun `workflow engine supports start, advance, skip optional, and resume`() {
        val problem = detect(snapshot = baseSnapshot(isValidated = false)).first()
        val baseline = OptimizationMeasurementBaseline(
            timestampMillis = now,
            networkType = "Wi-Fi",
            wifiRssiDbm = -75,
            internetValidated = false
        )
        var state = TroubleshootingWorkflowEngine.startWorkflow(
            sessionId = 42L,
            problem = problem,
            workflowType = TroubleshootingWorkflowType.WIFI_NO_INTERNET,
            baseline = baseline
        )
        assertEquals(0, state.currentStepIndex)
        assertEquals(WorkflowStepKind.AUTO_CHECK, state.currentStep?.kind)

        state = TroubleshootingWorkflowEngine.advanceAfterComplete(state, 0, note = "Captured")
        state = TroubleshootingWorkflowEngine.advanceAfterComplete(state, 1, note = "Checked DNS")
        assertEquals(2, state.currentStepIndex)
        assertTrue(state.currentStep?.optional == true)

        state = TroubleshootingWorkflowEngine.advanceAfterSkip(state, 2)
        assertEquals(3, state.currentStepIndex)
        assertTrue(2 in state.skippedSteps)
        assertTrue(state.progressFraction > 0.5f)

        val resumed = TroubleshootingWorkflowEngine.resumeWorkflow(
            sessionId = 42L,
            problemKey = problem.problemKey,
            problemType = problem.type,
            problemTitle = problem.title,
            workflowType = TroubleshootingWorkflowType.WIFI_NO_INTERNET,
            savedStepIndex = 3
        )
        assertEquals(3, resumed.currentStepIndex)
        assertEquals(setOf(0, 1, 2), resumed.completedSteps)
    }

    @Test
    fun `verification engine classifies improved, decreased, unchanged, and inconclusive`() {
        val improved = OptimizationVerificationEngine.compare(
            baseline = OptimizationMeasurementBaseline(
                timestampMillis = now - 60_000L,
                networkType = "Wi-Fi",
                wifiRssiDbm = -78,
                latencyMs = 85.0,
                downloadMbps = 12.0
            ),
            after = OptimizationMeasurementBaseline(
                timestampMillis = now,
                networkType = "Wi-Fi",
                wifiRssiDbm = -62,
                latencyMs = 34.0,
                downloadMbps = 31.0
            )
        )
        assertEquals(OptimizationOutcome.IMPROVED, improved.outcome)
        assertFalse(improved.networkChanged)
        assertEquals(3, improved.comparableMetricCount)

        val decreased = OptimizationVerificationEngine.compare(
            baseline = OptimizationMeasurementBaseline(
                timestampMillis = now - 60_000L,
                networkType = "Wi-Fi",
                wifiRssiDbm = -60,
                latencyMs = 25.0
            ),
            after = OptimizationMeasurementBaseline(
                timestampMillis = now,
                networkType = "Wi-Fi",
                wifiRssiDbm = -74,
                latencyMs = 68.0
            )
        )
        assertEquals(OptimizationOutcome.DECREASED, decreased.outcome)

        val unchanged = OptimizationVerificationEngine.compare(
            baseline = OptimizationMeasurementBaseline(
                timestampMillis = now - 60_000L,
                networkType = "Wi-Fi",
                wifiRssiDbm = -65,
                latencyMs = 30.0
            ),
            after = OptimizationMeasurementBaseline(
                timestampMillis = now,
                networkType = "Wi-Fi",
                wifiRssiDbm = -64,
                latencyMs = 31.5
            )
        )
        assertEquals(OptimizationOutcome.NO_SIGNIFICANT_CHANGE, unchanged.outcome)

        val networkChanged = OptimizationVerificationEngine.compare(
            baseline = OptimizationMeasurementBaseline(
                timestampMillis = now - 60_000L,
                networkType = "Wi-Fi",
                wifiRssiDbm = -78,
                latencyMs = 80.0
            ),
            after = OptimizationMeasurementBaseline(
                timestampMillis = now,
                networkType = "Mobile Data",
                cellularDbm = -92,
                latencyMs = 30.0
            )
        )
        assertEquals(OptimizationOutcome.INCONCLUSIVE, networkChanged.outcome)
        assertTrue(networkChanged.networkChanged)

        val missingMetrics = OptimizationVerificationEngine.compare(
            baseline = OptimizationMeasurementBaseline(timestampMillis = now - 60_000L, networkType = "Wi-Fi"),
            after = OptimizationMeasurementBaseline(timestampMillis = now, networkType = "Wi-Fi")
        )
        assertEquals(OptimizationOutcome.INCONCLUSIVE, missingMetrics.outcome)
        assertEquals(0, missingMetrics.comparableMetricCount)
    }
}
