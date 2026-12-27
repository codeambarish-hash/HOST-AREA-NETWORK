package com.example.data

import com.example.data.local.CaptureMode
import com.example.data.local.HanExportManager
import com.example.data.local.HanJsonStore
import com.example.data.local.HanPreferencesRepository
import com.example.data.local.HanSettings
import com.example.data.local.ImportResultSummary
import com.example.data.local.MeasurementRecord
import com.example.data.local.MetricSource
import com.example.data.local.MetricStatus
import com.example.data.local.NetworkTransport
import com.example.data.local.SignalPlace
import com.example.data.local.SpeedUnit
import com.example.data.local.StabilityLevel
import com.example.data.local.ThemeMode
import com.example.data.local.room.HanDiagnosticsRepository
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SavedSignalPlaceRepository
import com.example.data.local.room.SignalDiagnosticEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.intelligence.IntelligenceSettings
import com.example.data.telemetry.AndroidLiveTelemetrySource
import com.example.data.telemetry.AndroidNetworkMonitor
import com.example.data.telemetry.DiagnosticsEngine
import com.example.data.telemetry.DiagnosticsSuiteState
import com.example.data.telemetry.DnsDiagnosticsState
import com.example.data.telemetry.LiveNetworkSnapshot
import com.example.data.telemetry.LiveTelemetrySource
import com.example.data.telemetry.MonitoringConfig
import com.example.data.telemetry.NetworkOptimizationState
import com.example.data.telemetry.NetworkOptimizer
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.PingDiagnosticsState
import com.example.data.telemetry.PingProbeSample
import com.example.data.telemetry.SpeedTestEngine
import com.example.data.telemetry.SpeedTestPhase
import com.example.data.telemetry.SpeedTestSummary
import com.example.data.telemetry.classifyStability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class HanRepository(
    private val jsonStore: HanJsonStore,
    private val savedSignalPlaceRepository: SavedSignalPlaceRepository,
    private val diagnosticsRepository: HanDiagnosticsRepository,
    private val preferences: HanPreferencesRepository,
    private val networkMonitor: AndroidNetworkMonitor,
    private val speedTestEngine: SpeedTestEngine,
    private val diagnosticsEngine: DiagnosticsEngine,
    private val networkOptimizer: NetworkOptimizer
) {
    // Primary saved signal places source backed reactively by Room database
    val places: Flow<List<SignalPlace>> = savedSignalPlaceRepository.allPlaces
    val measurements: Flow<List<MeasurementRecord>> = jsonStore.measurementsFlow
    val recoveryWarning: Flow<String?> = jsonStore.recoveryWarningFlow
    val settings: Flow<HanSettings> = preferences.settingsFlow

    // Local Room Database reactive streams (100% offline-capable)
    val roomDiagnostics: Flow<List<SignalDiagnosticEntity>> = diagnosticsRepository.allDiagnostics
    val latestRoomDiagnostic: Flow<SignalDiagnosticEntity?> = diagnosticsRepository.latestDiagnostic
    val roomSpeedTests: Flow<List<SpeedTestEntity>> = diagnosticsRepository.allSpeedTests
    val roomNetworkEvents: Flow<List<NetworkEventEntity>> = diagnosticsRepository.allNetworkEvents

    suspend fun initializeStore() {
        jsonStore.initialize()
        // Safely migrate any pre-existing JSON places into Room once without overwriting Room edits
        savedSignalPlaceRepository.migrateFromJsonIfNeeded(jsonStore.currentPlaces())
    }

    fun dismissRecoveryWarning() = jsonStore.dismissRecoveryWarning()

    fun createTelemetrySource(): LiveTelemetrySource = AndroidLiveTelemetrySource(networkMonitor)

    fun captureNetworkSnapshot(): NetworkSnapshot = networkMonitor.captureSnapshot()

    fun observeRadioAndNetworkEvents(): Flow<Unit> = networkMonitor.observeRadioAndNetworkEvents()

    // --- Room Database Operations (append-only inserts, never overwrite old history) ---

    suspend fun insertRoomDiagnostic(entity: SignalDiagnosticEntity): Long =
        diagnosticsRepository.insertDiagnostic(entity)

    suspend fun insertRoomSpeedTest(entity: SpeedTestEntity): Long =
        diagnosticsRepository.insertSpeedTest(entity)

    suspend fun insertRoomNetworkEvent(entity: NetworkEventEntity): Long =
        diagnosticsRepository.insertNetworkEvent(entity)

    suspend fun deleteRoomDiagnostic(id: Long) = diagnosticsRepository.deleteDiagnostic(id)

    suspend fun deleteRoomSpeedTest(id: Long) = diagnosticsRepository.deleteSpeedTest(id)

    suspend fun deleteRoomNetworkEvent(id: Long) = diagnosticsRepository.deleteNetworkEvent(id)

    suspend fun deleteAllRoomHistory() = diagnosticsRepository.deleteAllHistory()

    suspend fun buildRoomJsonExport(): String = diagnosticsRepository.buildRoomJsonExport()

    suspend fun buildRoomCsvExport(): String = diagnosticsRepository.buildRoomCsvExport()

    // --- Places (Room Database primary storage + JSON backup mirror) ---

    suspend fun savePlace(place: SignalPlace): SignalPlace {
        val saved = savedSignalPlaceRepository.savePlace(place)
        jsonStore.savePlace(saved)
        return saved
    }

    suspend fun updatePlace(place: SignalPlace): SignalPlace = savePlace(place)

    suspend fun updatePlaceRating(placeId: String, rating: Int?) {
        savedSignalPlaceRepository.updateRating(placeId, rating)
        savedSignalPlaceRepository.getById(placeId)?.let { updated ->
            jsonStore.updatePlace(updated)
        }
    }

    suspend fun updatePlaceFromMeasurement(
        placeId: String,
        record: MeasurementRecord,
        overwriteUserRating: Boolean = false
    ) {
        val (cellDbm, cellLabel) = when {
            record.nrSsRsrpDbm != null -> record.nrSsRsrpDbm to "5G NR SS-RSRP"
            record.lteRsrpDbm != null -> record.lteRsrpDbm to "LTE RSRP"
            record.cellularGenericDbm != null -> record.cellularGenericDbm to "Generic Cellular"
            else -> null to null
        }
        savedSignalPlaceRepository.updateFromMeasurement(
            placeId = placeId,
            wifiRssiDbm = record.wifiRssiDbm,
            cellularDbm = cellDbm,
            cellularMetricLabel = cellLabel,
            downloadMbps = record.downloadMbps,
            transportLabel = record.transport.label,
            overwriteUserRating = overwriteUserRating
        )
        savedSignalPlaceRepository.getById(placeId)?.let { updated ->
            jsonStore.updatePlace(updated)
        }
    }

    suspend fun deletePlace(placeId: String, deleteAssociatedMeasurements: Boolean) {
        savedSignalPlaceRepository.deleteById(placeId)
        jsonStore.deletePlace(placeId, deleteAssociatedMeasurements)
    }

    suspend fun appendMeasurement(record: MeasurementRecord): MeasurementRecord =
        jsonStore.appendMeasurement(record)

    suspend fun deleteMeasurement(measurementId: String) =
        jsonStore.deleteMeasurement(measurementId)

    suspend fun deleteAllPlaces(deleteMeasurementsToo: Boolean) {
        savedSignalPlaceRepository.deleteAll()
        jsonStore.deleteAllPlaces(deleteMeasurementsToo)
    }

    suspend fun deleteAllMeasurements() {
        jsonStore.deleteAllMeasurements()
        diagnosticsRepository.deleteAllHistory()
    }

    suspend fun deleteAllLocalData() {
        savedSignalPlaceRepository.deleteAll()
        jsonStore.deleteAllLocalData()
        diagnosticsRepository.deleteAllHistory()
    }

    suspend fun buildJsonExport(): String {
        val currentSettings = preferences.settingsFlow.first()
        return HanExportManager.buildJsonExport(
            places = savedSignalPlaceRepository.getAllSnapshot(),
            measurements = jsonStore.currentMeasurements(),
            settings = currentSettings
        )
    }

    fun buildCsvExport(): String =
        HanExportManager.buildCsvExport(jsonStore.currentMeasurements())

    suspend fun buildPlaceJsonExport(placeId: String): String {
        val currentSettings = preferences.settingsFlow.first()
        val place = listOfNotNull(savedSignalPlaceRepository.getById(placeId))
        val meas = jsonStore.currentMeasurements().filter { it.placeId == placeId }
        return HanExportManager.buildJsonExport(
            places = place,
            measurements = meas,
            settings = currentSettings
        )
    }

    fun buildPlaceCsvExport(placeId: String): String {
        val meas = jsonStore.currentMeasurements().filter { it.placeId == placeId }
        return HanExportManager.buildCsvExport(meas)
    }

    suspend fun importJson(rawJson: String, replaceExisting: Boolean): Result<ImportResultSummary> {
        val parsed = HanExportManager.parseImportJson(rawJson)
        return parsed.mapCatching { payload ->
            savedSignalPlaceRepository.importPlaces(payload.places, replaceExisting)
            val summary = jsonStore.importData(
                places = payload.places,
                measurements = payload.measurements,
                replaceExisting = replaceExisting
            )
            summary.copy(skippedRecords = summary.skippedRecords + payload.skippedMalformed)
        }
    }

    fun buildMeasurementRecord(
        place: SignalPlace?,
        captureMode: CaptureMode,
        snapshot: NetworkSnapshot,
        speedSummary: SpeedTestSummary? = null,
        explicitStability: StabilityLevel? = null,
        capturedAtMillis: Long = System.currentTimeMillis()
    ): MeasurementRecord {
        val includeWifi = captureMode != CaptureMode.CELLULAR_ONLY && captureMode != CaptureMode.INTERNET_ONLY
        val includeCell = captureMode != CaptureMode.WIFI_ONLY && captureMode != CaptureMode.INTERNET_ONLY
        val includeInternet = speedSummary != null

        val internetStatus = when {
            speedSummary != null && (speedSummary.downloadMbps != null || speedSummary.uploadMbps != null || speedSummary.pingMs != null) ->
                MetricStatus.ACTUAL
            captureMode == CaptureMode.LIVE_SNAPSHOT || captureMode == CaptureMode.WIFI_ONLY || captureMode == CaptureMode.CELLULAR_ONLY ->
                MetricStatus.NOT_APPLICABLE
            else -> MetricStatus.UNAVAILABLE
        }

        val computedStability = explicitStability
            ?: classifyStability(speedSummary?.jitterMs, speedSummary?.packetLossPercent)

        return MeasurementRecord(
            placeId = place?.id,
            placeName = place?.name ?: "Unassigned Measurement",
            capturedAtMillis = capturedAtMillis,
            captureMode = captureMode,
            transport = snapshot.transport,
            hasInternetCapability = snapshot.isOnline,
            validatedInternet = snapshot.isValidated,
            isMetered = snapshot.isMetered,
            networkLabel = snapshot.primaryNetworkName,
            wifiConnected = if (includeWifi) snapshot.wifiConnected else null,
            wifiSsid = if (includeWifi) snapshot.wifiSsid else null,
            wifiRssiDbm = if (includeWifi) snapshot.wifiRssiDbm else null,
            wifiFrequencyMhz = if (includeWifi) snapshot.wifiFrequencyMhz else null,
            wifiChannel = if (includeWifi) snapshot.wifiChannel else null,
            wifiBand = if (includeWifi) snapshot.wifiBand else null,
            wifiStandard = if (includeWifi) snapshot.wifiStandard else null,
            wifiLinkSpeedMbps = if (includeWifi) snapshot.wifiLinkSpeedMbps else null,
            wifiStatus = if (includeWifi) snapshot.wifiStatus else MetricStatus.NOT_APPLICABLE,
            wifiSource = snapshot.wifiSource,
            cellularConnected = if (includeCell) snapshot.cellularAvailable else null,
            cellularOperator = if (includeCell) snapshot.cellularCarrier else null,
            cellularSimSlot = if (includeCell) snapshot.cellularSimSlot else null,
            cellularType = if (includeCell) snapshot.cellularType else null,
            cellularGenericDbm = if (includeCell) snapshot.cellularGenericDbm else null,
            lteRsrpDbm = if (includeCell) snapshot.lteRsrpDbm else null,
            lteRsrqDb = if (includeCell) snapshot.lteRsrqDb else null,
            lteRssnrDb = if (includeCell) snapshot.lteRssnrDb else null,
            nrSsRsrpDbm = if (includeCell) snapshot.nrSsRsrpDbm else null,
            nrSsRsrqDb = if (includeCell) snapshot.nrSsRsrqDb else null,
            nrSsSinrDb = if (includeCell) snapshot.nrSsSinrDb else null,
            cellularStatus = if (includeCell) snapshot.cellularStatus else MetricStatus.NOT_APPLICABLE,
            cellularSource = snapshot.cellularSource,
            downloadMbps = if (includeInternet) speedSummary.downloadMbps else null,
            uploadMbps = if (includeInternet) speedSummary.uploadMbps else null,
            pingMs = if (includeInternet) speedSummary.pingMs else null,
            jitterMs = if (includeInternet) speedSummary.jitterMs else null,
            packetLossPercent = if (includeInternet) speedSummary.packetLossPercent else null,
            testDurationMs = if (includeInternet) speedSummary.durationMs else null,
            endpointLabel = if (includeInternet) speedSummary.endpointLabel else null,
            internetStatus = internetStatus,
            internetSource = MetricSource.SPEED_TEST_ENGINE,
            stability = computedStability,
            deviceSummary = snapshot.deviceSummary,
            availabilityNotes = snapshot.availabilityNotes
        )
    }

    fun buildLiveSnapshotMeasurementRecord(
        place: SignalPlace?,
        liveSnapshot: LiveNetworkSnapshot
    ): MeasurementRecord {
        val hasActualSpeed = liveSnapshot.lastActualDownloadMbps != null ||
            liveSnapshot.lastActualUploadMbps != null ||
            liveSnapshot.lastActualPingMs != null

        val speedSummary = if (hasActualSpeed) {
            SpeedTestSummary(
                downloadMbps = liveSnapshot.lastActualDownloadMbps,
                uploadMbps = liveSnapshot.lastActualUploadMbps,
                pingMs = liveSnapshot.lastActualPingMs,
                jitterMs = liveSnapshot.lastActualJitterMs,
                packetLossPercent = liveSnapshot.lastActualPacketLossPercent,
                durationMs = 0L,
                endpointLabel = liveSnapshot.lastSpeedEndpointLabel ?: SpeedTestEngine.DEFAULT_ENDPOINT.label
            )
        } else {
            null
        }

        return buildMeasurementRecord(
            place = place,
            captureMode = if (hasActualSpeed) CaptureMode.COMPLETE_TEST else CaptureMode.LIVE_SNAPSHOT,
            snapshot = liveSnapshot.network,
            speedSummary = speedSummary,
            capturedAtMillis = liveSnapshot.capturedAtMillis
        )
    }

    suspend fun runSpeedTest(
        pingHost: String,
        runPing: Boolean = true,
        runDownload: Boolean = true,
        runUpload: Boolean = true,
        maxDurationSeconds: Long = 16L,
        currentTransportProvider: (() -> NetworkTransport)? = null,
        onProgress: (SpeedTestPhase, Float, Float, Int, String) -> Unit
    ): Result<SpeedTestSummary> = speedTestEngine.runFullTest(
        pingHost = pingHost,
        runPing = runPing,
        runDownload = runDownload,
        runUpload = runUpload,
        maxDurationSeconds = maxDurationSeconds,
        currentTransportProvider = currentTransportProvider,
        onProgress = onProgress
    )

    suspend fun runSafeOptimization(
        beforeSnapshot: NetworkSnapshot,
        refreshSnapshot: suspend () -> NetworkSnapshot,
        resumeMonitoring: suspend () -> Unit,
        dnsHostname: String = "dns.google",
        triggeredAfterAirplaneGuide: Boolean = false,
        connectivityReturnDetected: Boolean = false
    ): NetworkOptimizationState = networkOptimizer.runSafeOptimization(
        beforeSnapshot = beforeSnapshot,
        refreshSnapshot = refreshSnapshot,
        resumeMonitoring = resumeMonitoring,
        dnsHostname = dnsHostname,
        triggeredAfterAirplaneGuide = triggeredAfterAirplaneGuide,
        connectivityReturnDetected = connectivityReturnDetected
    )

    suspend fun runDiagnosticsSuite(
        snapshot: NetworkSnapshot,
        pingHost: String,
        dnsHostname: String = "dns.google"
    ): DiagnosticsSuiteState = diagnosticsEngine.runFullDiagnosticsSuite(snapshot, pingHost, dnsHostname)

    suspend fun runPing(
        host: String,
        onSample: (PingProbeSample, List<PingProbeSample>) -> Unit
    ): PingDiagnosticsState = diagnosticsEngine.runPingSequence(host, onSample = onSample)

    suspend fun runDnsLookup(hostname: String): DnsDiagnosticsState =
        diagnosticsEngine.runDnsLookup(hostname)

    suspend fun setThemeMode(mode: ThemeMode) = preferences.setThemeMode(mode)
    suspend fun setRefreshIntervalSec(seconds: Int) = preferences.setRefreshIntervalSec(seconds)
    suspend fun setSpeedUnit(unit: SpeedUnit) = preferences.setSpeedUnit(unit)
    suspend fun setShowUnavailableMetrics(show: Boolean) = preferences.setShowUnavailableMetrics(show)
    suspend fun setConfirmBeforeDelete(confirm: Boolean) = preferences.setConfirmBeforeDelete(confirm)
    suspend fun setAllowOptionalGpsCapture(allow: Boolean) = preferences.setAllowOptionalGpsCapture(allow)
    suspend fun setDefaultPingHost(host: String) = preferences.setDefaultPingHost(host)
    suspend fun updateMonitoringConfig(config: MonitoringConfig) = preferences.updateMonitoringConfig(config)
    suspend fun setBackgroundMonitoringEnabled(enabled: Boolean) = preferences.setBackgroundMonitoringEnabled(enabled)
    suspend fun setForegroundTrafficIntervalSec(seconds: Int) = preferences.setForegroundTrafficIntervalSec(seconds)
    suspend fun setBackgroundTrafficIntervalSec(seconds: Int) = preferences.setBackgroundTrafficIntervalSec(seconds)
    suspend fun setNetworkAlertsEnabled(enabled: Boolean) = preferences.setNetworkAlertsEnabled(enabled)
    suspend fun updateIntelligenceSettings(settings: IntelligenceSettings) = preferences.updateIntelligenceSettings(settings)
    suspend fun dismissOnboarding() = preferences.setOnboardingDismissed(true)
    suspend fun resetSettings() = preferences.resetSettings()
}
