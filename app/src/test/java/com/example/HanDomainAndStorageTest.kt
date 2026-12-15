package com.example

import com.example.data.PlaceAnalytics
import com.example.data.local.CaptureMode
import com.example.data.local.HanExportManager
import com.example.data.local.HanJsonStore
import com.example.data.local.HanSettings
import com.example.data.local.MeasurementRecord
import com.example.data.local.MetricStatus
import com.example.data.local.NetworkTransport
import com.example.data.local.PlaceCategory
import com.example.data.local.SignalPlace
import com.example.data.local.StabilityLevel
import com.example.data.telemetry.ActiveMonitoringSafeguards
import com.example.data.telemetry.DefaultLiveMonitoringController
import com.example.data.telemetry.FreshnessPolicy
import com.example.data.telemetry.HanError
import com.example.data.telemetry.LiveMeasurementPoint
import com.example.data.telemetry.LivePointSource
import com.example.data.telemetry.LiveTelemetrySource
import com.example.data.telemetry.MonitoringConfig
import com.example.data.telemetry.MonitoringState
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalFluctuationAnalytics
import com.example.data.telemetry.SignalFluctuationSeries
import com.example.data.telemetry.SignalQuality
import com.example.data.telemetry.SpeedTestSummary
import com.example.data.telemetry.calculateConsecutiveJitter
import com.example.data.telemetry.calculateMedian
import com.example.data.telemetry.calculatePacketLossPercent
import com.example.data.telemetry.calculateThroughputMbps
import com.example.data.telemetry.classifyCellularLevel
import com.example.data.telemetry.classifyDownloadSpeed
import com.example.data.telemetry.classifyJitterMs
import com.example.data.telemetry.classifyPingMs
import com.example.data.telemetry.classifyRsrpDbm
import com.example.data.telemetry.classifyStability
import com.example.data.telemetry.classifyWifiRssi
import com.example.data.telemetry.toUserVisibleError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Comprehensive unit & local JSON repository test suite covering HAN Build Specification
 * Sections 6, 9, 11, 12, 14, 15, 19, and 20.
 */
class HanDomainAndStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // --- Section 6: Signal & Speed Classification Thresholds ---

    @Test
    fun wifiRssiClassification_matchesSpecThresholds() {
        assertEquals(SignalQuality.UNAVAILABLE, classifyWifiRssi(null))
        assertEquals(SignalQuality.EXCELLENT, classifyWifiRssi(-45))
        assertEquals(SignalQuality.EXCELLENT, classifyWifiRssi(-50))
        assertEquals(SignalQuality.GOOD, classifyWifiRssi(-55))
        assertEquals(SignalQuality.GOOD, classifyWifiRssi(-60))
        assertEquals(SignalQuality.FAIR, classifyWifiRssi(-65))
        assertEquals(SignalQuality.FAIR, classifyWifiRssi(-70))
        assertEquals(SignalQuality.WEAK, classifyWifiRssi(-75))
        assertEquals(SignalQuality.WEAK, classifyWifiRssi(-80))
        assertEquals(SignalQuality.POOR, classifyWifiRssi(-85))
    }

    @Test
    fun cellularRsrpAndLevelClassification_matchesSpecThresholds() {
        assertEquals(SignalQuality.UNAVAILABLE, classifyRsrpDbm(null))
        assertEquals(SignalQuality.EXCELLENT, classifyRsrpDbm(-78))
        assertEquals(SignalQuality.GOOD, classifyRsrpDbm(-85))
        assertEquals(SignalQuality.FAIR, classifyRsrpDbm(-95))
        assertEquals(SignalQuality.WEAK, classifyRsrpDbm(-105))
        assertEquals(SignalQuality.POOR, classifyRsrpDbm(-115))

        assertEquals(SignalQuality.UNAVAILABLE, classifyCellularLevel(null))
        assertEquals(SignalQuality.EXCELLENT, classifyCellularLevel(4))
        assertEquals(SignalQuality.GOOD, classifyCellularLevel(3))
        assertEquals(SignalQuality.FAIR, classifyCellularLevel(2))
        assertEquals(SignalQuality.WEAK, classifyCellularLevel(1))
        assertEquals(SignalQuality.POOR, classifyCellularLevel(0))
    }

    @Test
    fun downloadPingJitterAndStabilityClassification_matchesSpec() {
        assertEquals(SignalQuality.UNAVAILABLE, classifyDownloadSpeed(null))
        assertEquals(SignalQuality.EXCELLENT, classifyDownloadSpeed(120.0))
        assertEquals(SignalQuality.GOOD, classifyDownloadSpeed(25.0))
        assertEquals(SignalQuality.FAIR, classifyDownloadSpeed(12.5))
        assertEquals(SignalQuality.POOR, classifyDownloadSpeed(3.2))

        assertEquals(SignalQuality.UNAVAILABLE, classifyPingMs(null))
        assertEquals(SignalQuality.GOOD, classifyPingMs(24.0))
        assertEquals(SignalQuality.FAIR, classifyPingMs(50.0))
        assertEquals(SignalQuality.FAIR, classifyPingMs(100.0))
        assertEquals(SignalQuality.POOR, classifyPingMs(115.0))

        assertEquals(SignalQuality.UNAVAILABLE, classifyJitterMs(null))
        assertEquals(SignalQuality.GOOD, classifyJitterMs(8.0))
        assertEquals(SignalQuality.FAIR, classifyJitterMs(25.0))
        assertEquals(SignalQuality.POOR, classifyJitterMs(65.0))

        assertEquals(StabilityLevel.UNKNOWN, classifyStability(null, null))
        assertEquals(StabilityLevel.STABLE, classifyStability(5.0, 0.0))
        assertEquals(StabilityLevel.VARIABLE, classifyStability(22.0, 0.0))
        assertEquals(StabilityLevel.UNSTABLE, classifyStability(8.0, 10.0))
        assertEquals(StabilityLevel.UNSTABLE, classifyStability(55.0, 0.0))
    }

    // --- Section 9: Speed, Latency, Jitter, and Packet Loss Math ---

    @Test
    fun speedLatencyJitterAndPacketLossCalculations_areExact() {
        assertNull(calculateMedian(emptyList()))
        assertEquals(20.0, calculateMedian(listOf(30.0, 10.0, 20.0))!!, 0.001)
        assertEquals(25.0, calculateMedian(listOf(10.0, 20.0, 30.0, 40.0))!!, 0.001)

        // Consecutive diff jitter: |20-10|=10, |15-20|=5, |25-15|=10 -> avg = 25/3 = 8.333
        assertNull(calculateConsecutiveJitter(listOf(15.0)))
        assertEquals(8.3333, calculateConsecutiveJitter(listOf(10.0, 20.0, 15.0, 25.0))!!, 0.001)

        assertNull(calculatePacketLossPercent(0, 0))
        assertEquals(0.0, calculatePacketLossPercent(0, 6)!!, 0.001)
        assertEquals(50.0, calculatePacketLossPercent(3, 6)!!, 0.001)
        assertEquals(100.0, calculatePacketLossPercent(6, 6)!!, 0.001)

        // 1,000,000 bytes in 1 second = 8 Mbps
        assertNull(calculateThroughputMbps(0L, 1.0))
        assertNull(calculateThroughputMbps(1000L, 0.0))
        assertEquals(8.0, calculateThroughputMbps(1_000_000L, 1.0)!!, 0.001)
    }

    // --- Section 11 & 12: Place Aggregates, Trends, Ties, & Compatibility Rules ---

    @Test
    fun placeAggregates_calculatesLatestBestAvgAndCompatibleTrends() {
        val place = SignalPlace(id = "p1", name = "Room 202", category = PlaceCategory.COLLEGE)
        val m1 = MeasurementRecord(
            id = "m1", placeId = "p1", placeName = "Room 202",
            capturedAtMillis = 1_000L, transport = NetworkTransport.WIFI,
            wifiRssiDbm = -72, downloadMbps = 40.0, uploadMbps = 10.0, pingMs = 28.0
        )
        val m2 = MeasurementRecord(
            id = "m2", placeId = "p1", placeName = "Room 202",
            capturedAtMillis = 2_000L, transport = NetworkTransport.CELLULAR,
            wifiRssiDbm = null, downloadMbps = 95.0, uploadMbps = 25.0, pingMs = 42.0
        )
        val m3 = MeasurementRecord(
            id = "m3", placeId = "p1", placeName = "Room 202",
            capturedAtMillis = 3_000L, transport = NetworkTransport.WIFI,
            wifiRssiDbm = -62, downloadMbps = 65.0, uploadMbps = 18.0, pingMs = 19.0
        )

        val agg = PlaceAnalytics.buildPlaceAggregates(place, listOf(m1, m2, m3))

        assertEquals(3, agg.measurements.size)
        assertEquals(-62, agg.latestWifiRssiDbm)
        assertEquals(-62, agg.bestWifiRssiDbm)
        assertEquals(-67.0, agg.avgWifiRssiDbm!!, 0.001)
        assertEquals(10, agg.wifiRssiTrendDbm) // -62 - (-72) = +10 dBm improvement

        // Download trend for latest WIFI (65.0) must compare against previous WIFI (40.0), skipping CELLULAR (95.0)
        assertEquals(65.0, agg.latestDownloadMbps!!, 0.001)
        assertEquals(95.0, agg.bestDownloadMbps!!, 0.001)
        assertEquals(25.0, agg.downloadTrendMbps!!, 0.001)
        assertEquals(19.0, agg.bestPingMs!!, 0.001)
    }

    @Test
    fun comparisonRules_handlesTiesAndPreventsIncompatibleTransportOrRadioComparisons() {
        val roomA = SignalPlace(id = "a", name = "Library")
        val roomB = SignalPlace(id = "b", name = "Bedroom")

        // Mixed transport (Wi-Fi vs Cellular) + Mixed cellular radio (LTE RSRP vs 5G NR SS-RSRP) + Tied Wi-Fi RSSI
        val mA = MeasurementRecord(
            id = "ma", placeId = "a", placeName = "Library",
            capturedAtMillis = 10_000L, transport = NetworkTransport.WIFI,
            wifiRssiDbm = -58, downloadMbps = 80.0, uploadMbps = 30.0, pingMs = 20.0,
            lteRsrpDbm = -92, stability = StabilityLevel.STABLE
        )
        val mB = MeasurementRecord(
            id = "mb", placeId = "b", placeName = "Bedroom",
            capturedAtMillis = 10_000L, transport = NetworkTransport.CELLULAR,
            wifiRssiDbm = -58, downloadMbps = 110.0, uploadMbps = 15.0, pingMs = 35.0,
            nrSsRsrpDbm = -88, stability = StabilityLevel.VARIABLE
        )

        val aggA = PlaceAnalytics.buildPlaceAggregates(roomA, listOf(mA))
        val aggB = PlaceAnalytics.buildPlaceAggregates(roomB, listOf(mB))
        val report = PlaceAnalytics.comparePlaces(listOf(aggA, aggB))

        // Tied Wi-Fi winner lists both places
        assertTrue(report.bestWifi.compatible)
        assertEquals(listOf("Library", "Bedroom"), report.bestWifi.winnerNames)

        // Download & Upload refuse mixed Wi-Fi vs Cellular comparison
        assertFalse(report.fastestDownload.compatible)
        assertTrue(report.fastestDownload.incompatibilityReason!!.contains("different transports", ignoreCase = true))
        assertFalse(report.fastestUpload.compatible)

        // Cellular refuses mixing LTE RSRP vs 5G NR SS-RSRP
        assertFalse(report.bestCellular.compatible)
        assertTrue(report.bestCellular.incompatibilityReason!!.contains("Incompatible radio metrics", ignoreCase = true))

        // Lowest Latency & Highest Stability pick Library
        assertEquals(listOf("Library"), report.lowestLatency.winnerNames)
        assertEquals(listOf("Library"), report.highestStability.winnerNames)
    }

    // --- Section 14, 15, & 20.2: Local JSON Store, Append-Only Retest, Corruption Recovery, Export/Import ---

    @Test
    fun jsonStore_placeValidationAppendOnlyRetestAndDeletion() = runTest {
        val dir = tempFolder.newFolder("han-store-1")
        val store = HanJsonStore(dir)
        store.initialize()

        // Blank place name rejected
        var threw = false
        try {
            store.savePlace(SignalPlace(name = "   "))
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Blank place name must throw IllegalArgumentException", threw)

        // Trimming & 80-char limit enforced
        val longName = "  " + "A".repeat(100) + "  "
        val saved = store.savePlace(SignalPlace(id = "p-long", name = longName, category = PlaceCategory.OFFICE))
        assertEquals(80, saved.name.length)

        // Append-only retest: 3 measurements for same place never overwrite earlier records
        val rec1 = store.appendMeasurement(
            MeasurementRecord(id = "r1", placeId = saved.id, placeName = saved.name, capturedAtMillis = 1000L, wifiRssiDbm = -68)
        )
        val rec2 = store.appendMeasurement(
            MeasurementRecord(id = "r1", placeId = saved.id, placeName = saved.name, capturedAtMillis = 2000L, wifiRssiDbm = -60)
        )
        val rec3 = store.appendMeasurement(
            MeasurementRecord(id = "r3", placeId = saved.id, placeName = saved.name, capturedAtMillis = 3000L, wifiRssiDbm = -55)
        )
        assertEquals(3, store.currentMeasurements().size)
        assertTrue("Duplicate ID must be reassigned so prior measurement is never overwritten", rec1.id != rec2.id)
        assertEquals(rec3.id, store.currentMeasurements().first().id)

        // Delete place keeping measurements detaches placeId instead of deleting history
        store.deletePlace(saved.id, deleteAssociatedMeasurements = false)
        assertEquals(0, store.currentPlaces().size)
        assertEquals(3, store.currentMeasurements().size)
        assertTrue(store.currentMeasurements().all { it.placeId == null })
    }

    @Test
    fun jsonStore_recoversFromCorruptedPrimaryFileUsingLastValidBackup() = runTest {
        val dir = tempFolder.newFolder("han-store-recovery")
        val store1 = HanJsonStore(dir)
        store1.initialize()

        val place = store1.savePlace(SignalPlace(id = "p-home", name = "Living Room", category = PlaceCategory.HOME))
        store1.appendMeasurement(
            MeasurementRecord(
                id = "m-home-1",
                placeId = place.id,
                placeName = place.name,
                capturedAtMillis = 50_000L,
                transport = NetworkTransport.WIFI,
                wifiRssiDbm = -52,
                downloadMbps = 145.5,
                uploadMbps = null,
                wifiStatus = MetricStatus.ACTUAL,
                internetStatus = MetricStatus.ACTUAL
            )
        )

        // Corrupt primary measurements.json on disk
        File(dir, "measurements.json").writeText("{ corrupted_json_without_closing_brace")

        // New store instance initializes and recovers from backups/last-valid-backup.json
        val store2 = HanJsonStore(dir)
        store2.initialize()
        assertEquals(1, store2.currentPlaces().size)
        assertEquals("Living Room", store2.currentPlaces().first().name)
        assertEquals(1, store2.currentMeasurements().size)
        assertNull("Unavailable uploadMbps must stay null after recovery", store2.currentMeasurements().first().uploadMbps)
        assertEquals(145.5, store2.currentMeasurements().first().downloadMbps!!, 0.001)

        // Corrupt BOTH primary and backup -> starts cleanly without crashing
        File(dir, "places.json").writeText("NOT JSON")
        File(dir, "backups/last-valid-backup.json").writeText("ALSO NOT JSON")
        val store3 = HanJsonStore(dir)
        store3.initialize()
        assertEquals(0, store3.currentPlaces().size)
    }

    @Test
    fun exportAndImport_jsonRoundTripMergeAndRfc4180CsvEscaping() = runTest {
        val dir = tempFolder.newFolder("han-store-export")
        val store = HanJsonStore(dir)
        store.initialize()

        val place = store.savePlace(
            SignalPlace(id = "p-csv", name = "Lab \"A\", Floor 2", building = "Block B", category = PlaceCategory.COLLEGE)
        )
        val meas = store.appendMeasurement(
            MeasurementRecord(
                id = "m-csv-1",
                placeId = place.id,
                placeName = place.name,
                capturedAtMillis = 1_700_000_000_000L,
                captureMode = CaptureMode.COMPLETE_TEST,
                transport = NetworkTransport.WIFI,
                wifiRssiDbm = -61,
                wifiFrequencyMhz = 5180,
                wifiChannel = 36,
                downloadMbps = 82.45,
                uploadMbps = null, // MUST stay blank in CSV, never 0!
                pingMs = 18.2,
                jitterMs = 2.4,
                packetLossPercent = 0.0
            )
        )

        // CSV escaping & null preservation check
        val csv = HanExportManager.buildCsvExport(listOf(meas))
        val lines = csv.trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("measurement_id,place_id,place_name,captured_at"))
        assertTrue("Quotes and commas in place name must be RFC-4180 escaped", lines[1].contains("\"Lab \"\"A\"\", Floor 2\""))
        assertTrue("Unavailable uploadMbps must be empty cell, not 0", lines[1].contains(",82.45,,18.2,"))

        // JSON export -> parse -> merge import skips duplicates & adds new records
        val exportedJson = HanExportManager.buildJsonExport(
            places = store.currentPlaces(),
            measurements = store.currentMeasurements(),
            settings = HanSettings()
        )
        val parsed = HanExportManager.parseImportJson(exportedJson).getOrThrow()
        assertEquals(1, parsed.places.size)
        assertEquals(1, parsed.measurements.size)
        assertNull(parsed.measurements.first().uploadMbps)

        val extraPlace = SignalPlace(id = "p-extra", name = "Balcony")
        val mergeSummary = store.importData(
            places = parsed.places + extraPlace,
            measurements = parsed.measurements,
            replaceExisting = false
        )
        assertEquals(1, mergeSummary.importedPlaces)
        assertEquals(0, mergeSummary.importedMeasurements)
        assertEquals(2, mergeSummary.skippedRecords) // 1 existing place + 1 existing measurement skipped
        assertEquals(2, store.currentPlaces().size)
    }

    @Test
    fun typedErrors_sanitizesSensitiveMacAddressesInTechnicalDetails() {
        val err = HanError.EndpointUnavailable(
            endpointLabel = "Cloudflare Edge",
            detail = "Failed on interface AA:BB:CC:DD:EE:FF"
        ).toUserVisibleError()
        val details = err.technicalDetails
        assertNotNull(details)
        assertFalse(details!!.contains("AA:BB:CC:DD:EE:FF"))
        assertTrue(details.contains("[redacted-mac]"))
    }

    // --- Section 26: Real-Time Monitoring, Safeguards, Freshness, & Controller Tests ---

    @Test
    fun monitoringConfig_validationEnforcesMinimumsAndSafeDefaults() {
        val defaults = MonitoringConfig()
        assertTrue(defaults.isValid)
        assertFalse("Active speed monitoring must be OFF by default", defaults.activeSpeedMonitoringEnabled)
        assertFalse("Mobile data active tests must be OFF by default", defaults.allowMobileData)
        assertFalse("Metered network active tests must be OFF by default", defaults.allowMeteredNetwork)
        assertTrue("Screen-off pause must be ON by default", defaults.pauseWhenScreenIsOff)
        assertTrue("Low-battery pause must be ON by default", defaults.pauseWhenBatteryIsLow)

        val invalid = MonitoringConfig(
            passiveSignalIntervalSeconds = 1L,
            activeTestIntervalMinutes = 0L,
            activeTestDurationSeconds = 2L,
            retainLivePoints = 5,
            lowBatteryThresholdPercent = 90
        )
        assertFalse(invalid.isValid)
        assertEquals(5, invalid.validate().size)
    }

    @Test
    fun freshnessPolicy_detectsStaleIndependentPerMetricGroup() {
        val policy = FreshnessPolicy(passiveSignalMaxAgeSeconds = 15L, activeSpeedMaxAgeSeconds = 300L)
        val now = 1_000_000L

        assertFalse(policy.isPassiveSignalStale(null, now))
        assertFalse(policy.isPassiveSignalStale(now - 10_000L, now))
        assertTrue(policy.isPassiveSignalStale(now - 20_000L, now))

        assertFalse(policy.isActiveSpeedStale(now - 120_000L, now))
        assertTrue(policy.isActiveSpeedStale(now - 360_000L, now))
    }

    @Test
    fun activeMonitoringSafeguards_enforcesBatteryScreenMobileAndMeteredProtection() {
        val defaultCfg = MonitoringConfig(activeSpeedMonitoringEnabled = true, dataUseNoticeAccepted = true)
        val unmeteredWifi = NetworkSnapshot(isOnline = true, transport = NetworkTransport.WIFI, isMetered = false)
        val meteredWifi = NetworkSnapshot(isOnline = true, transport = NetworkTransport.WIFI, isMetered = true)
        val cellular = NetworkSnapshot(isOnline = true, transport = NetworkTransport.CELLULAR, isMetered = true)
        val offline = NetworkSnapshot(isOnline = false, transport = NetworkTransport.NONE)

        // Passes on unmetered Wi-Fi with healthy battery and interactive screen
        assertNull(ActiveMonitoringSafeguards.evaluateSkipReason(defaultCfg, unmeteredWifi, batteryPercent = 65, isScreenInteractive = true))

        // Blocked offline
        assertNotNull(ActiveMonitoringSafeguards.evaluateSkipReason(defaultCfg, offline, batteryPercent = 80, isScreenInteractive = true))
        // Blocked screen off
        assertNotNull(ActiveMonitoringSafeguards.evaluateSkipReason(defaultCfg, unmeteredWifi, batteryPercent = 80, isScreenInteractive = false))
        // Blocked low battery
        assertNotNull(ActiveMonitoringSafeguards.evaluateSkipReason(defaultCfg, unmeteredWifi, batteryPercent = 18, isScreenInteractive = true))
        // Blocked mobile data
        assertNotNull(ActiveMonitoringSafeguards.evaluateSkipReason(defaultCfg, cellular, batteryPercent = 80, isScreenInteractive = true))
        // Blocked metered Wi-Fi
        assertNotNull(ActiveMonitoringSafeguards.evaluateSkipReason(defaultCfg, meteredWifi, batteryPercent = 80, isScreenInteractive = true))

        // Allowed on cellular only if both allowMobileData and allowMeteredNetwork are explicitly enabled
        val allowAll = defaultCfg.copy(allowMobileData = true, allowMeteredNetwork = true)
        assertNull(ActiveMonitoringSafeguards.evaluateSkipReason(allowAll, cellular, batteryPercent = 80, isScreenInteractive = true))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun liveMonitoringController_lifecycleRefreshPassiveAndFailedAttemptPreservation() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var currentSnap = NetworkSnapshot(
            isOnline = true,
            isValidated = true,
            transport = NetworkTransport.WIFI,
            wifiConnected = true,
            wifiRssiDbm = -58,
            wifiStatus = MetricStatus.ACTUAL,
            timestampMillis = 10_000L
        )
        var activeRuns = 0

        val fakeSource = object : LiveTelemetrySource {
            override fun captureSnapshot(): NetworkSnapshot = currentSnap
            override fun observeEvents(): Flow<Unit> = emptyFlow()
            override fun getBatteryPercent(): Int = 85
            override fun isScreenInteractive(): Boolean = true
        }

        val controller = DefaultLiveMonitoringController(
            parentScope = backgroundScope,
            telemetrySource = fakeSource,
            activeSpeedRunner = { _, _ ->
                activeRuns++
                Result.success(SpeedTestSummary(90.0, 30.0, 15.0, 2.0, 0.0, 3000L, "Test"))
            },
            ioDispatcher = dispatcher,
            clock = { 10_000L }
        )

        // Start passive monitoring (calling start twice must not create duplicate active runs)
        controller.start(MonitoringConfig(passiveSignalIntervalSeconds = 5L, activeSpeedMonitoringEnabled = false))
        controller.start(MonitoringConfig(passiveSignalIntervalSeconds = 5L, activeSpeedMonitoringEnabled = false))
        testScheduler.runCurrent()
        assertEquals(MonitoringState.RUNNING_PASSIVE, controller.state.value)
        assertEquals(-58, controller.liveSnapshot.value.network.wifiRssiDbm)
        assertEquals(10_000L, controller.liveSnapshot.value.timestamps.wifiUpdatedAtMillis)
        assertNull(controller.liveSnapshot.value.timestamps.speedUpdatedAtMillis)

        // Refresh Now must be passive-only (never launches active speed test)
        currentSnap = currentSnap.copy(wifiRssiDbm = -54, timestampMillis = 12_000L)
        controller.refreshNow()
        assertEquals(0, activeRuns)
        assertEquals(-54, controller.liveSnapshot.value.network.wifiRssiDbm)
        assertEquals(12_000L, controller.liveSnapshot.value.timestamps.wifiUpdatedAtMillis)

        // Record actual speed success, then a subsequent failed attempt -> prior speed & timestamp MUST remain preserved
        controller.recordManualSpeedSuccess(
            summary = SpeedTestSummary(
                downloadMbps = 112.5,
                uploadMbps = 38.2,
                pingMs = 14.0,
                jitterMs = 1.8,
                packetLossPercent = 0.0,
                durationMs = 4500L,
                endpointLabel = "Cloudflare Edge"
            ),
            snapshot = currentSnap,
            completedAtMillis = 20_000L
        )
        assertEquals(112.5, controller.liveSnapshot.value.lastActualDownloadMbps!!, 0.001)
        assertEquals(20_000L, controller.liveSnapshot.value.timestamps.speedUpdatedAtMillis)

        controller.recordManualSpeedFailure(
            reason = "Endpoint timed out",
            snapshot = currentSnap,
            failedAtMillis = 30_000L
        )
        assertTrue(controller.liveSnapshot.value.lastSpeedAttemptFailed)
        assertEquals(112.5, controller.liveSnapshot.value.lastActualDownloadMbps!!, 0.001)
        assertEquals(20_000L, controller.liveSnapshot.value.timestamps.speedUpdatedAtMillis)

        val failedPoint = controller.recentPoints.value.last()
        assertEquals(LivePointSource.FAILED_ATTEMPT, failedPoint.source)
        assertNull("Failed attempt must NEVER convert downloadMbps to 0", failedPoint.downloadMbps)
        assertNull("Failed attempt must NEVER convert uploadMbps to 0", failedPoint.uploadMbps)

        // Pause -> Resume -> Stop transitions
        controller.pause("User paused")
        assertEquals(MonitoringState.PAUSED, controller.state.value)
        controller.resume()
        testScheduler.runCurrent()
        assertEquals(MonitoringState.RUNNING_PASSIVE, controller.state.value)
        controller.stop()
        assertEquals(MonitoringState.STOPPED, controller.state.value)
        controller.close()
        advanceUntilIdle()
    }

    @Test
    fun signalFluctuationAnalytics_filtersTenMinuteWindowAndSummarizesHonestly() {
        val now = 1_000_000L
        val tenMin = SignalFluctuationAnalytics.TEN_MINUTES_MILLIS

        val points = listOf(
            // Older than 10 minutes -> must be excluded
            LiveMeasurementPoint(
                timestampMillis = now - tenMin - 5_000L,
                wifiRssiDbm = -40,
                cellularSignalDbm = -80
            ),
            // Within 10 minutes (unsorted input to verify chronological sorting)
            LiveMeasurementPoint(
                timestampMillis = now - 60_000L,
                wifiRssiDbm = -68,
                cellularSignalDbm = -96
            ),
            LiveMeasurementPoint(
                timestampMillis = now - 300_000L,
                wifiRssiDbm = -56,
                cellularSignalDbm = -90
            ),
            // Failed attempt within window -> preserved for chart X marker, excluded from dBm stats
            LiveMeasurementPoint(
                timestampMillis = now - 120_000L,
                wifiRssiDbm = null,
                cellularSignalDbm = null,
                source = LivePointSource.FAILED_ATTEMPT,
                failureReason = "Timed out"
            ),
            LiveMeasurementPoint(
                timestampMillis = now - 10_000L,
                wifiRssiDbm = -62,
                cellularSignalDbm = -99
            )
        )

        val filtered = SignalFluctuationAnalytics.filterLastTenMinutes(points, nowMillis = now)
        assertEquals(4, filtered.size)
        assertEquals(now - 300_000L, filtered.first().timestampMillis)
        assertEquals(now - 10_000L, filtered.last().timestampMillis)

        val wifiSummary = SignalFluctuationAnalytics.summarize(points, SignalFluctuationSeries.WIFI, nowMillis = now)
        assertEquals(3, wifiSummary.sampleCount)
        assertEquals(-68, wifiSummary.minDbm)
        assertEquals(-56, wifiSummary.maxDbm)
        assertEquals(-62, wifiSummary.latestDbm)
        assertEquals(-62.0, wifiSummary.avgDbm!!, 0.001)
        assertEquals(12, wifiSummary.fluctuationSwingDb)
        assertEquals("Fluctuating (Δ12 dB)", wifiSummary.stabilityLabel)

        val cellSummary = SignalFluctuationAnalytics.summarize(points, SignalFluctuationSeries.CELLULAR, nowMillis = now)
        assertEquals(3, cellSummary.sampleCount)
        assertEquals(-99, cellSummary.minDbm)
        assertEquals(-90, cellSummary.maxDbm)
        assertEquals(-99, cellSummary.latestDbm)
        assertEquals(9, cellSummary.fluctuationSwingDb)
        assertEquals("Moderate (Δ9 dB)", cellSummary.stabilityLabel)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun liveMonitoringController_tenMinuteSignalHistoryPrunesOldPointsAndClearsCleanly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var fakeNow = 100_000L
        var currentRssi = -55

        val fakeSource = object : LiveTelemetrySource {
            override fun captureSnapshot(): NetworkSnapshot = NetworkSnapshot(
                isOnline = true,
                isValidated = true,
                transport = NetworkTransport.WIFI,
                wifiConnected = true,
                wifiRssiDbm = currentRssi,
                wifiStatus = MetricStatus.ACTUAL,
                timestampMillis = fakeNow
            )
            override fun observeEvents(): Flow<Unit> = emptyFlow()
            override fun getBatteryPercent(): Int = 90
            override fun isScreenInteractive(): Boolean = true
        }

        val controller = DefaultLiveMonitoringController(
            parentScope = backgroundScope,
            telemetrySource = fakeSource,
            activeSpeedRunner = { _, _ -> Result.failure(IllegalStateException("Not used")) },
            ioDispatcher = dispatcher,
            clock = { fakeNow }
        )

        // First sample at t = 100s
        controller.refreshNow()
        assertEquals(1, controller.signalHistoryLast10Minutes.value.size)
        assertEquals(-55, controller.signalHistoryLast10Minutes.value.first().wifiRssiDbm)

        // Second sample at t = 400s (5 minutes later -> both kept)
        fakeNow = 400_000L
        currentRssi = -63
        controller.refreshNow()
        assertEquals(2, controller.signalHistoryLast10Minutes.value.size)

        // Third sample at t = 750s (> 10 minutes after first sample -> first sample pruned, 2 kept)
        fakeNow = 750_000L
        currentRssi = -59
        controller.refreshNow()
        val retained = controller.signalHistoryLast10Minutes.value
        assertEquals(2, retained.size)
        assertEquals(400_000L, retained.first().timestampMillis)
        assertEquals(-63, retained.first().wifiRssiDbm)
        assertEquals(750_000L, retained.last().timestampMillis)
        assertEquals(-59, retained.last().wifiRssiDbm)

        // Clear live points clears the 10-minute signal buffer too
        controller.clearLivePoints()
        assertTrue(controller.signalHistoryLast10Minutes.value.isEmpty())

        controller.close()
        advanceUntilIdle()
    }
}
