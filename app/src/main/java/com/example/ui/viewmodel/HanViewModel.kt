package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.HanRepository
import com.example.data.LocationComparisonReport
import com.example.data.PlaceAnalytics
import com.example.data.local.CaptureMode
import com.example.data.local.HanJsonStore
import com.example.data.local.HanPreferencesRepository
import com.example.data.local.HanSettings
import com.example.data.local.MeasurementRecord
import com.example.data.local.NetworkTransport
import com.example.data.local.PlaceAggregates
import com.example.data.local.PlaceCategory
import com.example.data.local.SignalPlace
import com.example.data.local.SpeedUnit
import com.example.data.local.ThemeMode
import com.example.data.telemetry.AndroidNetworkMonitor
import com.example.data.telemetry.DefaultLiveMonitoringController
import com.example.data.telemetry.DiagnosticsEngine
import com.example.data.telemetry.DiagnosticsSuiteState
import com.example.data.telemetry.DnsDiagnosticsState
import com.example.data.telemetry.LiveMeasurementPoint
import com.example.data.telemetry.LiveMonitoringController
import com.example.data.telemetry.LiveNetworkSnapshot
import com.example.data.telemetry.MonitoringConfig
import com.example.data.telemetry.MonitoringState
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.PingDiagnosticsState
import com.example.data.telemetry.SpeedTestEngine
import com.example.data.telemetry.SpeedTestPhase
import com.example.data.telemetry.SpeedTestUiState
import com.example.data.telemetry.ThroughputPoint
import com.example.data.telemetry.toHanError
import com.example.data.telemetry.toUserVisibleError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class DateRangeFilter(val label: String, val durationMillis: Long?) {
    ALL_TIME("All Time", null),
    LAST_24H("24h", 24L * 60L * 60L * 1000L),
    LAST_7D("7d", 7L * 24L * 60L * 60L * 1000L),
    LAST_30D("30d", 30L * 24L * 60L * 60L * 1000L);

    fun matches(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val window = durationMillis ?: return true
        return timestampMillis >= (nowMillis - window)
    }
}

enum class HistorySortOption(val label: String) {
    NEWEST("Newest"),
    FASTEST_DOWNLOAD("Download"),
    LOWEST_PING("Ping"),
    STRONGEST_WIFI("Wi-Fi RSSI"),
    STRONGEST_CELLULAR("Cellular")
}

class HanViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = HanRepository(
        jsonStore = HanJsonStore(File(application.filesDir, "han-data")),
        preferences = HanPreferencesRepository(application),
        networkMonitor = AndroidNetworkMonitor(application),
        speedTestEngine = SpeedTestEngine(),
        diagnosticsEngine = DiagnosticsEngine()
    )

    val settings: StateFlow<HanSettings> = repository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = HanSettings()
    )

    val allPlaces: StateFlow<List<SignalPlace>> = repository.places.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val allMeasurements: StateFlow<List<MeasurementRecord>> = repository.measurements.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val recoveryWarning: StateFlow<String?> = repository.recoveryWarning.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    val placeAggregates: StateFlow<List<PlaceAggregates>> = combine(
        allPlaces,
        allMeasurements
    ) { places, measurements ->
        places.map { place -> PlaceAnalytics.buildPlaceAggregates(place, measurements) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val liveController: LiveMonitoringController = DefaultLiveMonitoringController(
        parentScope = viewModelScope,
        telemetrySource = repository.createTelemetrySource(),
        activeSpeedRunner = { cfg, _ ->
            repository.runSpeedTest(
                pingHost = settings.value.defaultPingHost,
                runPing = cfg.runPingTests,
                runDownload = cfg.runDownloadTests,
                runUpload = cfg.runUploadTests,
                maxDurationSeconds = cfg.activeTestDurationSeconds,
                currentTransportProvider = { repository.captureNetworkSnapshot().transport }
            ) { _, _, _, _, _, _, _ -> }
        }
    )

    val monitoringState: StateFlow<MonitoringState> = liveController.state
    val liveSnapshot: StateFlow<LiveNetworkSnapshot> = liveController.liveSnapshot
    val recentLivePoints: StateFlow<List<LiveMeasurementPoint>> = liveController.recentPoints

    val snapshot: StateFlow<NetworkSnapshot> = liveSnapshot
        .map { it.network }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = NetworkSnapshot()
        )

    val signalHistoryDbm: StateFlow<List<Int>> = recentLivePoints
        .map { pts -> pts.mapNotNull { it.wifiRssiDbm ?: it.cellularSignalDbm }.takeLast(24) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _throughputHistory = MutableStateFlow<List<ThroughputPoint>>(emptyList())
    val throughputHistory: StateFlow<List<ThroughputPoint>> = _throughputHistory.asStateFlow()

    private val _speedTestState = MutableStateFlow(SpeedTestUiState())
    val speedTestState: StateFlow<SpeedTestUiState> = _speedTestState.asStateFlow()

    private val _diagnosticsSuite = MutableStateFlow(DiagnosticsSuiteState())
    val diagnosticsSuite: StateFlow<DiagnosticsSuiteState> = _diagnosticsSuite.asStateFlow()

    private val _pingState = MutableStateFlow(PingDiagnosticsState())
    val pingState: StateFlow<PingDiagnosticsState> = _pingState.asStateFlow()

    private val _dnsState = MutableStateFlow(DnsDiagnosticsState())
    val dnsState: StateFlow<DnsDiagnosticsState> = _dnsState.asStateFlow()

    // Places filtering & comparison
    private val _placeSearchQuery = MutableStateFlow("")
    val placeSearchQuery: StateFlow<String> = _placeSearchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<PlaceCategory?>(null)
    val selectedCategory: StateFlow<PlaceCategory?> = _selectedCategory.asStateFlow()

    private val _selectedCompareIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedCompareIds: StateFlow<Set<String>> = _selectedCompareIds.asStateFlow()

    val filteredPlaceAggregates: StateFlow<List<PlaceAggregates>> = combine(
        placeAggregates,
        placeSearchQuery,
        selectedCategory
    ) { aggregates, query, category ->
        val q = query.trim().lowercase()
        aggregates.filter { agg ->
            val p = agg.place
            val matchesCat = category == null || p.category == category
            val matchesQuery = q.isEmpty() ||
                p.name.lowercase().contains(q) ||
                (p.building?.lowercase()?.contains(q) == true) ||
                (p.floor?.lowercase()?.contains(q) == true) ||
                (p.notes?.lowercase()?.contains(q) == true) ||
                (agg.latestMeasurement?.wifiSsid?.lowercase()?.contains(q) == true)
            matchesCat && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _compareTransportFilter = MutableStateFlow<NetworkTransport?>(null)
    val compareTransportFilter: StateFlow<NetworkTransport?> = _compareTransportFilter.asStateFlow()

    private val _compareDateRange = MutableStateFlow(DateRangeFilter.ALL_TIME)
    val compareDateRange: StateFlow<DateRangeFilter> = _compareDateRange.asStateFlow()

    val comparisonReport: StateFlow<LocationComparisonReport?> = combine(
        allPlaces,
        allMeasurements,
        selectedCompareIds,
        compareTransportFilter,
        compareDateRange
    ) { places, measurements, selectedIds, transportFilter, dateRange ->
        val filteredMeas = measurements.filter { m ->
            (transportFilter == null || m.transport == transportFilter) &&
                dateRange.matches(m.capturedAtMillis)
        }
        val scopedAggregates = places.map { p -> PlaceAnalytics.buildPlaceAggregates(p, filteredMeas) }
        val chosen = if (selectedIds.size >= 2) {
            scopedAggregates.filter { it.place.id in selectedIds }
        } else {
            scopedAggregates.take(3)
        }
        if (chosen.size >= 2) PlaceAnalytics.comparePlaces(chosen) else null
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    // History filtering & sorting
    private val _historySearchQuery = MutableStateFlow("")
    val historySearchQuery: StateFlow<String> = _historySearchQuery.asStateFlow()

    private val _historyTransportFilter = MutableStateFlow<NetworkTransport?>(null)
    val historyTransportFilter: StateFlow<NetworkTransport?> = _historyTransportFilter.asStateFlow()

    private val _historyDateRange = MutableStateFlow(DateRangeFilter.ALL_TIME)
    val historyDateRange: StateFlow<DateRangeFilter> = _historyDateRange.asStateFlow()

    private val _historyCaptureModeFilter = MutableStateFlow<CaptureMode?>(null)
    val historyCaptureModeFilter: StateFlow<CaptureMode?> = _historyCaptureModeFilter.asStateFlow()

    private val _historyPlaceFilter = MutableStateFlow<String?>(null)
    val historyPlaceFilter: StateFlow<String?> = _historyPlaceFilter.asStateFlow()

    private val _historySortOption = MutableStateFlow(HistorySortOption.NEWEST)
    val historySortOption: StateFlow<HistorySortOption> = _historySortOption.asStateFlow()

    private data class HistoryFilterParams(
        val query: String,
        val transport: NetworkTransport?,
        val dateRange: DateRangeFilter,
        val captureMode: CaptureMode?,
        val placeId: String?
    )

    private val historyFilterParams = combine(
        historySearchQuery,
        historyTransportFilter,
        historyDateRange,
        historyCaptureModeFilter,
        historyPlaceFilter
    ) { q, t, d, c, p -> HistoryFilterParams(q, t, d, c, p) }

    val filteredMeasurements: StateFlow<List<MeasurementRecord>> = combine(
        allMeasurements,
        historyFilterParams,
        historySortOption
    ) { list, params, sort ->
        val q = params.query.trim().lowercase()
        val filtered = list.filter { m ->
            val matchesTransport = params.transport == null || m.transport == params.transport
            val matchesDate = params.dateRange.matches(m.capturedAtMillis)
            val matchesMode = params.captureMode == null || m.captureMode == params.captureMode
            val matchesPlace = params.placeId == null || m.placeId == params.placeId
            val matchesQuery = q.isEmpty() ||
                m.placeName.lowercase().contains(q) ||
                (m.wifiSsid?.lowercase()?.contains(q) == true) ||
                (m.cellularOperator?.lowercase()?.contains(q) == true) ||
                (m.networkLabel?.lowercase()?.contains(q) == true)
            matchesTransport && matchesDate && matchesMode && matchesPlace && matchesQuery
        }
        when (sort) {
            HistorySortOption.NEWEST -> filtered.sortedByDescending { it.capturedAtMillis }
            HistorySortOption.FASTEST_DOWNLOAD -> filtered.sortedByDescending { it.downloadMbps ?: -1.0 }
            HistorySortOption.LOWEST_PING -> filtered.sortedBy { it.pingMs ?: Double.MAX_VALUE }
            HistorySortOption.STRONGEST_WIFI -> filtered.sortedByDescending { it.wifiRssiDbm ?: Int.MIN_VALUE }
            HistorySortOption.STRONGEST_CELLULAR -> filtered.sortedByDescending {
                it.nrSsRsrpDbm ?: it.lteRsrpDbm ?: it.cellularGenericDbm ?: Int.MIN_VALUE
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var speedTestJob: Job? = null
    private var diagnosticsJob: Job? = null
    private var lastManualRefreshMillis: Long = 0L

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repository.initializeStore()
        }
        viewModelScope.launch(Dispatchers.IO) {
            var startedOnce = false
            repository.settings
                .map { it.monitoringConfig }
                .distinctUntilChanged()
                .collect { cfg ->
                    if (!startedOnce) {
                        startedOnce = true
                        liveController.start(cfg)
                    } else {
                        liveController.updateConfig(cfg)
                    }
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        speedTestJob?.cancel()
        diagnosticsJob?.cancel()
        liveController.close()
    }

    // --- Section 26 Live Monitoring Controls ---

    fun startLiveMonitoring() {
        viewModelScope.launch(Dispatchers.IO) {
            liveController.start(settings.value.monitoringConfig)
        }
    }

    fun pauseLiveMonitoring() {
        viewModelScope.launch(Dispatchers.IO) {
            liveController.pause("Paused by user")
        }
    }

    fun resumeLiveMonitoring() {
        viewModelScope.launch(Dispatchers.IO) {
            liveController.resume()
        }
    }

    fun stopLiveMonitoring() {
        viewModelScope.launch(Dispatchers.IO) {
            liveController.stop()
        }
    }

    /**
     * Strictly passive refresh (Android telemetry APIs only — never runs an active speed test).
     */
    fun refreshTelemetryNow(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastManualRefreshMillis < 500L) return
        lastManualRefreshMillis = now
        viewModelScope.launch(Dispatchers.IO) {
            liveController.refreshNow()
        }
    }

    fun updateMonitoringConfig(config: MonitoringConfig) {
        val errors = config.validate()
        if (errors.isNotEmpty()) {
            postSnackbar(errors.first())
            return
        }
        viewModelScope.launch {
            repository.updateMonitoringConfig(config)
            liveController.updateConfig(config)
        }
    }

    fun acceptDataUseNoticeAndEnableActiveMonitoring() {
        val updated = settings.value.monitoringConfig.copy(
            dataUseNoticeAccepted = true,
            activeSpeedMonitoringEnabled = true
        )
        updateMonitoringConfig(updated)
        postSnackbar("Active speed monitoring enabled (${updated.activeTestIntervalMinutes}m interval)")
    }

    /**
     * Spec Section 26.11: Save the currently observed live monitoring snapshot to an existing
     * or newly created named place. Preserves original captured timestamp, real statuses/sources,
     * never writes 0 for missing metrics, and always appends without overwriting earlier results.
     */
    fun saveCurrentLiveMeasurement(
        existingPlace: SignalPlace? = null,
        newPlaceName: String? = null,
        building: String = "",
        floor: String = "",
        category: PlaceCategory = PlaceCategory.HOME,
        notes: String = ""
    ) {
        val currentLive = liveSnapshot.value
        if (!currentLive.hasAnyActualObservation) {
            postSnackbar("No actual network observation available to save yet.")
            return
        }
        viewModelScope.launch {
            val targetPlace = when {
                existingPlace != null -> existingPlace
                !newPlaceName.isNullOrBlank() -> repository.savePlace(
                    SignalPlace(
                        name = newPlaceName.trim(),
                        building = building.trim().takeIf { it.isNotEmpty() },
                        floor = floor.trim().takeIf { it.isNotEmpty() },
                        category = category,
                        notes = notes.trim().takeIf { it.isNotEmpty() }
                    )
                )
                else -> null
            }
            val record = repository.buildLiveSnapshotMeasurementRecord(
                place = targetPlace,
                liveSnapshot = currentLive
            )
            repository.appendMeasurement(record)
            val label = targetPlace?.name ?: "Unassigned History"
            postSnackbar("Saved live snapshot to $label")
        }
    }

    fun startSpeedTest(
        targetPlace: SignalPlace? = null,
        captureMode: CaptureMode = CaptureMode.COMPLETE_TEST
    ) {
        if (_speedTestState.value.phase.isActive) return
        val cfg = settings.value.monitoringConfig
        if (!cfg.runPingTests && !cfg.runDownloadTests && !cfg.runUploadTests) {
            postSnackbar("Enable at least one phase (Ping, Download, or Upload) in Settings.")
            return
        }
        speedTestJob?.cancel()
        speedTestJob = viewModelScope.launch {
            _speedTestState.value = SpeedTestUiState(
                phase = SpeedTestPhase.PREPARING,
                progress = 0.03f,
                statusMessage = "Preparing latency & throughput probes…"
            )
            val pingHost = settings.value.defaultPingHost
            try {
                val result = repository.runSpeedTest(
                    pingHost = pingHost,
                    runPing = cfg.runPingTests,
                    runDownload = cfg.runDownloadTests,
                    runUpload = cfg.runUploadTests,
                    maxDurationSeconds = cfg.activeTestDurationSeconds,
                    currentTransportProvider = { repository.captureNetworkSnapshot().transport }
                ) { phase, progress, liveMbps, ping, jitter, loss, endpointLabel ->
                    _speedTestState.update { current ->
                        current.copy(
                            phase = phase,
                            progress = progress,
                            currentLiveMbps = liveMbps,
                            downloadMbps = if (phase == SpeedTestPhase.DOWNLOAD && liveMbps > 0) liveMbps else current.downloadMbps,
                            uploadMbps = if (phase == SpeedTestPhase.UPLOAD && liveMbps > 0) liveMbps else current.uploadMbps,
                            pingMs = ping ?: current.pingMs,
                            jitterMs = jitter ?: current.jitterMs,
                            packetLossPercent = loss ?: current.packetLossPercent,
                            endpointLabel = endpointLabel,
                            statusMessage = phase.label,
                            errorMessage = null
                        )
                    }
                    if (phase == SpeedTestPhase.DOWNLOAD || phase == SpeedTestPhase.UPLOAD) {
                        val lastPoint = _throughputHistory.value.lastOrNull()
                        val point = ThroughputPoint(
                            downloadMbps = if (phase == SpeedTestPhase.DOWNLOAD) liveMbps else (lastPoint?.downloadMbps ?: 0.0),
                            uploadMbps = if (phase == SpeedTestPhase.UPLOAD) liveMbps else (lastPoint?.uploadMbps ?: 0.0)
                        )
                        _throughputHistory.update { (it + point).takeLast(32) }
                    }
                }

                result.onSuccess { summary ->
                    val snap = repository.captureNetworkSnapshot()
                    val now = System.currentTimeMillis()
                    liveController.recordManualSpeedSuccess(summary, snap, now)
                    _speedTestState.value = SpeedTestUiState(
                        phase = SpeedTestPhase.COMPLETED,
                        progress = 1f,
                        currentLiveMbps = summary.downloadMbps ?: summary.uploadMbps ?: 0.0,
                        downloadMbps = summary.downloadMbps,
                        uploadMbps = summary.uploadMbps,
                        pingMs = summary.pingMs,
                        jitterMs = summary.jitterMs,
                        packetLossPercent = summary.packetLossPercent,
                        endpointLabel = summary.endpointLabel,
                        statusMessage = "Measurement appended locally",
                        lastCompletedMillis = now
                    )
                    if (summary.downloadMbps != null || summary.uploadMbps != null) {
                        _throughputHistory.update {
                            (it + ThroughputPoint(summary.downloadMbps ?: 0.0, summary.uploadMbps ?: 0.0, now)).takeLast(32)
                        }
                    }

                    // Strictly append-only measurement record (never overwrites prior measurements!)
                    val record = repository.buildMeasurementRecord(
                        place = targetPlace,
                        captureMode = captureMode,
                        snapshot = snap,
                        speedSummary = summary,
                        capturedAtMillis = now
                    )
                    repository.appendMeasurement(record)
                    if (targetPlace != null) {
                        postSnackbar("Appended new measurement for ${targetPlace.name}")
                    } else {
                        postSnackbar("Speed test completed and saved locally")
                    }
                }.onFailure { err ->
                    val userError = err.toHanError("speed test").toUserVisibleError()
                    val snap = repository.captureNetworkSnapshot()
                    liveController.recordManualSpeedFailure(userError.explanation, snap, System.currentTimeMillis())
                    _speedTestState.update {
                        it.copy(
                            phase = SpeedTestPhase.ERROR,
                            progress = 0f,
                            errorMessage = userError.explanation,
                            userError = userError
                        )
                    }
                    postSnackbar(userError.title)
                }
            } catch (_: CancellationException) {
                _speedTestState.update {
                    it.copy(
                        phase = SpeedTestPhase.CANCELLED,
                        progress = 0f,
                        statusMessage = "Speed test cancelled",
                        errorMessage = null,
                        userError = null
                    )
                }
                postSnackbar("Speed test cancelled")
            }
        }
    }

    fun cancelSpeedTest() {
        if (_speedTestState.value.phase.isActive) {
            speedTestJob?.cancel()
        }
    }

    /**
     * Spec Section 11.1: Save the place first, then capture or run the selected measurement mode.
     * If a speed test later fails, the newly created place is safely kept.
     */
    fun createPlaceAndCapture(
        name: String,
        building: String,
        floor: String,
        category: PlaceCategory,
        notes: String,
        captureMode: CaptureMode
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            val savedPlace = repository.savePlace(
                SignalPlace(
                    name = cleanName,
                    building = building.trim().takeIf { it.isNotEmpty() },
                    floor = floor.trim().takeIf { it.isNotEmpty() },
                    category = category,
                    notes = notes.trim().takeIf { it.isNotEmpty() }
                )
            )
            when (captureMode) {
                CaptureMode.COMPLETE_TEST, CaptureMode.INTERNET_ONLY -> {
                    postSnackbar("Created \"${savedPlace.name}\" — running speed test…")
                    startSpeedTest(targetPlace = savedPlace, captureMode = captureMode)
                }
                CaptureMode.LIVE_SNAPSHOT, CaptureMode.WIFI_ONLY, CaptureMode.CELLULAR_ONLY -> {
                    liveController.refreshNow()
                    val snap = snapshot.value
                    val record = repository.buildMeasurementRecord(
                        place = savedPlace,
                        captureMode = captureMode,
                        snapshot = snap
                    )
                    repository.appendMeasurement(record)
                    postSnackbar("Saved \"${savedPlace.name}\" with current snapshot")
                }
            }
        }
    }

    fun editPlace(
        existing: SignalPlace,
        name: String,
        building: String,
        floor: String,
        category: PlaceCategory,
        notes: String
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            repository.updatePlace(
                existing.copy(
                    name = cleanName,
                    building = building.trim().takeIf { it.isNotEmpty() },
                    floor = floor.trim().takeIf { it.isNotEmpty() },
                    category = category,
                    notes = notes.trim().takeIf { it.isNotEmpty() }
                )
            )
            postSnackbar("Updated \"$cleanName\"")
        }
    }

    /**
     * Spec Section 11.2: Retest ALWAYS appends a new measurement and never overwrites earlier ones.
     */
    fun retestPlace(place: SignalPlace, captureMode: CaptureMode) {
        when (captureMode) {
            CaptureMode.COMPLETE_TEST, CaptureMode.INTERNET_ONLY -> {
                startSpeedTest(targetPlace = place, captureMode = captureMode)
            }
            CaptureMode.LIVE_SNAPSHOT, CaptureMode.WIFI_ONLY, CaptureMode.CELLULAR_ONLY -> {
                viewModelScope.launch {
                    liveController.refreshNow()
                    val snap = snapshot.value
                    val record = repository.buildMeasurementRecord(
                        place = place,
                        captureMode = captureMode,
                        snapshot = snap
                    )
                    repository.appendMeasurement(record)
                    postSnackbar("Appended new ${captureMode.label} for ${place.name}")
                }
            }
        }
    }

    fun saveUnassignedSnapshot(captureMode: CaptureMode) {
        viewModelScope.launch {
            liveController.refreshNow()
            val snap = snapshot.value
            val record = repository.buildMeasurementRecord(
                place = null,
                captureMode = captureMode,
                snapshot = snap,
                explicitStability = _diagnosticsSuite.value.stability
            )
            repository.appendMeasurement(record)
            postSnackbar("Saved ${captureMode.label} to local history")
        }
    }

    fun deletePlace(place: SignalPlace, deleteMeasurements: Boolean) {
        viewModelScope.launch {
            repository.deletePlace(place.id, deleteMeasurements)
            _selectedCompareIds.update { it - place.id }
            postSnackbar("Deleted ${place.name}")
        }
    }

    fun deleteMeasurement(id: String) {
        viewModelScope.launch {
            repository.deleteMeasurement(id)
            postSnackbar("Removed measurement")
        }
    }

    fun deleteAllPlaces(deleteMeasurements: Boolean) {
        viewModelScope.launch {
            repository.deleteAllPlaces(deleteMeasurements)
            _selectedCompareIds.value = emptySet()
            postSnackbar("Deleted all saved places")
        }
    }

    fun deleteAllMeasurements() {
        viewModelScope.launch {
            repository.deleteAllMeasurements()
            postSnackbar("Cleared measurement history")
        }
    }

    fun deleteAllLocalData() {
        viewModelScope.launch {
            repository.deleteAllLocalData()
            _selectedCompareIds.value = emptySet()
            _throughputHistory.value = emptyList()
            _speedTestState.value = SpeedTestUiState()
            liveController.clearLivePoints()
            postSnackbar("Deleted all local HAN data")
        }
    }

    fun runDiagnosticsSuite() {
        if (_diagnosticsSuite.value.isRunning) return
        diagnosticsJob?.cancel()
        diagnosticsJob = viewModelScope.launch {
            _diagnosticsSuite.update { it.copy(isRunning = true) }
            liveController.refreshNow()
            val snap = snapshot.value
            val result = repository.runDiagnosticsSuite(
                snapshot = snap,
                pingHost = settings.value.defaultPingHost
            )
            _diagnosticsSuite.value = result
            liveController.recordDiagnosticsCompleted(System.currentTimeMillis())
        }
    }

    fun runPingDiagnostics(host: String) {
        val target = host.trim().ifBlank { settings.value.defaultPingHost }
        viewModelScope.launch {
            _pingState.value = PingDiagnosticsState(host = target, isRunning = true)
            val finalState = repository.runPing(target) { _, samplesSoFar ->
                _pingState.update { it.copy(samples = samplesSoFar) }
            }
            _pingState.value = finalState
        }
    }

    fun runDnsDiagnostics(hostname: String) {
        val target = hostname.trim().ifBlank { "dns.google" }
        viewModelScope.launch {
            _dnsState.value = DnsDiagnosticsState(hostname = target, isRunning = true)
            _dnsState.value = repository.runDnsLookup(target)
        }
    }

    // Filters & comparison
    fun updatePlaceSearch(query: String) { _placeSearchQuery.value = query }
    fun selectCategory(category: PlaceCategory?) { _selectedCategory.value = category }
    fun selectCompareTransport(transport: NetworkTransport?) { _compareTransportFilter.value = transport }
    fun selectCompareDateRange(range: DateRangeFilter) { _compareDateRange.value = range }
    fun updateHistorySearch(query: String) { _historySearchQuery.value = query }
    fun selectHistoryTransport(transport: NetworkTransport?) { _historyTransportFilter.value = transport }
    fun selectHistoryDateRange(range: DateRangeFilter) { _historyDateRange.value = range }
    fun selectHistoryCaptureMode(mode: CaptureMode?) { _historyCaptureModeFilter.value = mode }
    fun selectHistoryPlace(placeId: String?) { _historyPlaceFilter.value = placeId }
    fun selectHistorySort(sort: HistorySortOption) { _historySortOption.value = sort }

    fun toggleCompareSelection(placeId: String) {
        _selectedCompareIds.update { current ->
            if (placeId in current) {
                current - placeId
            } else if (current.size < 8) {
                current + placeId
            } else {
                postSnackbar("Compare up to 8 places at a time")
                current
            }
        }
    }

    // Export / Import
    suspend fun buildJsonExport(): String = repository.buildJsonExport()
    fun buildCsvExport(): String = repository.buildCsvExport()
    suspend fun buildPlaceJsonExport(placeId: String): String = repository.buildPlaceJsonExport(placeId)
    fun buildPlaceCsvExport(placeId: String): String = repository.buildPlaceCsvExport(placeId)

    fun importJsonString(rawJson: String, replaceExisting: Boolean) {
        viewModelScope.launch {
            val res = repository.importJson(rawJson, replaceExisting)
            res.onSuccess { summary ->
                val skippedText = if (summary.skippedRecords > 0) " (${summary.skippedRecords} skipped)" else ""
                postSnackbar("${summary.modeLabel}: ${summary.importedPlaces} places, ${summary.importedMeasurements} measurements$skippedText")
            }.onFailure { err ->
                postSnackbar("Import failed: ${err.message ?: "Invalid JSON file"}")
            }
        }
    }

    // Settings
    fun toggleQuickTheme(isCurrentlyDark: Boolean) {
        viewModelScope.launch {
            repository.setThemeMode(if (isCurrentlyDark) ThemeMode.LIGHT else ThemeMode.DARK)
        }
    }

    fun setThemeMode(mode: ThemeMode) { viewModelScope.launch { repository.setThemeMode(mode) } }
    fun setRefreshIntervalSec(seconds: Int) {
        viewModelScope.launch {
            repository.setRefreshIntervalSec(seconds)
            if (seconds >= MonitoringConfig.MIN_PASSIVE_INTERVAL_SEC) {
                val updated = settings.value.monitoringConfig.copy(passiveSignalIntervalSeconds = seconds.toLong())
                repository.updateMonitoringConfig(updated)
                liveController.updateConfig(updated)
            }
        }
    }
    fun setSpeedUnit(unit: SpeedUnit) { viewModelScope.launch { repository.setSpeedUnit(unit) } }
    fun setShowUnavailableMetrics(show: Boolean) { viewModelScope.launch { repository.setShowUnavailableMetrics(show) } }
    fun setConfirmBeforeDelete(confirm: Boolean) { viewModelScope.launch { repository.setConfirmBeforeDelete(confirm) } }
    fun setAllowOptionalGpsCapture(allow: Boolean) { viewModelScope.launch { repository.setAllowOptionalGpsCapture(allow) } }
    fun setDefaultPingHost(host: String) {
        viewModelScope.launch {
            repository.setDefaultPingHost(host)
            postSnackbar("Saved default ping host")
        }
    }
    fun dismissOnboarding() { viewModelScope.launch { repository.dismissOnboarding() } }
    fun resetSettings() {
        viewModelScope.launch {
            repository.resetSettings()
            liveController.updateConfig(MonitoringConfig())
            postSnackbar("Settings reset to defaults")
        }
    }
    fun dismissRecoveryWarning() = repository.dismissRecoveryWarning()

    fun postUserMessage(message: String) = postSnackbar(message)
    fun consumeSnackbar() { _snackbarMessage.value = null }
    private fun postSnackbar(message: String) { _snackbarMessage.value = message }
}
