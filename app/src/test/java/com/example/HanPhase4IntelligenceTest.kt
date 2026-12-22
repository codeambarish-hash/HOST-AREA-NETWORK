package com.example

import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.intelligence.AnomalySensitivity
import com.example.intelligence.ComparisonMode
import com.example.intelligence.NetworkAnomalyDetector
import com.example.intelligence.NetworkComparisonEngine
import com.example.intelligence.NetworkPatternDetector
import com.example.intelligence.NetworkPredictionEngine
import com.example.intelligence.NetworkQualityEngine
import com.example.intelligence.NetworkRecommendationEngine
import com.example.intelligence.NetworkTrendAnalyzer
import com.example.intelligence.QualityClassification
import com.example.intelligence.TrendPeriod
import com.example.monitoring.NetworkEventTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HanPhase4IntelligenceTest {

    private val now = 1_766_000_000_000L
    private val hour = 60L * 60L * 1000L
    private val day = 24L * hour

    private fun speed(ts: Long, down: Double, up: Double, net: String = "Wi-Fi", ping: Double? = 25.0) =
        SpeedTestEntity(
            timestamp = ts,
            networkType = net,
            downloadAverageMbps = down,
            uploadAverageMbps = up,
            pingMs = ping,
            testEndpoint = "https://example.test",
            testStatus = "COMPLETED"
        )

    private fun diag(
        ts: Long,
        lat: Double? = 25.0,
        jit: Double? = 5.0,
        failRate: Double? = 0.0,
        net: String = "Wi-Fi",
        internetStatus: String = "Internet available",
        dnsStatus: String? = "OK (18 ms)"
    ) = DiagnosticSessionEntity(
        timestamp = ts,
        networkType = net,
        internetStatus = internetStatus,
        overallStatus = "Healthy",
        averageLatency = lat,
        averageJitter = jit,
        packetLossOrProbeFailureRate = failRate,
        dnsStatus = dnsStatus,
        summary = "Test session"
    )

    private fun dropEvent(ts: Long, net: String = "Wi-Fi") = NetworkEventEntity(
        timestamp = ts,
        eventType = NetworkEventTypes.CONNECTION_LOST,
        previousNetworkType = net,
        currentNetworkType = null,
        description = "Disconnected"
    )

    @Test
    fun qualityEngine_returnsInsufficientDataWhenMissingMetrics() {
        val report = NetworkQualityEngine.evaluate(
            networkTypeLabel = "Wi-Fi",
            speedTests = emptyList(),
            diagnosticSessions = emptyList(),
            diagnostics = emptyList(),
            events = emptyList(),
            nowMillis = now
        )
        assertNull(report.score)
        assertEquals(QualityClassification.INSUFFICIENT_DATA, report.classification)
        assertTrue(report.dimensions.none { it.available })
    }

    @Test
    fun qualityEngine_doesNotTreatMissingDimensionsAsPerfectScore() {
        val report = NetworkQualityEngine.evaluate(
            networkTypeLabel = "Wi-Fi",
            speedTests = listOf(speed(now - hour, down = 12.0, up = 3.0)),
            diagnosticSessions = listOf(diag(now - hour, lat = 150.0, jit = null, failRate = null)),
            diagnostics = emptyList(),
            events = emptyList(),
            windowDays = 7,
            nowMillis = now
        )
        assertNotNull(report.score)
        // Only measured dimensions should have available = true and non-zero effective weight
        val jitterDim = report.dimensions.first { it.key == "jitter" }
        assertFalse(jitterDim.available)
        assertEquals(0, jitterDim.effectiveWeightPercent)
        assertNull(jitterDim.score)
        val effSum = report.dimensions.filter { it.available }.sumOf { it.effectiveWeightPercent }
        assertTrue(effSum in 99..101)
    }

    @Test
    fun qualityEngine_detectsUnstableAndExplainsScoreChange() {
        val report = NetworkQualityEngine.evaluate(
            networkTypeLabel = "Wi-Fi",
            speedTests = listOf(speed(now - hour, 60.0, 20.0)),
            diagnosticSessions = listOf(
                diag(now - 2 * hour, lat = 30.0, jit = 55.0, failRate = 2.0),
                diag(now - hour, lat = 32.0, jit = 60.0, failRate = 2.0)
            ),
            diagnostics = emptyList(),
            events = (0 until 5).map { dropEvent(now - it * hour) },
            previousSpeedTests = listOf(speed(now - 8 * day, 90.0, 35.0)),
            previousDiagnosticSessions = listOf(diag(now - 8 * day, lat = 20.0, jit = 4.0, failRate = 0.0)),
            windowDays = 7,
            nowMillis = now
        )
        assertNotNull(report.score)
        assertEquals(QualityClassification.UNSTABLE, report.classification)
        assertNotNull(report.instabilityNote)
        assertNotNull(report.scoreChangeExplanation)
    }

    @Test
    fun trendAnalyzer_handlesEmptyAndPopulatedWindows() {
        val empty = NetworkTrendAnalyzer.analyze(
            TrendPeriod.DAILY, emptyList(), emptyList(), emptyList(), emptyList(), now
        )
        assertEquals(7, empty.buckets.size)
        assertEquals(0, empty.totalSamples)
        assertTrue(empty.insights.isEmpty())

        val speeds = listOf(
            speed(now - 2 * day, 40.0, 10.0),
            speed(now - 1 * day, 42.0, 11.0),
            speed(now - 9 * day, 80.0, 20.0),
            speed(now - 10 * day, 82.0, 21.0)
        )
        val result = NetworkTrendAnalyzer.analyze(
            TrendPeriod.DAILY, speeds, emptyList(), emptyList(), emptyList(), now
        )
        assertTrue(result.totalSamples > 0)
        assertTrue(result.insights.any { it.metric == "Download" && (it.deltaPercent ?: 0.0) < -30.0 })
    }

    @Test
    fun patternDetector_enforcesMinimumSampleCountsAndCorrelationLanguage() {
        // Fewer than 3 occurrences should produce zero patterns
        val fewPatterns = NetworkPatternDetector.detect(
            diagnosticSessions = listOf(diag(now - hour, lat = 150.0)),
            dnsDiagnostics = emptyList(),
            signalMeasurements = emptyList(),
            events = listOf(dropEvent(now - hour), dropEvent(now - 2 * hour)),
            placeMeasurements = emptyList(),
            nowMillis = now
        )
        assertTrue(fewPatterns.isEmpty())

        // 4 drops + 3 DNS failures should detect both
        val dnsFails = (1..3).map {
            DnsDiagnosticEntity(sessionId = 1, resolverAddress = "1.1.1.1", domain = "example.com", success = false, timestamp = now - it * hour)
        }
        val patterns = NetworkPatternDetector.detect(
            diagnosticSessions = listOf(diag(now - hour, lat = 140.0), diag(now - 2 * hour, lat = 150.0), diag(now - 3 * hour, lat = 160.0)),
            dnsDiagnostics = dnsFails,
            signalMeasurements = (1..6).map { SignalMeasurementEntity(timestamp = now - it * hour, networkType = "Wi-Fi", wifiRssi = -80) },
            events = (1..4).map { dropEvent(now - it * hour) },
            placeMeasurements = emptyList(),
            nowMillis = now
        )
        assertTrue(patterns.any { it.patternType == "REPEATED_DISCONNECTIONS" })
        assertTrue(patterns.any { it.patternType == "DNS_FAILURE" })
        assertTrue(patterns.any { it.patternType == "HIGH_LATENCY" })
        assertTrue(patterns.any { it.patternType == "WEAK_WIFI" })
    }

    @Test
    fun anomalyDetector_detectsLatencySpikeAndSuppressesSmallBaseline() {
        // Too few samples -> no false positives
        val small = NetworkAnomalyDetector.detect(
            sensitivity = AnomalySensitivity.HIGH,
            speedTests = emptyList(),
            diagnosticSessions = listOf(diag(now - 2 * hour, lat = 20.0), diag(now - hour, lat = 200.0)),
            dnsDiagnostics = emptyList(),
            signalMeasurements = emptyList(),
            events = emptyList()
        )
        assertTrue(small.isEmpty())

        // Stable baseline + clear spike
        val sessions = (1..6).map { diag(now - (10 - it) * hour, lat = 22.0 + it) } +
            listOf(diag(now - hour, lat = 120.0))
        val detected = NetworkAnomalyDetector.detect(
            sensitivity = AnomalySensitivity.BALANCED,
            speedTests = emptyList(),
            diagnosticSessions = sessions,
            dnsDiagnostics = emptyList(),
            signalMeasurements = emptyList(),
            events = emptyList()
        )
        assertTrue(detected.any { it.metricType == "Latency" })
    }

    @Test
    fun predictionEngine_reportsInsufficientDataAndValidForecast() {
        val insufficient = NetworkPredictionEngine.predict(
            speedTests = listOf(speed(now - hour, 50.0, 15.0)),
            diagnosticSessions = emptyList(),
            events = emptyList(),
            windowDays = 7,
            nowMillis = now
        )
        assertFalse(insufficient.download.sufficientData)
        assertEquals("Not enough historical data.", insufficient.download.message)

        val speeds = (0 until 8).map { i -> speed(now - (8 - i) * day, 40.0 + i * 2.0, 10.0 + i) }
        val forecast = NetworkPredictionEngine.predict(
            speedTests = speeds,
            diagnosticSessions = emptyList(),
            events = emptyList(),
            windowDays = 30,
            nowMillis = now
        )
        assertTrue(forecast.download.sufficientData)
        assertNotNull(forecast.download.expectedCenter)
        assertTrue((forecast.download.expectedLow ?: 0.0) <= (forecast.download.expectedHigh ?: 0.0))
        assertTrue(forecast.download.message.contains("not guaranteed"))
    }

    @Test
    fun recommendationEngine_generatesDeduplicatedEvidenceBasedSuggestions() {
        val recs = NetworkRecommendationEngine.generate(
            patterns = emptyList(),
            anomalies = emptyList(),
            latestSession = diag(now - hour, lat = 180.0, jit = 45.0, dnsStatus = "Failed"),
            recentSignals = (1..4).map { SignalMeasurementEntity(timestamp = now - it * hour, networkType = "Wi-Fi", wifiRssi = -82) },
            nowMillis = now
        )
        val keys = recs.map { it.dedupKey }
        assertEquals(keys.size, keys.distinct().size)
        assertTrue("rec_weak_wifi" in keys)
        assertTrue("rec_high_latency" in keys)
        assertTrue("rec_dns_compare" in keys)
        assertTrue("rec_high_jitter" in keys)
    }

    @Test
    fun comparisonEngine_marksIncompleteAndDeclaresWinnerWithSufficientSamples() {
        val incomplete = NetworkComparisonEngine.compare(
            mode = ComparisonMode.WIFI_VS_MOBILE,
            speedTests = listOf(speed(now - hour, 50.0, 15.0, "Wi-Fi")),
            diagnosticSessions = emptyList(),
            signalMeasurements = emptyList(),
            signalDiagnostics = emptyList(),
            events = emptyList(),
            placeMeasurements = emptyList(),
            nowMillis = now
        )
        assertTrue(incomplete.isIncomplete)

        val full = NetworkComparisonEngine.compare(
            mode = ComparisonMode.WIFI_VS_MOBILE,
            speedTests = listOf(
                speed(now - 3 * hour, 80.0, 25.0, "Wi-Fi"),
                speed(now - 2 * hour, 85.0, 28.0, "Wi-Fi"),
                speed(now - 3 * hour, 25.0, 8.0, "Cellular"),
                speed(now - 2 * hour, 22.0, 7.0, "Cellular")
            ),
            diagnosticSessions = listOf(
                diag(now - 3 * hour, lat = 20.0, net = "Wi-Fi"),
                diag(now - 2 * hour, lat = 22.0, net = "Wi-Fi"),
                diag(now - 3 * hour, lat = 65.0, net = "Cellular"),
                diag(now - 2 * hour, lat = 70.0, net = "Cellular")
            ),
            signalMeasurements = emptyList(),
            signalDiagnostics = emptyList(),
            events = emptyList(),
            placeMeasurements = emptyList(),
            nowMillis = now
        )
        assertFalse(full.isIncomplete)
        assertEquals("A", full.rows.first { it.metricLabel == "Avg Download" }.winnerSide)
        assertEquals("A", full.rows.first { it.metricLabel == "Avg Latency" }.winnerSide)
    }
}
