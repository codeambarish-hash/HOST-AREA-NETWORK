package com.example.ui.viewmodel

import android.app.AppOpsManager
import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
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
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticEntity
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.HanDiagnosticsRepository
import com.example.data.local.room.LatencyDiagnosticEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.NetworkMonitoringSessionEntity
import com.example.data.local.room.SavedSignalPlaceRepository
import com.example.data.local.room.SignalDiagnosticEntity
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.diagnostics.AdvancedDiagnosticsCoordinator
import com.example.diagnostics.DiagnosticHealthClassification
import com.example.diagnostics.DiagnosticRunConfig
import com.example.diagnostics.FullDiagnosticsProgress
import com.example.diagnostics.InternetConnectivityAnalyzer
import com.example.diagnostics.NetworkHealthReportBuilder
import com.example.diagnostics.Phase3DiagnosticsUiState
import com.example.intelligence.ComparisonMode
import com.example.intelligence.IntelligenceRepository
import com.example.intelligence.IntelligenceSettings
import com.example.intelligence.IntelligenceUiState
import com.example.data.local.room.FloorPlanEntity
import com.example.data.local.room.MeasurementPointEntity
import com.example.intelligence.TrendMetric
import com.example.intelligence.TrendPeriod
import com.example.mapping.FloorPlanImageStorage
import com.example.mapping.HeatmapMetric
import com.example.mapping.HeatmapTransportFilter
import com.example.mapping.LocationIntelligenceEngine
import com.example.mapping.LocationNodeCategory
import com.example.mapping.Phase5UiState
import com.example.mapping.SignalMappingRepository
import com.example.data.local.room.OptimizationSessionEntity
import com.example.optimization.DetectedNetworkProblem
import com.example.optimization.NetworkProblemDetector
import com.example.optimization.OptimizationBaselineCollector
import com.example.optimization.OptimizationHistoryRepository
import com.example.optimization.OptimizationOutcome
import com.example.optimization.OptimizationPriority
import com.example.optimization.OptimizationRecommendationEngine
import com.example.optimization.OptimizationVerificationEngine
import com.example.optimization.Phase6OptimizationUiState
import com.example.optimization.ProblemType
import com.example.optimization.SafeActionLaunchOutcome
import com.example.optimization.SafeActionType
import com.example.optimization.SafeNetworkActionManager
import com.example.optimization.SmartOptimizationRecommendation
import com.example.optimization.TroubleshootingWorkflowEngine
import com.example.optimization.TroubleshootingWorkflowType
import com.example.optimization.WorkflowStepKind
import com.example.alerts.AlertCategory
import com.example.alerts.AlertRuleRepository
import com.example.alerts.AlertRuleSettings
import com.example.alerts.BackgroundMonitoringManager
import com.example.alerts.NetworkNotificationManager
import com.example.alerts.NotificationHistoryRepository
import com.example.alerts.Phase7AlertsUiState
import com.example.alerts.QuietHoursEvaluator
import com.example.alerts.WidgetDisplayPreferences
import com.example.usage.AppUsageAvailability
import com.example.usage.AppUsageEntry
import com.example.usage.Phase8UsageUiState
import com.example.usage.UsageAnalyticsEngine
import com.example.usage.UsageLimitEvaluator
import com.example.usage.UsageLimitSettings
import com.example.usage.UsageNetworkFilter
import com.example.usage.UsagePeriod
import com.example.usage.UsageRepository
import com.example.health.HealthEvaluationInputs
import com.example.health.HealthProblemDetector
import com.example.health.HealthReportRepository
import com.example.health.NetworkHealthScorer
import com.example.health.OneTapDiagnosisProgress
import com.example.health.OneTapDiagnosisRunner
import com.example.health.Phase9HealthUiState
import com.example.security.WifiNetworkType
import com.example.security.WifiSecurityAssessment
import com.example.security.WifiSecurityEngine
import com.example.security.WifiSecurityEvent
import com.example.security.WifiSecurityNotifier
import com.example.security.WifiSecurityProtector
import com.example.security.WifiSecuritySettings
import com.example.security.WifiSecurityStore
import com.example.security.WifiSecurityUiState
import com.example.security.WifiTrustLevel
import com.example.health.StabilityAnalyzer
import com.example.production.BatteryPolicyManager
import com.example.production.DataMaintenanceManager
import com.example.production.DataRetentionRepository
import com.example.production.Phase10ProductionUiState
import com.example.production.ProductionAuditProvider
import com.example.production.RetentionSettings
import com.example.production.SecurityInputValidator
import com.example.widget.HanWidgetNotificationHelper
import com.example.widget.HanWidgetUpdater
import com.example.monitoring.HanMonitoringHolder
import com.example.monitoring.NetworkEventTypes
import com.example.monitoring.Phase1MonitoringState
import com.example.monitoring.common.SignalHistoryCollector
import com.example.monitoring.wifi.WifiScanManager
import com.example.monitoring.wifi.WifiScanState
import com.example.monitoring.wifi.WifiScanStatus
import com.example.overlay.OverlayPermissionStatus
import com.example.overlay.OverlayPreferences
import com.example.overlay.OverlayStateResolver
import com.example.overlay.OverlayUiSnapshot
import com.example.permissions.HanPermissionManager
import com.example.permissions.HanPermissionSnapshot
import com.example.service.NetworkMonitoringService
import com.example.data.telemetry.AndroidNetworkMonitor
import com.example.data.telemetry.DefaultLiveMonitoringController
import com.example.data.telemetry.DiagnosticCheckStatus
import com.example.data.telemetry.DiagnosticsEngine
import com.example.data.telemetry.DiagnosticsSuiteState
import com.example.data.telemetry.DnsDiagnosticsState
import com.example.data.telemetry.LiveMeasurementPoint
import com.example.data.telemetry.LiveMonitoringController
import com.example.data.telemetry.LiveNetworkSnapshot
import com.example.data.telemetry.MonitoringConfig
import com.example.data.telemetry.MonitoringState
import com.example.data.telemetry.NetworkOptimizationState
import com.example.data.telemetry.NetworkOptimizer
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.NetworkStatusNotificationTracker
import com.example.data.telemetry.OptimizationPhase
import com.example.data.telemetry.OptimizationSnapshotSummary
import com.example.data.telemetry.PingDiagnosticsState
import com.example.data.telemetry.SpeedTestEngine
import com.example.data.telemetry.SpeedTestPhase
import com.example.data.telemetry.SpeedTestUiState
import com.example.data.telemetry.toHanError
import com.example.data.telemetry.toUserVisibleError
import com.example.ui.components.FeedbackType
import com.example.ui.components.HanFeedbackManager
import com.example.ui.components.HanFeedbackMessage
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale

enum class DateRangeFilter(val label: String, val durationMillis: Long?) {
    ALL_TIME("All Time", null),
    TODAY("Today", null),
    LAST_7D("Last 7 days", 7L * 24L * 60L * 60L * 1000L),
    LAST_30D("Last 30 days", 30L * 24L * 60L * 60L * 1000L),
    CUSTOM("Custom range", null);

    fun matches(
        timestampMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        customStartMillis: Long? = null,
        customEndMillis: Long? = null
    ): Boolean = when (this) {
        ALL_TIME -> true
        TODAY -> {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            timestampMillis >= cal.timeInMillis
        }
        CUSTOM -> {
            val startOk = customStartMillis == null || timestampMillis >= customStartMillis
            val endOk = customEndMillis == null || timestampMillis <= customEndMillis
            startOk && endOk
        }
        else -> {
            val window = durationMillis ?: return true
            timestampMillis >= (nowMillis - window)
        }
    }
}

enum class HistoryCategoryFilter(val label: String) {
    ALL("All"),
    WIFI("Wi-Fi"),
    MOBILE_DATA("Mobile Data"),
    SPEED_TESTS("Speed Tests"),
    OPTIMIZATION_EVENTS("Optimization Events")
}

enum class HistorySortOption(val label: String) {
    NEWEST("Newest"),
    FASTEST_DOWNLOAD("Download"),
    LOWEST_PING("Ping"),
    STRONGEST_WIFI("Wi-Fi RSSI"),
    STRONGEST_CELLULAR("Cellular")
}

enum class SignalRatingFilter(val label: String) {
    ALL("All Ratings"),
    GOOD_PLUS("4–5★"),
    FAIR_PLUS("3★+"),
    WEAK_ONLY("1–2★"),
    UNRATED("Unrated");

    fun matches(rating: Int?): Boolean = when (this) {
        ALL -> true
        GOOD_PLUS -> rating != null && rating >= 4
        FAIR_PLUS -> rating != null && rating >= 3
        WEAK_ONLY -> rating != null && rating <= 2
        UNRATED -> rating == null
    }
}

class HanViewModel(application: Application) : AndroidViewModel(application) {

    private val hanDatabase = HanDatabase.getInstance(application)
    private val diagnosticsEngine = DiagnosticsEngine()

    private val repository = HanRepository(
        jsonStore = HanJsonStore(File(application.filesDir, "han-data")),
        savedSignalPlaceRepository = SavedSignalPlaceRepository(hanDatabase.savedSignalPlaceDao()),
        diagnosticsRepository = HanDiagnosticsRepository(
            diagnosticDao = hanDatabase.signalDiagnosticDao(),
            speedTestDao = hanDatabase.speedTestDao(),
            networkEventDao = hanDatabase.networkEventDao(),
            sessionDao = hanDatabase.networkMonitoringSessionDao(),
            trafficSnapshotDao = hanDatabase.networkTrafficSnapshotDao(),
            signalMeasurementDao = hanDatabase.signalMeasurementDao(),
            diagnosticSessionDao = hanDatabase.diagnosticSessionDao(),
            dnsDiagnosticDao = hanDatabase.dnsDiagnosticDao(),
            latencyDiagnosticDao = hanDatabase.latencyDiagnosticDao()
        ),
        preferences = HanPreferencesRepository(application),
        networkMonitor = AndroidNetworkMonitor(application),
        speedTestEngine = SpeedTestEngine(),
        diagnosticsEngine = diagnosticsEngine,
        networkOptimizer = NetworkOptimizer(diagnosticsEngine)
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

    // Persistent offline Room streams
    val roomDiagnostics: StateFlow<List<SignalDiagnosticEntity>> = repository.roomDiagnostics.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val roomSpeedTests: StateFlow<List<SpeedTestEntity>> = repository.roomSpeedTests.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val roomNetworkEvents: StateFlow<List<NetworkEventEntity>> = repository.roomNetworkEvents.stateIn(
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
                maxDurationSeconds = 16L,
                currentTransportProvider = { repository.captureNetworkSnapshot().transport }
            ) { _, _, _, _, _ -> }
        }
    )

    val monitoringState: StateFlow<MonitoringState> = liveController.state
    val liveSnapshot: StateFlow<LiveNetworkSnapshot> = liveController.liveSnapshot
    val recentLivePoints: StateFlow<List<LiveMeasurementPoint>> = liveController.recentPoints
    val signalHistoryLast10Minutes: StateFlow<List<LiveMeasurementPoint>> =
        liveController.signalHistoryLast10Minutes

    // Phase 1 single-source-of-truth monitoring engine shared with NetworkMonitoringService
    private val phase1Engine = HanMonitoringHolder.getEngine(application)
    val phase1State: StateFlow<Phase1MonitoringState> = phase1Engine.state
    private val overlayPrefs = OverlayPreferences(application)
    private var overlayRecheckJob: Job? = null
    @Volatile
    private var isAppVisible: Boolean = true
    private val appOpsManager: AppOpsManager? =
        application.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
    private val overlayOpChangedListener = AppOpsManager.OnOpChangedListener { op, pkg ->
        if (op == AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW && pkg == getApplication<Application>().packageName) {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                val ctx = getApplication<Application>()
                val permission = OverlayStateResolver.checkPermission(ctx)
                val pending = overlayPrefs.isPendingEnableAfterGrant()
                if (permission == OverlayPermissionStatus.GRANTED && pending && isAppVisible) {
                    refreshAllPermissions()
                } else {
                    HanMonitoringHolder.refreshOverlayState(
                        context = ctx,
                        isOverlayEnabled = overlayPrefs.isOverlayEnabled(),
                        isOverlayVisible = HanMonitoringHolder.overlayState.value.isOverlayVisible &&
                            permission == OverlayPermissionStatus.GRANTED,
                        isUsingNotificationFallback = overlayPrefs.isOverlayEnabled() &&
                            permission != OverlayPermissionStatus.GRANTED
                    )
                    if (BackgroundMonitoringManager.isForegroundServiceRunning) {
                        runCatching { NetworkMonitoringService.refreshOverlay(ctx) }
                            .onFailure { Log.w("HanOverlay", "refreshOverlay after op change failed", it) }
                    }
                }
            }
        }
    }
    val overlayState: StateFlow<OverlayUiSnapshot> = HanMonitoringHolder.overlayState

    // Phase 13: Local Wi-Fi Security Intelligence & Protection
    private val wifiSecurityStore = WifiSecurityStore(application)
    private val wifiSecurityEngine = WifiSecurityEngine()
    private val _wifiSecurityState = MutableStateFlow(
        WifiSecurityUiState(
            settings = wifiSecurityStore.loadSettings(),
            knownNetworks = wifiSecurityStore.loadBaselines().values.sortedByDescending { it.lastSeenMillis },
            history = wifiSecurityStore.loadHistory(),
            isLocationPermissionGranted = HanPermissionManager.inspect(application).location.isGranted,
            isNotificationPermissionGranted = WifiSecurityNotifier.hasNotificationPermission(application),
            isDeviceOwnerManaged = WifiSecurityProtector.isDeviceOwnerManaged(application)
        )
    )
    val wifiSecurityState: StateFlow<WifiSecurityUiState> = _wifiSecurityState.asStateFlow()
    private var prevSecNetworkKey: String? = null
    private var prevSecGateway: String? = null
    private var prevSecDns: List<String> = emptyList()
    private var prevSecBssid: String? = null
    private var recentUnexpectedDisconnects = 0
    private var lastDisconnectWindowStartMillis = 0L
    private var lastRecordedSecFingerprint: String? = null

    // Centralized lifecycle-aware Android permission snapshot
    private val _permanentlyDeniedKeys = MutableStateFlow<Set<String>>(emptySet())
    private val _permissionSnapshot = MutableStateFlow(HanPermissionManager.inspect(application))
    val permissionSnapshot: StateFlow<HanPermissionSnapshot> = _permissionSnapshot.asStateFlow()

    val monitoringSessions: StateFlow<List<NetworkMonitoringSessionEntity>> =
        hanDatabase.networkMonitoringSessionDao().observeAll().stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Phase 2 aggregated signal history (persisted in Room v3 signal_measurements)
    private val signalHistoryCollector = SignalHistoryCollector()
    val recentSignalMeasurements: StateFlow<List<SignalMeasurementEntity>> =
        hanDatabase.signalMeasurementDao().observeRecent(limit = 200).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Phase 2 optional user-initiated nearby Wi-Fi scanner
    private val wifiScanManager = WifiScanManager(application)
    val wifiScanState: StateFlow<WifiScanState> = wifiScanManager.state

    val snapshot: StateFlow<NetworkSnapshot> = liveSnapshot
        .map { it.network }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = NetworkSnapshot()
        )

    private val _speedTestState = MutableStateFlow(SpeedTestUiState())
    val speedTestState: StateFlow<SpeedTestUiState> = _speedTestState.asStateFlow()

    private val _optimizationState = MutableStateFlow(NetworkOptimizationState())
    val optimizationState: StateFlow<NetworkOptimizationState> = _optimizationState.asStateFlow()

    private val _diagnosticsSuite = MutableStateFlow(DiagnosticsSuiteState())
    val diagnosticsSuite: StateFlow<DiagnosticsSuiteState> = _diagnosticsSuite.asStateFlow()

    private val _pingState = MutableStateFlow(PingDiagnosticsState())
    val pingState: StateFlow<PingDiagnosticsState> = _pingState.asStateFlow()

    private val _dnsState = MutableStateFlow(DnsDiagnosticsState())
    val dnsState: StateFlow<DnsDiagnosticsState> = _dnsState.asStateFlow()

    // Phase 3 Advanced Network Diagnostics Engine state & Room v4 session history
    private val phase3Coordinator = AdvancedDiagnosticsCoordinator(application)
    private val _phase3State = MutableStateFlow(
        Phase3DiagnosticsUiState(
            config = DiagnosticRunConfig(latencyHost = settings.value.defaultPingHost)
        )
    )
    val phase3State: StateFlow<Phase3DiagnosticsUiState> = _phase3State.asStateFlow()

    val diagnosticSessions: StateFlow<List<DiagnosticSessionEntity>> =
        hanDatabase.diagnosticSessionDao().observeRecent(limit = 50).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _expandedDiagnosticSessionId = MutableStateFlow<Long?>(null)
    val expandedDiagnosticSessionId: StateFlow<Long?> = _expandedDiagnosticSessionId.asStateFlow()
    private val _expandedDnsRecords = MutableStateFlow<List<DnsDiagnosticEntity>>(emptyList())
    val expandedDnsRecords: StateFlow<List<DnsDiagnosticEntity>> = _expandedDnsRecords.asStateFlow()
    private val _expandedLatencyRecords = MutableStateFlow<List<LatencyDiagnosticEntity>>(emptyList())
    val expandedLatencyRecords: StateFlow<List<LatencyDiagnosticEntity>> = _expandedLatencyRecords.asStateFlow()

    private var phase3Job: Job? = null

    // Places filtering & comparison
    private val _placeSearchQuery = MutableStateFlow("")
    val placeSearchQuery: StateFlow<String> = _placeSearchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<PlaceCategory?>(null)
    val selectedCategory: StateFlow<PlaceCategory?> = _selectedCategory.asStateFlow()

    private val _selectedRatingFilter = MutableStateFlow(SignalRatingFilter.ALL)
    val selectedRatingFilter: StateFlow<SignalRatingFilter> = _selectedRatingFilter.asStateFlow()

    private val _selectedCompareIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedCompareIds: StateFlow<Set<String>> = _selectedCompareIds.asStateFlow()

    val filteredPlaceAggregates: StateFlow<List<PlaceAggregates>> = combine(
        placeAggregates,
        placeSearchQuery,
        selectedCategory,
        selectedRatingFilter
    ) { aggregates, query, category, ratingFilter ->
        val q = query.trim().lowercase()
        aggregates.filter { agg ->
            val p = agg.place
            val matchesCat = category == null || p.category == category
            val matchesRating = ratingFilter.matches(p.signalRating)
            val matchesQuery = q.isEmpty() ||
                p.name.lowercase().contains(q) ||
                (p.building?.lowercase()?.contains(q) == true) ||
                (p.floor?.lowercase()?.contains(q) == true) ||
                (p.locationLabel?.lowercase()?.contains(q) == true) ||
                (p.notes?.lowercase()?.contains(q) == true) ||
                (agg.latestMeasurement?.wifiSsid?.lowercase()?.contains(q) == true)
            matchesCat && matchesRating && matchesQuery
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

    // History filtering (Room Diagnostics, Speed Tests, Optimization & Connectivity Events)
    private val _historySearchQuery = MutableStateFlow("")
    val historySearchQuery: StateFlow<String> = _historySearchQuery.asStateFlow()

    private val _historyDateRange = MutableStateFlow(DateRangeFilter.ALL_TIME)
    val historyDateRange: StateFlow<DateRangeFilter> = _historyDateRange.asStateFlow()

    private val _customDateStartMillis = MutableStateFlow<Long?>(null)
    val customDateStartMillis: StateFlow<Long?> = _customDateStartMillis.asStateFlow()

    private val _customDateEndMillis = MutableStateFlow<Long?>(null)
    val customDateEndMillis: StateFlow<Long?> = _customDateEndMillis.asStateFlow()

    private val _historyCategoryFilter = MutableStateFlow(HistoryCategoryFilter.ALL)
    val historyCategoryFilter: StateFlow<HistoryCategoryFilter> = _historyCategoryFilter.asStateFlow()

    private data class RoomHistoryFilterParams(
        val query: String,
        val dateRange: DateRangeFilter,
        val customStart: Long?,
        val customEnd: Long?,
        val category: HistoryCategoryFilter
    )

    private val roomHistoryFilterParams = combine(
        historySearchQuery,
        historyDateRange,
        customDateStartMillis,
        customDateEndMillis,
        historyCategoryFilter
    ) { q, range, start, end, cat ->
        RoomHistoryFilterParams(q, range, start, end, cat)
    }

    val filteredRoomDiagnostics: StateFlow<List<SignalDiagnosticEntity>> = combine(
        roomDiagnostics,
        roomHistoryFilterParams
    ) { items, params ->
        val q = params.query.trim().lowercase()
        items.filter { d ->
            val matchesDate = params.dateRange.matches(
                timestampMillis = d.timestamp,
                customStartMillis = params.customStart,
                customEndMillis = params.customEnd
            )
            val matchesCategory = when (params.category) {
                HistoryCategoryFilter.ALL -> true
                HistoryCategoryFilter.WIFI -> d.networkType.equals(HanDiagnosticsRepository.NETWORK_TYPE_WIFI, ignoreCase = true)
                HistoryCategoryFilter.MOBILE_DATA -> d.networkType.equals(HanDiagnosticsRepository.NETWORK_TYPE_MOBILE, ignoreCase = true)
                HistoryCategoryFilter.SPEED_TESTS -> d.downloadSpeedMbps != null || d.uploadSpeedMbps != null
                HistoryCategoryFilter.OPTIMIZATION_EVENTS -> false
            }
            val matchesQuery = q.isEmpty() ||
                d.networkType.lowercase().contains(q) ||
                (d.wifiSSID?.lowercase()?.contains(q) == true) ||
                (d.cellularOperator?.lowercase()?.contains(q) == true) ||
                d.signalQuality.lowercase().contains(q) ||
                d.diagnosticSummary.lowercase().contains(q)
            matchesDate && matchesCategory && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val filteredRoomSpeedTests: StateFlow<List<SpeedTestEntity>> = combine(
        roomSpeedTests,
        roomHistoryFilterParams
    ) { items, params ->
        val q = params.query.trim().lowercase()
        items.filter { s ->
            val matchesDate = params.dateRange.matches(
                timestampMillis = s.timestamp,
                customStartMillis = params.customStart,
                customEndMillis = params.customEnd
            )
            val matchesCategory = when (params.category) {
                HistoryCategoryFilter.ALL, HistoryCategoryFilter.SPEED_TESTS -> true
                HistoryCategoryFilter.WIFI -> s.networkType.equals(HanDiagnosticsRepository.NETWORK_TYPE_WIFI, ignoreCase = true)
                HistoryCategoryFilter.MOBILE_DATA -> s.networkType.equals(HanDiagnosticsRepository.NETWORK_TYPE_MOBILE, ignoreCase = true)
                HistoryCategoryFilter.OPTIMIZATION_EVENTS -> false
            }
            val matchesQuery = q.isEmpty() ||
                s.networkType.lowercase().contains(q) ||
                s.testEndpoint.lowercase().contains(q) ||
                s.testStatus.lowercase().contains(q)
            matchesDate && matchesCategory && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val filteredRoomEvents: StateFlow<List<NetworkEventEntity>> = combine(
        roomNetworkEvents,
        roomHistoryFilterParams
    ) { items, params ->
        val q = params.query.trim().lowercase()
        items.filter { e ->
            val matchesDate = params.dateRange.matches(
                timestampMillis = e.timestamp,
                customStartMillis = params.customStart,
                customEndMillis = params.customEnd
            )
            val matchesCategory = when (params.category) {
                HistoryCategoryFilter.ALL -> true
                HistoryCategoryFilter.OPTIMIZATION_EVENTS ->
                    e.eventType == HanDiagnosticsRepository.EVENT_OPTIMIZATION ||
                        e.eventType == HanDiagnosticsRepository.EVENT_AIRPLANE_REFRESH
                HistoryCategoryFilter.WIFI ->
                    e.currentNetworkType.equals(HanDiagnosticsRepository.NETWORK_TYPE_WIFI, ignoreCase = true) ||
                        e.previousNetworkType.equals(HanDiagnosticsRepository.NETWORK_TYPE_WIFI, ignoreCase = true)
                HistoryCategoryFilter.MOBILE_DATA ->
                    e.currentNetworkType.equals(HanDiagnosticsRepository.NETWORK_TYPE_MOBILE, ignoreCase = true) ||
                        e.previousNetworkType.equals(HanDiagnosticsRepository.NETWORK_TYPE_MOBILE, ignoreCase = true)
                HistoryCategoryFilter.SPEED_TESTS -> false
            }
            val matchesQuery = q.isEmpty() ||
                e.eventType.lowercase().contains(q) ||
                e.description.lowercase().contains(q) ||
                (e.currentNetworkType?.lowercase()?.contains(q) == true) ||
                (e.previousNetworkType?.lowercase()?.contains(q) == true)
            matchesDate && matchesCategory && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val feedbackManager = HanFeedbackManager()
    val feedbackMessage: StateFlow<HanFeedbackMessage?> = feedbackManager.currentFeedback
    private val networkStatusTracker = NetworkStatusNotificationTracker()

    private var speedTestJob: Job? = null
    private var diagnosticsJob: Job? = null
    private var optimizationJob: Job? = null
    private var airplaneReconnectJob: Job? = null
    private var intelligenceJob: Job? = null
    private var lastManualRefreshMillis: Long = 0L
    private var lastObservedTransport: NetworkTransport? = null

    // Phase 4 Local Network Intelligence Repository & State
    private val intelligenceRepository = IntelligenceRepository(
        speedTestDao = hanDatabase.speedTestDao(),
        signalDiagnosticDao = hanDatabase.signalDiagnosticDao(),
        networkEventDao = hanDatabase.networkEventDao(),
        signalMeasurementDao = hanDatabase.signalMeasurementDao(),
        diagnosticSessionDao = hanDatabase.diagnosticSessionDao(),
        dnsDiagnosticDao = hanDatabase.dnsDiagnosticDao(),
        insightDao = hanDatabase.networkInsightDao(),
        anomalyDao = hanDatabase.networkAnomalyDao(),
        recommendationDao = hanDatabase.networkRecommendationDao()
    )

    private val _intelligenceState = MutableStateFlow(IntelligenceUiState())
    val intelligenceState: StateFlow<IntelligenceUiState> = _intelligenceState.asStateFlow()

    // Phase 5 Smart Signal Mapping & Location Intelligence Repository & State
    val floorPlanImageStorage = FloorPlanImageStorage(application)
    private val mappingRepository = SignalMappingRepository(
        savedLocationDao = hanDatabase.savedLocationDao(),
        floorPlanDao = hanDatabase.floorPlanDao(),
        measurementPointDao = hanDatabase.measurementPointDao(),
        locationMeasurementDao = hanDatabase.locationMeasurementDao(),
        imageStorage = floorPlanImageStorage
    )

    private val _phase5Controls = MutableStateFlow(Phase5UiState())

    val phase5State: StateFlow<Phase5UiState> = combine(
        mappingRepository.observeLocations(),
        mappingRepository.observeFloorPlans(),
        mappingRepository.observeMeasurementPoints(),
        mappingRepository.observeMeasurements(limit = 500),
        _phase5Controls
    ) { locations, plans, points, measurements, controls ->
        val resolvedPlanId = controls.selectedFloorPlanId?.takeIf { id -> plans.any { it.id == id } }
            ?: plans.firstOrNull()?.id
        controls.copy(
            savedLocations = locations,
            floorPlans = plans,
            measurementPoints = points,
            locationMeasurements = measurements,
            selectedFloorPlanId = resolvedPlanId
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = Phase5UiState()
    )

    // Phase 6 Smart Network Optimization & Automated Troubleshooting Engine
    private val optimizationHistoryRepo = OptimizationHistoryRepository(
        sessionDao = hanDatabase.optimizationSessionDao(),
        actionDao = hanDatabase.optimizationActionDao(),
        comparisonDao = hanDatabase.optimizationComparisonDao()
    )

    private val _phase6State = MutableStateFlow(Phase6OptimizationUiState())
    val phase6State: StateFlow<Phase6OptimizationUiState> = combine(
        _phase6State,
        optimizationHistoryRepo.observeSessions(limit = 100),
        optimizationHistoryRepo.observeComparisons(limit = 100)
    ) { state, sessions, comparisons ->
        val resumable = if (state.activeWorkflow == null) {
            sessions.firstOrNull { it.status == "IN_PROGRESS" }
        } else null
        state.copy(
            historySessions = sessions,
            historyComparisons = comparisons,
            resumableSession = resumable
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = Phase6OptimizationUiState()
    )

    // Phase 7 Smart Alerts, Background Monitoring & Home-Screen Widgets
    private val alertRuleRepo = AlertRuleRepository(application)
    private val notificationHistoryRepo = NotificationHistoryRepository(hanDatabase.networkAlertDao())
    private val _phase7UiOverrides = MutableStateFlow(Phase7UiOverrides())

    private data class Phase7UiOverrides(
        val selectedCategory: AlertCategory? = null,
        val showOnlyActive: Boolean = false,
        val hasPermission: Boolean = true
    )

    val phase7State: StateFlow<Phase7AlertsUiState> = combine(
        alertRuleRepo.rulesFlow,
        alertRuleRepo.widgetPrefsFlow,
        notificationHistoryRepo.observeActive(),
        notificationHistoryRepo.observeRecent(limit = 200),
        _phase7UiOverrides
    ) { rules, widgetPrefs, active, history, overrides ->
        val lastCheck = alertRuleRepo.lastBackgroundCheckMillis.takeIf { it > 0L }
        Phase7AlertsUiState(
            rules = rules,
            widgetPrefs = widgetPrefs,
            activeAlerts = active,
            alertHistory = history,
            isQuietHoursActiveNow = QuietHoursEvaluator.isInQuietHours(rules),
            hasNotificationPermission = HanWidgetNotificationHelper.hasNotificationPermission(getApplication()),
            isBackgroundServiceRunning = BackgroundMonitoringManager.isForegroundServiceRunning,
            isPeriodicCheckScheduled = rules.backgroundMonitoringEnabled && !rules.monitoringPaused,
            lastBackgroundCheckMillis = lastCheck,
            selectedHistoryCategory = overrides.selectedCategory,
            showOnlyActiveInHistory = overrides.showOnlyActive
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = Phase7AlertsUiState(
            rules = alertRuleRepo.getRules(),
            widgetPrefs = alertRuleRepo.getWidgetPrefs(),
            hasNotificationPermission = HanWidgetNotificationHelper.hasNotificationPermission(application)
        )
    )

    // Phase 8 Advanced Network Usage Analytics & Data Consumption Intelligence
    private val usageRepository = UsageRepository(application)
    private val _phase8UiOverrides = MutableStateFlow(Phase8UiOverrides())

    private data class Phase8UiOverrides(
        val period: UsagePeriod = UsagePeriod.DAILY,
        val networkFilter: UsageNetworkFilter = UsageNetworkFilter.ALL,
        val customStartMillis: Long? = null,
        val customEndMillis: Long? = null,
        val appAvailability: AppUsageAvailability = AppUsageAvailability.PERMISSION_REQUIRED,
        val appEntries: List<AppUsageEntry> = emptyList(),
        val isTrackingSupported: Boolean = true,
        val isUsingExactStats: Boolean = false
    )

    val phase8State: StateFlow<Phase8UsageUiState> = combine(
        usageRepository.observeAllBuckets(limit = 1_440),
        usageRepository.observeRecentSessions(limit = 10),
        usageRepository.limitRepo.settingsFlow,
        _phase8UiOverrides
    ) { buckets, sessions, limitSettings, overrides ->
        val now = System.currentTimeMillis()
        val summary = UsageAnalyticsEngine.buildSummary(
            period = overrides.period,
            allBuckets = buckets,
            networkFilter = overrides.networkFilter,
            nowMillis = now,
            customStartMillis = overrides.customStartMillis,
            customEndMillis = overrides.customEndMillis
        )
        val today = UsageAnalyticsEngine.buildSummary(UsagePeriod.DAILY, buckets, UsageNetworkFilter.ALL, now).totals
        val week = UsageAnalyticsEngine.buildSummary(UsagePeriod.WEEKLY, buckets, UsageNetworkFilter.ALL, now).totals
        val month = UsageAnalyticsEngine.buildSummary(UsagePeriod.MONTHLY, buckets, UsageNetworkFilter.ALL, now)
        val progress = UsageLimitEvaluator.buildProgress(
            settings = limitSettings,
            todayTotals = today,
            weekTotals = week,
            monthTotals = month.totals,
            monthWifiTotals = month.wifiTotals,
            monthMobileTotals = month.mobileTotals,
            nowMillis = now
        )
        Phase8UsageUiState(
            selectedPeriod = overrides.period,
            selectedNetworkFilter = overrides.networkFilter,
            customStartMillis = overrides.customStartMillis,
            customEndMillis = overrides.customEndMillis,
            summary = summary,
            todayTotals = today,
            weekTotals = week,
            monthTotals = month.totals,
            monthWifiTotals = month.wifiTotals,
            monthMobileTotals = month.mobileTotals,
            currentSession = sessions.firstOrNull(),
            recentBuckets = buckets,
            patterns = UsageAnalyticsEngine.detectPatterns(buckets, now),
            limitSettings = limitSettings,
            limitProgress = progress,
            appUsageAvailability = overrides.appAvailability,
            appUsageEntries = overrides.appEntries,
            isUsingExactNetworkStats = overrides.isUsingExactStats,
            isTrackingSupported = overrides.isTrackingSupported,
            lastSyncedMillis = usageRepository.limitRepo.lastSyncedMillis.takeIf { it > 0L }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = Phase8UsageUiState(limitSettings = usageRepository.limitRepo.getSettings())
    )

    // Phase 9 Local Network Health Diagnostics, Troubleshooting & Smart Recommendations
    private val healthReportRepo = HealthReportRepository(hanDatabase.networkHealthReportDao())
    private val oneTapDiagnosisRunner = OneTapDiagnosisRunner(
        context = application,
        diagnosticsEngine = diagnosticsEngine,
        reportRepository = healthReportRepo,
        alertRuleRepository = alertRuleRepo,
        notificationHistoryRepository = notificationHistoryRepo
    )
    private val _phase9WorkingState = MutableStateFlow(Phase9HealthUiState())
    private var phase9DiagnosisJob: Job? = null

    val phase9State: StateFlow<Phase9HealthUiState> = combine(
        _phase9WorkingState,
        healthReportRepo.observeRecent(limit = 100)
    ) { working, reports ->
        val selected = working.selectedCompareIds.filter { id -> reports.any { it.id == id } }.toSet()
        val comparison = if (selected.size == 2) {
            val pair = reports.filter { it.id in selected }
            if (pair.size == 2) HealthReportRepository.compareReports(pair[0], pair[1]) else null
        } else {
            null
        }
        working.copy(
            reports = reports,
            latestReport = reports.firstOrNull(),
            selectedCompareIds = selected,
            comparison = comparison
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = Phase9HealthUiState()
    )

    // Phase 10 Security, Adaptive Battery, Data Retention & Production Readiness
    private val retentionRepo = DataRetentionRepository(application)
    private val maintenanceManager = DataMaintenanceManager(hanDatabase, retentionRepo)
    private val _phase10WorkingState = MutableStateFlow(
        Phase10ProductionUiState(
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE
        )
    )

    val phase10State: StateFlow<Phase10ProductionUiState> = combine(
        retentionRepo.settingsFlow,
        _phase10WorkingState
    ) { retention, working ->
        working.copy(
            retentionSettings = retention,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = Phase10ProductionUiState(
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE
        )
    )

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
        // Keep Phase 1 sampling configuration synced & start single monitoring session
        viewModelScope.launch(Dispatchers.IO) {
            var phase1Started = false
            repository.settings
                .map { Triple(it.foregroundTrafficIntervalSec, it.backgroundTrafficIntervalSec, it.backgroundMonitoringEnabled) }
                .distinctUntilChanged()
                .collect { (fgSec, bgSec, bgEnabled) ->
                    phase1Engine.configureSampling(
                        foregroundIntervalSec = fgSec,
                        backgroundIntervalSec = bgSec,
                        backgroundEnabled = bgEnabled
                    )
                    if (!phase1Started) {
                        phase1Started = true
                        phase1Engine.start()
                    }
                }
        }
        runCatching {
            appOpsManager?.startWatchingMode(
                AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                application.packageName,
                overlayOpChangedListener
            )
        }.onFailure {
            Log.w("HanOverlay", "Unable to register AppOps overlay watcher", it)
        }
        // Keep shared Phase 11 overlay state synced even when the foreground service is stopped
        viewModelScope.launch(Dispatchers.IO) {
            phase1Engine.state.collect {
                if (!BackgroundMonitoringManager.isForegroundServiceRunning) {
                    val enabled = overlayPrefs.isOverlayEnabled()
                    val permission = OverlayStateResolver.checkPermission(getApplication())
                    HanMonitoringHolder.refreshOverlayState(
                        context = getApplication(),
                        isOverlayEnabled = enabled,
                        isOverlayVisible = false,
                        isUsingNotificationFallback = enabled && permission != OverlayPermissionStatus.GRANTED
                    )
                }
            }
        }
        // Surface concise minimalist alerts from Phase 1 drop detector (if alerts enabled)
        viewModelScope.launch(Dispatchers.IO) {
            phase1Engine.events.collect { event ->
                if (!settings.value.networkAlertsEnabled) return@collect
                when (event.eventType) {
                    NetworkEventTypes.CONNECTION_RESTORED,
                    NetworkEventTypes.INTERNET_RESTORED ->
                        feedbackManager.showSuccess("Connection restored")
                    NetworkEventTypes.INTERNET_UNAVAILABLE ->
                        feedbackManager.showError("No internet")
                    NetworkEventTypes.CONNECTION_LOST ->
                        feedbackManager.showWarning("Network disconnected")
                    NetworkEventTypes.REPEATED_DISCONNECTION ->
                        feedbackManager.showError("Frequent drops detected")
                }
            }
        }
        // Update Phase 13 Wi-Fi security assessment from existing snapshot & disconnect streams
        viewModelScope.launch(Dispatchers.IO) {
            snapshot.collect { snap ->
                evaluateWifiSecurity(snap, forceAlert = false)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            phase1Engine.events.collect { event ->
                if (event.eventType == NetworkEventTypes.CONNECTION_LOST ||
                    event.eventType == NetworkEventTypes.REPEATED_DISCONNECTION
                ) {
                    val now = System.currentTimeMillis()
                    if (now - lastDisconnectWindowStartMillis > 10L * 60_000L) {
                        recentUnexpectedDisconnects = 0
                        lastDisconnectWindowStartMillis = now
                    }
                    recentUnexpectedDisconnects += 1
                    evaluateWifiSecurity(snapshot.value, forceAlert = false)
                }
            }
        }
        // Update home screen widgets on transport transitions (Room events owned by Phase 1 engine)
        viewModelScope.launch(Dispatchers.IO) {
            snapshot
                .map { it.transport }
                .distinctUntilChanged()
                .collect { newTransport ->
                    val prev = lastObservedTransport
                    lastObservedTransport = newTransport
                    if (prev != null && prev != newTransport) {
                        runCatching {
                            HanWidgetUpdater.updateAllWidgets(getApplication())
                        }
                    }
                }
        }
        // Global Network Status & No-Signal Notification System + Phase 2 aggregated signal history
        viewModelScope.launch(Dispatchers.IO) {
            snapshot.collect { snap ->
                val alert = networkStatusTracker.evaluateTransition(snap)
                if (alert != null) {
                    feedbackManager.show(alert.message, alert.type)
                }
                val aggregated = signalHistoryCollector.record(snap)
                if (aggregated != null) {
                    runCatching { hanDatabase.signalMeasurementDao().insert(aggregated) }
                }
            }
        }
        // Keep Phase 4 persisted intelligence rows and settings reactive
        viewModelScope.launch(Dispatchers.IO) {
            combine(
                intelligenceRepository.insightsFlow,
                intelligenceRepository.anomaliesFlow,
                intelligenceRepository.recommendationsFlow,
                repository.settings.map { it.intelligenceSettings }.distinctUntilChanged()
            ) { insights, anomalies, recs, intelSettings ->
                Quad(insights, anomalies, recs, intelSettings)
            }.collect { (insights, anomalies, recs, intelSettings) ->
                _intelligenceState.update { cur ->
                    cur.copy(
                        settings = intelSettings,
                        persistedInsights = insights,
                        persistedAnomalies = anomalies,
                        persistedRecommendations = recs
                    )
                }
            }
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    // --- Phase 4 Local Network Intelligence Controls ---

    fun refreshIntelligence(force: Boolean = false) {
        if (intelligenceJob?.isActive == true && !force) return
        intelligenceJob?.cancel()
        intelligenceJob = viewModelScope.launch(Dispatchers.IO) {
            _intelligenceState.update { it.copy(isAnalyzing = true) }
            try {
                val cur = _intelligenceState.value
                val netLabel = HanDiagnosticsRepository.normalizeNetworkType(snapshot.value.transport)
                val result = intelligenceRepository.runLocalAnalysis(
                    settings = cur.settings,
                    networkTypeLabel = netLabel,
                    trendPeriod = cur.selectedTrendPeriod,
                    comparisonMode = cur.selectedComparisonMode,
                    placeMeasurements = allMeasurements.value,
                    locationIdA = cur.selectedLocationIdA,
                    locationIdB = cur.selectedLocationIdB,
                    wifiSsidA = cur.selectedWifiSsidA,
                    wifiSsidB = cur.selectedWifiSsidB,
                    force = force
                )
                _intelligenceState.update {
                    it.copy(
                        isAnalyzing = false,
                        qualityReport = result.qualityReport,
                        trendResult = result.trendResult,
                        predictionReport = result.predictionReport,
                        comparisonResult = result.comparisonResult,
                        availableLocationOptions = result.availableLocationOptions,
                        availableWifiSsids = result.availableWifiSsids,
                        totalHistoricalRecords = result.totalRecords,
                        lastAnalyzedMillis = result.analyzedAtMillis
                    )
                }
                if (force) feedbackManager.showSuccess("Analysis updated")
            } catch (_: CancellationException) {
                _intelligenceState.update { it.copy(isAnalyzing = false) }
            } catch (_: Exception) {
                _intelligenceState.update { it.copy(isAnalyzing = false) }
                if (force) feedbackManager.showError("Analysis failed")
            }
        }
    }

    fun updateIntelligenceSettings(newSettings: IntelligenceSettings) {
        _intelligenceState.update { it.copy(settings = newSettings) }
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateIntelligenceSettings(newSettings)
            feedbackManager.showSuccess("Settings saved")
            refreshIntelligence(force = true)
        }
    }

    fun selectIntelligenceTrendPeriod(period: TrendPeriod) {
        _intelligenceState.update { it.copy(selectedTrendPeriod = period) }
        refreshIntelligence(force = true)
    }

    fun selectIntelligenceTrendMetric(metric: TrendMetric) {
        _intelligenceState.update { it.copy(selectedTrendMetric = metric) }
    }

    fun selectIntelligenceComparisonMode(mode: ComparisonMode) {
        _intelligenceState.update { it.copy(selectedComparisonMode = mode) }
        refreshIntelligence(force = true)
    }

    fun dismissInsight(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            intelligenceRepository.dismissInsight(id)
            feedbackManager.showInfo("Insight dismissed")
        }
    }

    fun dismissAnomaly(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            intelligenceRepository.dismissAnomaly(id)
            feedbackManager.showInfo("Anomaly dismissed")
        }
    }

    fun dismissRecommendation(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            intelligenceRepository.dismissRecommendation(id)
            feedbackManager.showInfo("Suggestion dismissed")
        }
    }

    fun clearIntelligenceHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            intelligenceRepository.clearIntelligenceHistory()
            _intelligenceState.update {
                it.copy(
                    persistedInsights = emptyList(),
                    persistedAnomalies = emptyList(),
                    persistedRecommendations = emptyList(),
                    lastAnalyzedMillis = null
                )
            }
            feedbackManager.showInfo("History cleared")
        }
    }

    override fun onCleared() {
        super.onCleared()
        speedTestJob?.cancel()
        diagnosticsJob?.cancel()
        phase3Job?.cancel()
        optimizationJob?.cancel()
        airplaneReconnectJob?.cancel()
        intelligenceJob?.cancel()
        overlayRecheckJob?.cancel()
        runCatching {
            appOpsManager?.stopWatchingMode(overlayOpChangedListener)
        }.onFailure {
            Log.w("HanOverlay", "Unable to unregister AppOps overlay watcher", it)
        }
        wifiScanManager.unregister()
        liveController.close()
    }

    // --- Phase 3 Advanced Network Diagnostics Controls ---

    fun updatePhase3Config(config: DiagnosticRunConfig) {
        _phase3State.update { it.copy(config = config) }
    }

    fun runFullPhase3Diagnostics() {
        if (_phase3State.value.progress.isRunning || _phase3State.value.runningSingleTestKey != null) return
        val cfg = _phase3State.value.config
        phase3Job?.cancel()
        phase3Job = viewModelScope.launch(Dispatchers.IO) {
            feedbackManager.showLoading("Diagnostics started")
            _phase3State.update {
                it.copy(
                    progress = FullDiagnosticsProgress(true, "Preparing diagnostics…", 0.04f, "start"),
                    networkChangedWarning = null
                )
            }
            liveController.refreshNow()
            val startSnap = repository.captureNetworkSnapshot()
            try {
                val (report, networkChanged) = phase3Coordinator.runFullSession(
                    config = cfg,
                    initialSnapshot = startSnap,
                    snapshotProvider = { repository.captureNetworkSnapshot() },
                    onStage = { stage ->
                        _phase3State.update { it.copy(progress = stage) }
                    },
                    onPartialUpdate = { internet, dns, latency, jitter, reliability, gateway, https ->
                        _phase3State.update { cur ->
                            cur.copy(
                                internetResult = internet ?: cur.internetResult,
                                dnsState = if (dns != null) cur.dnsState.copy(activeResult = dns) else cur.dnsState,
                                latencyResult = latency ?: cur.latencyResult,
                                jitterResult = jitter ?: cur.jitterResult,
                                probeReliabilityResult = reliability ?: cur.probeReliabilityResult,
                                gatewayResult = gateway ?: cur.gatewayResult,
                                httpsResult = https ?: cur.httpsResult
                            )
                        }
                    }
                )
                val savedId = persistPhase3Report(report, interrupted = false)
                _phase3State.update { cur ->
                    cur.copy(
                        progress = FullDiagnosticsProgress(false, "", 1f, null),
                        healthReport = report,
                        networkChangedWarning = if (networkChanged) {
                            "Active network changed during the test. Results may reflect both transports."
                        } else null,
                        lastSavedSessionId = savedId
                    )
                }
                when (report.classification) {
                    DiagnosticHealthClassification.HEALTHY -> feedbackManager.showSuccess("Diagnostics completed")
                    DiagnosticHealthClassification.MINOR_ISSUES -> feedbackManager.showWarning("Minor issues found")
                    else -> feedbackManager.showWarning("Issue detected")
                }
            } catch (_: CancellationException) {
                val cur = _phase3State.value
                val snapNow = repository.captureNetworkSnapshot()
                val interruptedInternet = cur.internetResult ?: InternetConnectivityAnalyzer.analyze(snapNow)
                val interruptedReport = NetworkHealthReportBuilder.build(
                    networkType = interruptedInternet.networkType,
                    internetResult = interruptedInternet,
                    dnsResult = cur.dnsState.activeResult,
                    latencyResult = cur.latencyResult,
                    jitterResult = cur.jitterResult,
                    probeReliabilityResult = cur.probeReliabilityResult,
                    gatewayResult = cur.gatewayResult,
                    httpsResult = cur.httpsResult,
                    interrupted = true
                )
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { persistPhase3Report(interruptedReport, interrupted = true) }
                }
                _phase3State.update {
                    it.copy(
                        progress = FullDiagnosticsProgress(false, "", 0f, null),
                        runningSingleTestKey = null,
                        healthReport = interruptedReport
                    )
                }
                feedbackManager.showWarning("Test cancelled")
            }
        }
    }

    fun cancelPhase3Diagnostics() {
        phase3Job?.cancel()
    }

    fun runPhase3DnsTest() {
        if (_phase3State.value.progress.isRunning || _phase3State.value.runningSingleTestKey != null) return
        val cfg = _phase3State.value.config
        phase3Job = viewModelScope.launch(Dispatchers.IO) {
            feedbackManager.showLoading("Testing DNS…")
            _phase3State.update { it.copy(runningSingleTestKey = "dns", dnsState = it.dnsState.copy(isRunning = true)) }
            try {
                val res = phase3Coordinator.runDns(cfg)
                val snap = repository.captureNetworkSnapshot()
                val internet = InternetConnectivityAnalyzer.analyze(snap, dnsResult = res, httpsResult = _phase3State.value.httpsResult)
                _phase3State.update {
                    it.copy(
                        runningSingleTestKey = null,
                        internetResult = internet,
                        dnsState = it.dnsState.copy(isRunning = false, activeResult = res)
                    )
                }
                if (res.success) feedbackManager.showSuccess("DNS test completed")
                else feedbackManager.showError("DNS lookup failed")
            } catch (_: CancellationException) {
                _phase3State.update { it.copy(runningSingleTestKey = null, dnsState = it.dnsState.copy(isRunning = false)) }
                feedbackManager.showWarning("Test cancelled")
            }
        }
    }

    fun comparePhase3DnsResolvers() {
        if (_phase3State.value.progress.isRunning || _phase3State.value.runningSingleTestKey != null) return
        val cfg = _phase3State.value.config
        phase3Job = viewModelScope.launch(Dispatchers.IO) {
            feedbackManager.showLoading("Comparing DNS…")
            _phase3State.update { it.copy(runningSingleTestKey = "dns_compare", dnsState = it.dnsState.copy(isRunning = true)) }
            try {
                val list = phase3Coordinator.compareDns(cfg.domain, cfg.customDnsResolverIp)
                _phase3State.update {
                    it.copy(
                        runningSingleTestKey = null,
                        dnsState = it.dnsState.copy(
                            isRunning = false,
                            comparisonResults = list,
                            activeResult = list.firstOrNull() ?: it.dnsState.activeResult
                        )
                    )
                }
                feedbackManager.showSuccess("DNS test completed")
            } catch (_: CancellationException) {
                _phase3State.update { it.copy(runningSingleTestKey = null, dnsState = it.dnsState.copy(isRunning = false)) }
                feedbackManager.showWarning("Test cancelled")
            }
        }
    }

    fun runPhase3LatencyTest() {
        if (_phase3State.value.progress.isRunning || _phase3State.value.runningSingleTestKey != null) return
        val cfg = _phase3State.value.config
        phase3Job = viewModelScope.launch(Dispatchers.IO) {
            feedbackManager.showLoading("Testing latency…")
            _phase3State.update { it.copy(runningSingleTestKey = "latency") }
            try {
                val (latency, jitter, reliability) = phase3Coordinator.runLatencyJitterLoss(cfg)
                _phase3State.update {
                    it.copy(
                        runningSingleTestKey = null,
                        latencyResult = latency,
                        jitterResult = jitter,
                        probeReliabilityResult = reliability
                    )
                }
                if (latency.successCount > 0) feedbackManager.showSuccess("Latency test completed")
                else feedbackManager.showWarning("Connection unavailable")
            } catch (_: CancellationException) {
                _phase3State.update { it.copy(runningSingleTestKey = null) }
                feedbackManager.showWarning("Test cancelled")
            }
        }
    }

    fun runPhase3GatewayTest() {
        if (_phase3State.value.progress.isRunning || _phase3State.value.runningSingleTestKey != null) return
        phase3Job = viewModelScope.launch(Dispatchers.IO) {
            feedbackManager.showLoading("Testing gateway…")
            _phase3State.update { it.copy(runningSingleTestKey = "gateway") }
            try {
                val res = phase3Coordinator.runGateway(repository.captureNetworkSnapshot())
                _phase3State.update { it.copy(runningSingleTestKey = null, gatewayResult = res) }
                feedbackManager.showSuccess("Diagnostics completed")
            } catch (_: CancellationException) {
                _phase3State.update { it.copy(runningSingleTestKey = null) }
                feedbackManager.showWarning("Test cancelled")
            }
        }
    }

    fun runPhase3HttpsTest() {
        if (_phase3State.value.progress.isRunning || _phase3State.value.runningSingleTestKey != null) return
        val cfg = _phase3State.value.config
        phase3Job = viewModelScope.launch(Dispatchers.IO) {
            feedbackManager.showLoading("Testing HTTPS…")
            _phase3State.update { it.copy(runningSingleTestKey = "https") }
            try {
                val res = phase3Coordinator.runHttps(cfg)
                val snap = repository.captureNetworkSnapshot()
                val internet = InternetConnectivityAnalyzer.analyze(
                    snap,
                    dnsResult = _phase3State.value.dnsState.activeResult,
                    httpsResult = res
                )
                _phase3State.update { it.copy(runningSingleTestKey = null, internetResult = internet, httpsResult = res) }
                if (res.connected) feedbackManager.showSuccess("Diagnostics completed")
                else feedbackManager.showError("Issue detected")
            } catch (_: CancellationException) {
                _phase3State.update { it.copy(runningSingleTestKey = null) }
                feedbackManager.showWarning("Test cancelled")
            }
        }
    }

    fun toggleExpandDiagnosticSession(sessionId: Long) {
        if (_expandedDiagnosticSessionId.value == sessionId) {
            _expandedDiagnosticSessionId.value = null
            _expandedDnsRecords.value = emptyList()
            _expandedLatencyRecords.value = emptyList()
            return
        }
        _expandedDiagnosticSessionId.value = sessionId
        viewModelScope.launch(Dispatchers.IO) {
            _expandedDnsRecords.value = hanDatabase.dnsDiagnosticDao().getBySession(sessionId)
            _expandedLatencyRecords.value = hanDatabase.latencyDiagnosticDao().getBySession(sessionId)
        }
    }

    fun deleteDiagnosticSession(sessionId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            hanDatabase.dnsDiagnosticDao().deleteBySession(sessionId)
            hanDatabase.latencyDiagnosticDao().deleteBySession(sessionId)
            hanDatabase.diagnosticSessionDao().deleteById(sessionId)
            if (_expandedDiagnosticSessionId.value == sessionId) {
                _expandedDiagnosticSessionId.value = null
                _expandedDnsRecords.value = emptyList()
                _expandedLatencyRecords.value = emptyList()
            }
            feedbackManager.showInfo("Record deleted")
        }
    }

    fun clearDiagnosticHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            hanDatabase.dnsDiagnosticDao().deleteAll()
            hanDatabase.latencyDiagnosticDao().deleteAll()
            hanDatabase.diagnosticSessionDao().deleteAll()
            _expandedDiagnosticSessionId.value = null
            _expandedDnsRecords.value = emptyList()
            _expandedLatencyRecords.value = emptyList()
            feedbackManager.showInfo("History cleared")
        }
    }

    private suspend fun persistPhase3Report(
        report: com.example.diagnostics.NetworkHealthReport,
        interrupted: Boolean
    ): Long? {
        return runCatching {
            val session = DiagnosticSessionEntity(
                timestamp = report.timestampMillis,
                networkType = report.networkType,
                internetStatus = report.internetResult.state.label,
                overallStatus = report.classification.label,
                averageLatency = report.latencyResult?.avgMs,
                averageJitter = report.jitterResult?.averageJitterMs,
                packetLossOrProbeFailureRate = report.probeReliabilityResult?.failureRatePercent,
                probeMethodLabel = report.probeReliabilityResult?.label,
                dnsStatus = report.dnsResult?.let {
                    if (it.success) "OK (${it.responseTimeMs ?: 0} ms)" else if (it.timedOut) "Timeout" else "Failed"
                },
                gatewayStatus = report.gatewayResult?.statusLabel,
                httpsStatus = report.httpsResult?.let {
                    if (it.connected) "HTTP ${it.httpStatusCode ?: "OK"}" else "Failed"
                },
                summary = report.summary,
                interrupted = interrupted
            )
            val sessionId = hanDatabase.diagnosticSessionDao().insert(session)
            report.dnsResult?.let { dns ->
                hanDatabase.dnsDiagnosticDao().insertAll(
                    listOf(
                        DnsDiagnosticEntity(
                            sessionId = sessionId,
                            resolverAddress = dns.resolverAddress,
                            domain = dns.domain,
                            responseTime = dns.responseTimeMs,
                            resolvedAddress = dns.resolvedAddresses.firstOrNull(),
                            success = dns.success,
                            errorMessage = dns.errorMessage,
                            timestamp = dns.timestampMillis
                        )
                    )
                )
            }
            report.latencyResult?.samples?.takeIf { it.isNotEmpty() }?.let { samples ->
                hanDatabase.latencyDiagnosticDao().insertAll(
                    samples.map { s ->
                        LatencyDiagnosticEntity(
                            sessionId = sessionId,
                            destination = s.destination,
                            probeMethod = s.method.label,
                            latency = s.latencyMs,
                            success = s.succeeded,
                            timestamp = s.timestampMillis
                        )
                    }
                )
            }
            sessionId
        }.getOrNull()
    }

    // --- Phase 2 Nearby Wi-Fi Scanner Controls ---

    fun loadCachedWifiScans() {
        val snap = snapshot.value
        wifiScanManager.loadCachedIfPermitted(
            hasLocationPermission = snap.hasLocationPermission,
            isLocationEnabled = snap.isLocationServicesEnabled,
            isWifiEnabled = snap.isWifiEnabled
        )
    }

    fun requestNearbyWifiScan() {
        val snap = snapshot.value
        val status = wifiScanManager.requestScan(
            hasLocationPermission = snap.hasLocationPermission,
            isLocationEnabled = snap.isLocationServicesEnabled,
            isWifiEnabled = snap.isWifiEnabled
        )
        when (status) {
            WifiScanStatus.SCANNING -> feedbackManager.showInfo("Scanning Wi-Fi…")
            WifiScanStatus.THROTTLED -> feedbackManager.showWarning("Scan throttled")
            WifiScanStatus.PERMISSION_DENIED -> feedbackManager.showWarning("Permission required")
            WifiScanStatus.LOCATION_OFF -> feedbackManager.showWarning("Location is off")
            WifiScanStatus.UNAVAILABLE -> feedbackManager.showWarning("Wi-Fi scan unavailable")
            else -> Unit
        }
    }

    // --- Real-Time Monitoring Controls ---

    fun startLiveMonitoring() {
        viewModelScope.launch(Dispatchers.IO) {
            liveController.start(settings.value.monitoringConfig)
            phase1Engine.start()
            if (settings.value.backgroundMonitoringEnabled) {
                runCatching { NetworkMonitoringService.start(getApplication()) }
            }
            feedbackManager.showSuccess("Monitoring started")
        }
    }

    fun pauseLiveMonitoring() {
        viewModelScope.launch(Dispatchers.IO) {
            liveController.pause("Paused by user")
            phase1Engine.pause()
            feedbackManager.showInfo("Monitoring paused")
        }
    }

    fun resumeLiveMonitoring() {
        viewModelScope.launch(Dispatchers.IO) {
            liveController.resume()
            phase1Engine.resume()
            feedbackManager.showSuccess("Monitoring resumed")
        }
    }

    fun stopLiveMonitoring() {
        viewModelScope.launch(Dispatchers.IO) {
            overlayRecheckJob?.cancel()
            overlayPrefs.setPendingEnableAfterGrant(false)
            overlayPrefs.setUserExplicitlyDisabled(true)
            overlayPrefs.setOverlayEnabled(false)
            liveController.stop()
            phase1Engine.stop()
            runCatching { NetworkMonitoringService.stop(getApplication()) }
            HanMonitoringHolder.refreshOverlayState(
                context = getApplication(),
                isOverlayEnabled = false,
                isOverlayVisible = false,
                isUsingNotificationFallback = false
            )
            feedbackManager.showInfo("Monitoring Stopped")
        }
    }

    /**
     * Refreshes EVERY Android permission state from the platform on resume or after
     * a permission request completes, immediately hiding granted permission prompts.
     */
    fun refreshAllPermissions() {
        val ctx = getApplication<Application>()
        val previous = _permissionSnapshot.value
        val current = HanPermissionManager.inspect(ctx, _permanentlyDeniedKeys.value)
        // Clear any permanently-denied flag once the user actually grants that permission
        val stillDenied = _permanentlyDeniedKeys.value.filterTo(mutableSetOf()) { key ->
            when (key) {
                HanPermissionManager.KEY_NOTIFICATIONS -> !current.notifications.isGranted
                HanPermissionManager.KEY_LOCATION -> !current.location.isGranted
                HanPermissionManager.KEY_PHONE_STATE -> !current.phoneState.isGranted
                HanPermissionManager.KEY_NEARBY_WIFI -> !current.nearbyWifi.isGranted
                else -> false
            }
        }
        if (stillDenied != _permanentlyDeniedKeys.value) {
            _permanentlyDeniedKeys.value = stillDenied
        }
        val finalSnapshot = HanPermissionManager.inspect(ctx, stillDenied)
        _permissionSnapshot.value = finalSnapshot

        // Immediately sync notification permission state for Phase 7 UI
        _phase7UiOverrides.update { it.copy(hasPermission = finalSnapshot.notifications.isGranted) }

        // Immediately sync Usage Access permission state for Phase 8 UI
        val usageGranted = finalSnapshot.usageAccess.isGranted
        if (previous.usageAccess.isGranted != usageGranted || usageGranted) {
            _phase8UiOverrides.update { it.copy(isUsingExactStats = usageGranted) }
            refreshPhase8AppUsageIfPermitted()
        }

        // Immediately refresh telemetry if Location, Phone State, or Nearby Wi-Fi changed
        if (previous.location != finalSnapshot.location ||
            previous.phoneState != finalSnapshot.phoneState ||
            previous.nearbyWifi != finalSnapshot.nearbyWifi
        ) {
            refreshTelemetryNow(force = true)
        }

        // Sync overlay permission & foreground service state
        refreshOverlayPermissionAndState()

        // Sync Phase 13 permission indicators immediately
        _wifiSecurityState.update {
            it.copy(
                isLocationPermissionGranted = finalSnapshot.location.isGranted,
                isNotificationPermissionGranted = WifiSecurityNotifier.hasNotificationPermission(ctx),
                isDeviceOwnerManaged = WifiSecurityProtector.isDeviceOwnerManaged(ctx)
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            evaluateWifiSecurity(snapshot.value, forceAlert = false)
        }
    }

    fun markPermissionPermanentlyDenied(key: String) {
        _permanentlyDeniedKeys.update { it + key }
        _permissionSnapshot.value = HanPermissionManager.inspect(
            getApplication(),
            _permanentlyDeniedKeys.value
        )
    }

    fun markOverlayEnablePending() {
        overlayPrefs.markDisclosureShown()
        overlayPrefs.setUserExplicitlyDisabled(false)
        overlayPrefs.setPendingEnableAfterGrant(true)
    }

    /**
     * Called when returning from Android overlay Settings (via ActivityResultLauncher).
     * Re-checks immediately and retries briefly for Android builds where AppOps updates lag.
     */
    fun onOverlaySettingsReturned() {
        overlayRecheckJob?.cancel()
        refreshAllPermissions()
        val ctx = getApplication<Application>()
        if (OverlayStateResolver.checkPermission(ctx) == OverlayPermissionStatus.GRANTED) {
            return
        }
        overlayRecheckJob = viewModelScope.launch {
            val delaysMs = longArrayOf(350L, 550L)
            for (waitMs in delaysMs) {
                delay(waitMs)
                val grantedNow = OverlayStateResolver.checkPermission(ctx) == OverlayPermissionStatus.GRANTED
                refreshOverlayPermissionAndState()
                if (grantedNow) {
                    refreshAllPermissions()
                    return@launch
                }
            }
            if (overlayPrefs.isPendingEnableAfterGrant() &&
                OverlayStateResolver.checkPermission(ctx) != OverlayPermissionStatus.GRANTED
            ) {
                overlayPrefs.setPendingEnableAfterGrant(false)
                overlayPrefs.setOverlayEnabled(false)
                HanMonitoringHolder.refreshOverlayState(
                    context = ctx,
                    isOverlayEnabled = false,
                    isOverlayVisible = false,
                    isUsingNotificationFallback = false
                )
            }
        }
    }

    fun refreshOverlayPermissionAndState() {
        val ctx = getApplication<Application>()
        val permission = OverlayStateResolver.checkPermission(ctx)
        val pendingEnable = overlayPrefs.isPendingEnableAfterGrant()
        val autoEnableOnGrant = permission == OverlayPermissionStatus.GRANTED &&
            !overlayPrefs.isOverlayEnabled() &&
            !overlayPrefs.hasUserExplicitlyDisabled()

        // Auto-enable immediately once overlay access is granted (either via app prompt or System Settings),
        // unless the user explicitly turned the floating display off.
        if ((pendingEnable && permission == OverlayPermissionStatus.GRANTED) || autoEnableOnGrant) {
            overlayPrefs.setPendingEnableAfterGrant(false)
            overlayPrefs.setUserExplicitlyDisabled(false)
            overlayPrefs.setOverlayEnabled(true)
            enableOverlayWithGrantedPermission(ctx, showFeedback = pendingEnable)
            return
        }

        val enabled = overlayPrefs.isOverlayEnabled()
        val fallback = enabled && permission != OverlayPermissionStatus.GRANTED
        // Update overlay permission snapshot immediately on caller thread for instant UI hiding
        HanMonitoringHolder.refreshOverlayState(
            context = ctx,
            isOverlayEnabled = enabled,
            isOverlayVisible = HanMonitoringHolder.overlayState.value.isOverlayVisible &&
                enabled && permission == OverlayPermissionStatus.GRANTED,
            isUsingNotificationFallback = fallback
        )

        if (enabled && permission == OverlayPermissionStatus.GRANTED) {
            if (BackgroundMonitoringManager.isForegroundServiceRunning) {
                runCatching { NetworkMonitoringService.refreshOverlay(ctx) }
                    .onFailure { Log.w("HanOverlay", "refreshOverlay failed", it) }
            } else {
                enableOverlayWithGrantedPermission(ctx, showFeedback = false)
            }
        } else if (BackgroundMonitoringManager.isForegroundServiceRunning) {
            runCatching { NetworkMonitoringService.refreshOverlay(ctx) }
                .onFailure { Log.w("HanOverlay", "refreshOverlay failed", it) }
        }
    }

    private fun enableOverlayWithGrantedPermission(ctx: Application, showFeedback: Boolean) {
        // Trigger foreground service start on the caller/main thread while the app is visible.
        val serviceStarted = runCatching {
            NetworkMonitoringService.startOverlay(ctx)
            true
        }.onFailure {
            Log.w("HanOverlay", "Failed to start overlay foreground service", it)
        }.getOrDefault(false)

        HanMonitoringHolder.refreshOverlayState(
            context = ctx,
            isOverlayEnabled = true,
            isOverlayVisible = HanMonitoringHolder.overlayState.value.isOverlayVisible,
            isUsingNotificationFallback = false
        )

        viewModelScope.launch(Dispatchers.IO) {
            repository.setBackgroundMonitoringEnabled(true)
            phase1Engine.configureSampling(
                foregroundIntervalSec = settings.value.foregroundTrafficIntervalSec,
                backgroundIntervalSec = settings.value.backgroundTrafficIntervalSec,
                backgroundEnabled = true
            )
            phase1Engine.start()
            if (!serviceStarted) {
                withContext(Dispatchers.Main.immediate) {
                    runCatching { NetworkMonitoringService.startOverlay(ctx) }
                        .onFailure { Log.w("HanOverlay", "Retry starting overlay service failed", it) }
                }
            }
            if (showFeedback) {
                feedbackManager.showSuccess("Overlay Enabled")
            }
        }
    }

    fun setFloatingOverlayEnabled(enabled: Boolean) {
        val ctx = getApplication<Application>()
        overlayRecheckJob?.cancel()
        if (enabled) {
            overlayPrefs.setUserExplicitlyDisabled(false)
            val permission = OverlayStateResolver.checkPermission(ctx)
            if (permission == OverlayPermissionStatus.GRANTED) {
                overlayPrefs.setPendingEnableAfterGrant(false)
                overlayPrefs.setOverlayEnabled(true)
                enableOverlayWithGrantedPermission(ctx, showFeedback = true)
            } else {
                // Keep overlay_enabled false until permission is actually granted so the switch never sticks ON.
                overlayPrefs.setOverlayEnabled(false)
                HanMonitoringHolder.refreshOverlayState(
                    context = ctx,
                    isOverlayEnabled = false,
                    isOverlayVisible = false,
                    isUsingNotificationFallback = false
                )
                feedbackManager.showWarning("Overlay Permission Required")
            }
        } else {
            overlayPrefs.setPendingEnableAfterGrant(false)
            overlayPrefs.setUserExplicitlyDisabled(true)
            overlayPrefs.setOverlayEnabled(false)
            runCatching { NetworkMonitoringService.stopOverlay(ctx) }
                .onFailure { Log.w("HanOverlay", "stopOverlay failed", it) }
            HanMonitoringHolder.refreshOverlayState(
                context = ctx,
                isOverlayEnabled = false,
                isOverlayVisible = false,
                isUsingNotificationFallback = false
            )
            feedbackManager.showInfo("Overlay Hidden")
        }
    }

    fun openOverlayPermissionSettings() {
        markOverlayEnablePending()
        val opened = OverlayStateResolver.openOverlayPermissionSettings(getApplication())
        if (!opened) {
            feedbackManager.showError("Unable to open Settings")
        }
    }

    fun stopFloatingOverlayAndMonitoring() {
        overlayRecheckJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            overlayPrefs.setPendingEnableAfterGrant(false)
            overlayPrefs.setUserExplicitlyDisabled(true)
            overlayPrefs.setOverlayEnabled(false)
            repository.setBackgroundMonitoringEnabled(false)
            liveController.stop()
            phase1Engine.stop()
            runCatching { NetworkMonitoringService.stop(ctx) }
                .onFailure { Log.w("HanOverlay", "Failed to stop monitoring service", it) }
            HanMonitoringHolder.refreshOverlayState(
                context = ctx,
                isOverlayEnabled = false,
                isOverlayVisible = false,
                isUsingNotificationFallback = false
            )
            feedbackManager.showInfo("Overlay & monitoring stopped")
        }
    }

    fun onAppVisibilityChanged(inForeground: Boolean) {
        isAppVisible = inForeground
        viewModelScope.launch(Dispatchers.IO) {
            phase1Engine.onAppVisibilityChanged(inForeground)
            if (BackgroundMonitoringManager.isForegroundServiceRunning) {
                runCatching { NetworkMonitoringService.refreshOverlay(getApplication()) }
                    .onFailure { Log.w("HanOverlay", "refreshOverlay on visibility change failed", it) }
            }
        }
    }

    fun setBackgroundMonitoringEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setBackgroundMonitoringEnabled(enabled)
            phase1Engine.configureSampling(
                foregroundIntervalSec = settings.value.foregroundTrafficIntervalSec,
                backgroundIntervalSec = settings.value.backgroundTrafficIntervalSec,
                backgroundEnabled = enabled
            )
            if (enabled) {
                runCatching { NetworkMonitoringService.start(getApplication()) }
                feedbackManager.showSuccess("Background enabled")
            } else {
                runCatching { NetworkMonitoringService.stop(getApplication()) }
                feedbackManager.showInfo("Background disabled")
            }
        }
    }

    fun setForegroundTrafficIntervalSec(seconds: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setForegroundTrafficIntervalSec(seconds)
            feedbackManager.showInfo("Preference updated")
        }
    }

    fun setBackgroundTrafficIntervalSec(seconds: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setBackgroundTrafficIntervalSec(seconds)
            feedbackManager.showInfo("Preference updated")
        }
    }

    fun setNetworkAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setNetworkAlertsEnabled(enabled)
            feedbackManager.showInfo("Preference updated")
        }
    }

    fun refreshTelemetryNow(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastManualRefreshMillis < 500L) return
        lastManualRefreshMillis = now
        viewModelScope.launch(Dispatchers.IO) {
            liveController.refreshNow()
            phase1Engine.refreshConnectionOnce()
            runCatching { HanWidgetUpdater.updateAllWidgets(getApplication(), measureFreshDelta = force) }
            if (force) {
                val alert = NetworkStatusNotificationTracker.evaluateGeneralRefresh(snapshot.value)
                feedbackManager.show(alert.message, alert.type)
            }
        }
    }

    fun refreshWifiAnalyzer() {
        viewModelScope.launch(Dispatchers.IO) {
            liveController.refreshNow()
            val alert = NetworkStatusNotificationTracker.evaluateWifiRefresh(snapshot.value)
            feedbackManager.show(alert.message, alert.type)
        }
    }

    fun refreshMobileSignal() {
        viewModelScope.launch(Dispatchers.IO) {
            liveController.refreshNow()
            val alert = NetworkStatusNotificationTracker.evaluateMobileRefresh(snapshot.value)
            feedbackManager.show(alert.message, alert.type)
        }
    }

    fun updateMonitoringConfig(config: MonitoringConfig) {
        val errors = config.validate()
        if (errors.isNotEmpty()) {
            feedbackManager.showWarning("Invalid settings")
            return
        }
        viewModelScope.launch {
            repository.updateMonitoringConfig(config)
            liveController.updateConfig(config)
            feedbackManager.showSuccess("Settings saved")
        }
    }

    fun acceptDataUseNoticeAndEnableActiveMonitoring() {
        val updated = settings.value.monitoringConfig.copy(
            dataUseNoticeAccepted = true,
            activeSpeedMonitoringEnabled = true
        )
        updateMonitoringConfig(updated)
    }

    // --- Safe Network Optimization Workflow ---

    fun runNetworkOptimization(
        triggeredAfterAirplaneGuide: Boolean = false,
        connectivityReturnDetected: Boolean = false,
        explicitBeforeSnapshot: NetworkSnapshot? = null
    ) {
        optimizationJob?.cancel()
        airplaneReconnectJob?.cancel()
        optimizationJob = viewModelScope.launch(Dispatchers.IO) {
            feedbackManager.showLoading("Optimizing network…")
            val beforeSnap = explicitBeforeSnapshot ?: repository.captureNetworkSnapshot()
            val resolvedReturn = connectivityReturnDetected && beforeSnap.isOnline
            _optimizationState.value = NetworkOptimizationState(
                phase = OptimizationPhase.RUNNING,
                beforeSnapshot = OptimizationSnapshotSummary.fromSnapshot(beforeSnap),
                airplaneGuideLaunched = triggeredAfterAirplaneGuide,
                connectivityReturnDetected = resolvedReturn
            )

            val resultState = repository.runSafeOptimization(
                beforeSnapshot = beforeSnap,
                refreshSnapshot = {
                    liveController.refreshNow()
                    repository.captureNetworkSnapshot()
                },
                resumeMonitoring = {
                    if (monitoringState.value == MonitoringState.PAUSED) {
                        liveController.resume()
                    } else if (monitoringState.value == MonitoringState.STOPPED || monitoringState.value == MonitoringState.FAILED) {
                        liveController.start(settings.value.monitoringConfig)
                    }
                },
                triggeredAfterAirplaneGuide = triggeredAfterAirplaneGuide,
                connectivityReturnDetected = resolvedReturn
            )

            val afterSnap = repository.captureNetworkSnapshot()
            val completedAt = resultState.completedAtMillis ?: System.currentTimeMillis()

            // Persist optimization event & fresh diagnostic in Room Database (never overwrites old rows)
            runCatching {
                repository.insertRoomNetworkEvent(
                    NetworkEventEntity(
                        timestamp = completedAt,
                        eventType = if (triggeredAfterAirplaneGuide) {
                            HanDiagnosticsRepository.EVENT_AIRPLANE_REFRESH
                        } else {
                            HanDiagnosticsRepository.EVENT_OPTIMIZATION
                        },
                        previousNetworkType = resultState.beforeSnapshot?.networkType,
                        currentNetworkType = resultState.afterSnapshot?.networkType,
                        description = resultState.summaryText
                    )
                )
                repository.insertRoomDiagnostic(
                    HanDiagnosticsRepository.createDiagnosticEntity(
                        snapshot = afterSnap,
                        diagnosticSummary = resultState.summaryText,
                        timestampMillis = completedAt
                    )
                )
            }

            _optimizationState.value = resultState.copy(savedToRoom = true)
            if (afterSnap.isValidated) {
                feedbackManager.showSuccess("Optimization completed")
            } else {
                feedbackManager.showWarning("Reconnect required")
            }
        }
    }

    /**
     * Guided Airplane Mode refresh workflow:
     * Never toggles Airplane Mode programmatically. Records current state, enters AWAITING_RECONNECT,
     * and watches Android ConnectivityManager callbacks to detect when connectivity returns so it can
     * automatically resume monitoring, refresh measurements, run fresh diagnostics, and persist to Room.
     */
    fun startGuidedAirplaneRefresh() {
        airplaneReconnectJob?.cancel()
        airplaneReconnectJob = viewModelScope.launch(Dispatchers.IO) {
            val beforeSnap = repository.captureNetworkSnapshot()
            _optimizationState.update { current ->
                current.copy(
                    phase = OptimizationPhase.AWAITING_RECONNECT,
                    beforeSnapshot = current.beforeSnapshot ?: OptimizationSnapshotSummary.fromSnapshot(beforeSnap),
                    airplaneGuideLaunched = true,
                    connectivityReturnDetected = false
                )
            }
            var sawDisconnect = !beforeSnap.isOnline
            repository.observeRadioAndNetworkEvents().collect {
                val nowSnap = repository.captureNetworkSnapshot()
                if (!nowSnap.isOnline) {
                    sawDisconnect = true
                } else if (sawDisconnect && nowSnap.isOnline) {
                    // Genuine connectivity return detected via ConnectivityManager callbacks!
                    runNetworkOptimization(
                        triggeredAfterAirplaneGuide = true,
                        connectivityReturnDetected = true,
                        explicitBeforeSnapshot = beforeSnap
                    )
                    airplaneReconnectJob?.cancel()
                }
            }
        }
    }

    fun recheckAfterManualOptimizationAction() {
        runNetworkOptimization(
            triggeredAfterAirplaneGuide = _optimizationState.value.airplaneGuideLaunched,
            connectivityReturnDetected = true,
            explicitBeforeSnapshot = null
        )
    }

    // --- Exact 8-Second Speed Test ---

    fun startSpeedTest(
        targetPlace: SignalPlace? = null,
        captureMode: CaptureMode = CaptureMode.COMPLETE_TEST
    ) {
        if (_speedTestState.value.phase.isActive || speedTestJob?.isActive == true) return
        val cfg = settings.value.monitoringConfig
        if (!cfg.runPingTests && !cfg.runDownloadTests && !cfg.runUploadTests) {
            feedbackManager.showWarning("Speed test unavailable")
            return
        }
        speedTestJob = viewModelScope.launch(Dispatchers.IO) {
            val initialSnap = repository.captureNetworkSnapshot()
            if (initialSnap.isAirplaneModeOn && !initialSnap.isOnline) {
                feedbackManager.showWarning("Airplane Mode is on")
                return@launch
            }
            if (!initialSnap.isOnline || initialSnap.transport == NetworkTransport.NONE) {
                feedbackManager.showError("No internet connection")
                return@launch
            }
            feedbackManager.showLoading("Test started")
            _speedTestState.value = SpeedTestUiState(
                phase = SpeedTestPhase.PREPARING,
                progress = 0.02f,
                phaseProgress = 0f,
                remainingSeconds = 8,
                statusMessage = "Testing…"
            )
            val pingHost = settings.value.defaultPingHost
            try {
                // Strictly hide intermediate Mbps readings during the test; only track phase & countdown
                val result = repository.runSpeedTest(
                    pingHost = pingHost,
                    runPing = cfg.runPingTests,
                    runDownload = cfg.runDownloadTests,
                    runUpload = cfg.runUploadTests,
                    maxDurationSeconds = 16L,
                    currentTransportProvider = { repository.captureNetworkSnapshot().transport }
                ) { phase, overallProgress, phaseProgress, remainingSeconds, endpointLabel ->
                    _speedTestState.update { current ->
                        current.copy(
                            phase = phase,
                            progress = overallProgress,
                            phaseProgress = phaseProgress,
                            remainingSeconds = remainingSeconds,
                            endpointLabel = endpointLabel,
                            statusMessage = phase.label,
                            errorMessage = null,
                            userError = null
                        )
                    }
                }

                result.onSuccess { summary ->
                    val snap = repository.captureNetworkSnapshot()
                    val now = System.currentTimeMillis()
                    val netTypeLabel = HanDiagnosticsRepository.normalizeNetworkType(snap.transport)

                    liveController.recordManualSpeedSuccess(summary, snap, now)
                    _speedTestState.value = SpeedTestUiState(
                        phase = SpeedTestPhase.COMPLETED,
                        progress = 1f,
                        phaseProgress = 1f,
                        remainingSeconds = 0,
                        downloadMbps = summary.downloadMbps,
                        uploadMbps = summary.uploadMbps,
                        downloadDurationSeconds = summary.downloadDurationSeconds,
                        uploadDurationSeconds = summary.uploadDurationSeconds,
                        pingMs = summary.pingMs,
                        jitterMs = summary.jitterMs,
                        packetLossPercent = summary.packetLossPercent,
                        networkTypeLabel = netTypeLabel,
                        endpointLabel = summary.endpointLabel,
                        statusMessage = "Completed • Final average speed recorded",
                        lastCompletedMillis = now,
                        autoSavedToRoom = true
                    )

                    // Automatically save completed speed test & full diagnostic record in Room (append-only)
                    val summaryLine = buildString {
                        append("Speed Test on $netTypeLabel: ")
                        append("Down ${summary.downloadMbps?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "Unavailable"}, ")
                        append("Up ${summary.uploadMbps?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "Unavailable"}")
                        summary.pingMs?.let { append(", Ping ${String.format(Locale.US, "%.1f ms", it)}") }
                    }
                    runCatching {
                        repository.insertRoomSpeedTest(
                            HanDiagnosticsRepository.createSpeedTestEntity(
                                snapshot = snap,
                                summary = summary,
                                status = "COMPLETED",
                                endpointLabel = summary.endpointLabel,
                                timestampMillis = now
                            )
                        )
                        repository.insertRoomDiagnostic(
                            HanDiagnosticsRepository.createDiagnosticEntity(
                                snapshot = snap,
                                speedSummary = summary,
                                diagnosticSummary = summaryLine,
                                timestampMillis = now
                            )
                        )
                    }

                    // Also append to local places measurement store so Places comparison stays in sync
                    val record = repository.buildMeasurementRecord(
                        place = targetPlace,
                        captureMode = captureMode,
                        snapshot = snap,
                        speedSummary = summary,
                        capturedAtMillis = now
                    )
                    repository.appendMeasurement(record)
                    if (targetPlace != null) {
                        runCatching { repository.updatePlaceFromMeasurement(targetPlace.id, record) }
                    }
                    runCatching { HanWidgetUpdater.updateAllWidgets(getApplication(), overrideStatusMessage = "Test completed") }
                    if (targetPlace != null) {
                        feedbackManager.showSuccess("Result saved")
                    } else {
                        val alert = NetworkStatusNotificationTracker.evaluateSpeedTestSuccess(summary)
                        feedbackManager.show(alert.message, alert.type)
                    }
                }.onFailure { err ->
                    val hanError = err.toHanError("speed test")
                    val userError = hanError.toUserVisibleError()
                    val snap = repository.captureNetworkSnapshot()
                    val now = System.currentTimeMillis()
                    liveController.recordManualSpeedFailure(userError.explanation, snap, now)
                    runCatching {
                        repository.insertRoomSpeedTest(
                            HanDiagnosticsRepository.createSpeedTestEntity(
                                snapshot = snap,
                                summary = null,
                                status = "FAILED: ${userError.title}",
                                endpointLabel = SpeedTestEngine.DEFAULT_ENDPOINT.label,
                                timestampMillis = now
                            )
                        )
                    }
                    _speedTestState.update {
                        it.copy(
                            phase = SpeedTestPhase.ERROR,
                            progress = 0f,
                            phaseProgress = 0f,
                            remainingSeconds = 0,
                            errorMessage = userError.explanation,
                            userError = userError,
                            autoSavedToRoom = false
                        )
                    }
                    val alert = NetworkStatusNotificationTracker.evaluateSpeedTestError(hanError, snap)
                    feedbackManager.show(alert.message, alert.type)
                }
            } catch (_: CancellationException) {
                _speedTestState.update {
                    it.copy(
                        phase = SpeedTestPhase.CANCELLED,
                        progress = 0f,
                        phaseProgress = 0f,
                        remainingSeconds = 0,
                        statusMessage = "Test interrupted",
                        errorMessage = null,
                        userError = null
                    )
                }
                feedbackManager.showWarning("Test interrupted")
            }
        }
    }

    fun cancelSpeedTest() {
        if (_speedTestState.value.phase.isActive) {
            speedTestJob?.cancel()
        }
    }

    // --- Live Snapshot, Places, & Diagnostic Persistence ---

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
            feedbackManager.showWarning("No signal data")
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
            if (targetPlace != null) {
                runCatching { repository.updatePlaceFromMeasurement(targetPlace.id, record) }
            }
            runCatching {
                repository.insertRoomDiagnostic(
                    HanDiagnosticsRepository.createDiagnosticEntity(
                        snapshot = currentLive.network,
                        diagnosticSummary = "Saved live observation (${targetPlace?.name ?: "Unassigned"})",
                        timestampMillis = currentLive.capturedAtMillis
                    )
                )
            }
            feedbackManager.showSuccess("Result saved")
        }
    }

    fun createPlaceAndCapture(
        name: String,
        building: String,
        floor: String,
        category: PlaceCategory,
        notes: String,
        captureMode: CaptureMode,
        latitude: Double? = null,
        longitude: Double? = null,
        locationLabel: String = "",
        signalRating: Int? = null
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
                    notes = notes.trim().takeIf { it.isNotEmpty() },
                    latitude = latitude,
                    longitude = longitude,
                    locationLabel = locationLabel.trim().takeIf { it.isNotEmpty() },
                    signalRating = signalRating
                )
            )
            when (captureMode) {
                CaptureMode.COMPLETE_TEST, CaptureMode.INTERNET_ONLY -> {
                    feedbackManager.showSuccess("Place saved to Room")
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
                    runCatching { repository.updatePlaceFromMeasurement(savedPlace.id, record) }
                    runCatching {
                        repository.insertRoomDiagnostic(
                            HanDiagnosticsRepository.createDiagnosticEntity(
                                snapshot = snap,
                                diagnosticSummary = "${captureMode.label} saved for ${savedPlace.name}"
                            )
                        )
                    }
                    feedbackManager.showSuccess("Place saved to Room")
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
        notes: String,
        latitude: Double? = existing.latitude,
        longitude: Double? = existing.longitude,
        locationLabel: String = existing.locationLabel.orEmpty(),
        signalRating: Int? = existing.signalRating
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
                    notes = notes.trim().takeIf { it.isNotEmpty() },
                    latitude = latitude,
                    longitude = longitude,
                    locationLabel = locationLabel.trim().takeIf { it.isNotEmpty() },
                    signalRating = signalRating
                )
            )
            feedbackManager.showSuccess("Place updated")
        }
    }

    fun updatePlaceRating(place: SignalPlace, rating: Int?) {
        viewModelScope.launch {
            repository.updatePlaceRating(place.id, rating)
            val label = SavedSignalPlaceRepository.ratingToQualityLabel(rating)
            feedbackManager.showSuccess(
                if (rating != null) "Rated $rating/5 ($label)" else "Rating cleared"
            )
        }
    }

    fun selectRatingFilter(filter: SignalRatingFilter) {
        _selectedRatingFilter.value = filter
    }

    fun retestPlace(place: SignalPlace, captureMode: CaptureMode) {
        when (captureMode) {
            CaptureMode.COMPLETE_TEST, CaptureMode.INTERNET_ONLY -> {
                startSpeedTest(targetPlace = place, captureMode = captureMode)
            }
            CaptureMode.LIVE_SNAPSHOT, CaptureMode.WIFI_ONLY, CaptureMode.CELLULAR_ONLY -> {
                viewModelScope.launch(Dispatchers.IO) {
                    liveController.refreshNow()
                    val snap = snapshot.value
                    val record = repository.buildMeasurementRecord(
                        place = place,
                        captureMode = captureMode,
                        snapshot = snap
                    )
                    repository.appendMeasurement(record)
                    runCatching { repository.updatePlaceFromMeasurement(place.id, record) }
                    runCatching {
                        repository.insertRoomDiagnostic(
                            HanDiagnosticsRepository.createDiagnosticEntity(
                                snapshot = snap,
                                diagnosticSummary = "Retest (${captureMode.label}) for ${place.name}"
                            )
                        )
                    }
                    feedbackManager.showSuccess("Record saved")
                }
            }
        }
    }

    fun saveUnassignedSnapshot(captureMode: CaptureMode) {
        viewModelScope.launch(Dispatchers.IO) {
            liveController.refreshNow()
            val snap = snapshot.value
            val record = repository.buildMeasurementRecord(
                place = null,
                captureMode = captureMode,
                snapshot = snap,
                explicitStability = _diagnosticsSuite.value.stability
            )
            repository.appendMeasurement(record)
            runCatching {
                repository.insertRoomDiagnostic(
                    HanDiagnosticsRepository.createDiagnosticEntity(
                        snapshot = snap,
                        diagnosticSummary = "${captureMode.label} snapshot saved locally"
                    )
                )
            }
            feedbackManager.showSuccess("Record saved")
        }
    }

    fun deletePlace(place: SignalPlace, deleteMeasurements: Boolean) {
        viewModelScope.launch {
            repository.deletePlace(place.id, deleteMeasurements)
            _selectedCompareIds.update { it - place.id }
            feedbackManager.showInfo("Place deleted")
        }
    }

    fun deleteRoomDiagnostic(id: Long) {
        viewModelScope.launch {
            repository.deleteRoomDiagnostic(id)
            feedbackManager.showInfo("Record deleted")
        }
    }

    fun deleteRoomSpeedTest(id: Long) {
        viewModelScope.launch {
            repository.deleteRoomSpeedTest(id)
            feedbackManager.showInfo("Record deleted")
        }
    }

    fun deleteRoomNetworkEvent(id: Long) {
        viewModelScope.launch {
            repository.deleteRoomNetworkEvent(id)
            feedbackManager.showInfo("Record deleted")
        }
    }

    fun deleteAllRoomHistory() {
        viewModelScope.launch {
            repository.deleteAllRoomHistory()
            feedbackManager.showInfo("History cleared")
        }
    }

    fun deleteAllPlaces(deleteMeasurements: Boolean) {
        viewModelScope.launch {
            repository.deleteAllPlaces(deleteMeasurements)
            _selectedCompareIds.value = emptySet()
            feedbackManager.showInfo("Places cleared")
        }
    }

    fun deleteAllMeasurements() {
        viewModelScope.launch {
            repository.deleteAllMeasurements()
            feedbackManager.showInfo("History cleared")
        }
    }

    fun deleteAllLocalData() {
        viewModelScope.launch {
            repository.deleteAllLocalData()
            _selectedCompareIds.value = emptySet()
            _speedTestState.value = SpeedTestUiState()
            _optimizationState.value = NetworkOptimizationState()
            liveController.clearLivePoints()
            feedbackManager.showInfo("History cleared")
        }
    }

    fun runDiagnosticsSuite() {
        if (_diagnosticsSuite.value.isRunning) return
        diagnosticsJob?.cancel()
        diagnosticsJob = viewModelScope.launch(Dispatchers.IO) {
            feedbackManager.showLoading("Running diagnostics…")
            _diagnosticsSuite.update { it.copy(isRunning = true) }
            liveController.refreshNow()
            val snap = snapshot.value
            val result = repository.runDiagnosticsSuite(
                snapshot = snap,
                pingHost = settings.value.defaultPingHost
            )
            _diagnosticsSuite.value = result
            val now = System.currentTimeMillis()
            liveController.recordDiagnosticsCompleted(now)

            // Persist diagnostic suite summary in Room Database
            val passCount = result.checks.count { it.status == DiagnosticCheckStatus.PASS }
            val warnCount = result.checks.count { it.status == DiagnosticCheckStatus.WARNING }
            val failCount = result.checks.count { it.status == DiagnosticCheckStatus.FAIL }
            val summaryText = "Diagnostic suite: $passCount passed, $warnCount warning(s), $failCount failed (Stability: ${result.stability.label})."
            runCatching {
                repository.insertRoomDiagnostic(
                    HanDiagnosticsRepository.createDiagnosticEntity(
                        snapshot = snap,
                        diagnosticSummary = summaryText,
                        timestampMillis = now
                    )
                )
                repository.insertRoomNetworkEvent(
                    NetworkEventEntity(
                        timestamp = now,
                        eventType = HanDiagnosticsRepository.EVENT_DIAGNOSTIC_RUN,
                        previousNetworkType = null,
                        currentNetworkType = HanDiagnosticsRepository.normalizeNetworkType(snap.transport),
                        description = summaryText
                    )
                )
            }
            if (failCount > 0 || warnCount > 0) {
                feedbackManager.showWarning("Issue detected")
            } else {
                feedbackManager.showSuccess("No issues found")
            }
        }
    }

    fun runPingDiagnostics(host: String) {
        val target = host.trim().ifBlank { settings.value.defaultPingHost }
        viewModelScope.launch(Dispatchers.IO) {
            feedbackManager.showLoading("Running diagnostics…")
            _pingState.value = PingDiagnosticsState(host = target, isRunning = true)
            val finalState = repository.runPing(target) { _, samplesSoFar ->
                _pingState.update { it.copy(samples = samplesSoFar) }
            }
            _pingState.value = finalState
            if (finalState.errorMessage == null && finalState.samples.any { it.rttMs != null }) {
                feedbackManager.showSuccess("Diagnostics completed")
            } else {
                feedbackManager.showWarning("Issue detected")
            }
        }
    }

    fun runDnsDiagnostics(hostname: String) {
        val target = hostname.trim().ifBlank { "dns.google" }
        viewModelScope.launch(Dispatchers.IO) {
            feedbackManager.showLoading("Running diagnostics…")
            _dnsState.value = DnsDiagnosticsState(hostname = target, isRunning = true)
            val result = repository.runDnsLookup(target)
            _dnsState.value = result
            if (result.resolvedAddresses.isNotEmpty()) {
                feedbackManager.showSuccess("Diagnostics completed")
            } else {
                feedbackManager.showWarning("Issue detected")
            }
        }
    }

    // Filters & comparison
    fun updatePlaceSearch(query: String) { _placeSearchQuery.value = query }
    fun selectCategory(category: PlaceCategory?) { _selectedCategory.value = category }
    fun selectCompareTransport(transport: NetworkTransport?) { _compareTransportFilter.value = transport }
    fun selectCompareDateRange(range: DateRangeFilter) { _compareDateRange.value = range }

    fun updateHistorySearch(query: String) { _historySearchQuery.value = query }
    fun selectHistoryDateRange(range: DateRangeFilter) { _historyDateRange.value = range }
    fun setCustomHistoryDateRange(startMillis: Long?, endMillis: Long?) {
        _customDateStartMillis.value = startMillis
        _customDateEndMillis.value = endMillis
        _historyDateRange.value = DateRangeFilter.CUSTOM
    }
    fun selectHistoryCategory(category: HistoryCategoryFilter) { _historyCategoryFilter.value = category }

    fun toggleCompareSelection(placeId: String) {
        var reachedLimit = false
        var readyForCompare = false
        _selectedCompareIds.update { current ->
            if (placeId in current) {
                current - placeId
            } else if (current.size < 8) {
                val updated = current + placeId
                if (updated.size >= 2) readyForCompare = true
                updated
            } else {
                reachedLimit = true
                current
            }
        }
        if (reachedLimit) {
            feedbackManager.showWarning("Max 8 places")
        } else if (readyForCompare) {
            feedbackManager.showInfo("Comparison ready")
        }
    }

    // Offline Export / Import
    private fun applyExportRedaction(raw: String): String =
        if (retentionRepo.getSettings().redactIdentifiersOnExport) {
            SecurityInputValidator.redactSensitiveText(raw)
        } else {
            raw
        }

    suspend fun buildRoomJsonExport(): String = applyExportRedaction(repository.buildRoomJsonExport())
    suspend fun buildRoomCsvExport(): String = applyExportRedaction(repository.buildRoomCsvExport())
    suspend fun buildJsonExport(): String = applyExportRedaction(repository.buildJsonExport())
    fun buildCsvExport(): String = applyExportRedaction(repository.buildCsvExport())
    suspend fun buildPlaceJsonExport(placeId: String): String = applyExportRedaction(repository.buildPlaceJsonExport(placeId))
    fun buildPlaceCsvExport(placeId: String): String = applyExportRedaction(repository.buildPlaceCsvExport(placeId))

    fun importJsonString(rawJson: String, replaceExisting: Boolean) {
        viewModelScope.launch {
            val res = repository.importJson(rawJson, replaceExisting)
            res.onSuccess {
                feedbackManager.showSuccess("Import completed")
            }.onFailure {
                feedbackManager.showError("Invalid file")
            }
        }
    }

    // Settings
    fun toggleQuickTheme(isCurrentlyDark: Boolean) {
        viewModelScope.launch {
            repository.setThemeMode(if (isCurrentlyDark) ThemeMode.LIGHT else ThemeMode.DARK)
            feedbackManager.showInfo("Theme updated")
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            repository.setThemeMode(mode)
            feedbackManager.showInfo("Theme updated")
        }
    }

    fun setRefreshIntervalSec(seconds: Int) {
        viewModelScope.launch {
            repository.setRefreshIntervalSec(seconds)
            if (seconds >= MonitoringConfig.MIN_PASSIVE_INTERVAL_SEC) {
                val updated = settings.value.monitoringConfig.copy(passiveSignalIntervalSeconds = seconds.toLong())
                repository.updateMonitoringConfig(updated)
                liveController.updateConfig(updated)
            }
            feedbackManager.showInfo("Preference updated")
        }
    }

    fun setSpeedUnit(unit: SpeedUnit) {
        viewModelScope.launch {
            repository.setSpeedUnit(unit)
            feedbackManager.showInfo("Preference updated")
        }
    }

    fun setShowUnavailableMetrics(show: Boolean) {
        viewModelScope.launch {
            repository.setShowUnavailableMetrics(show)
            feedbackManager.showInfo("Preference updated")
        }
    }

    fun setConfirmBeforeDelete(confirm: Boolean) {
        viewModelScope.launch {
            repository.setConfirmBeforeDelete(confirm)
            feedbackManager.showInfo("Preference updated")
        }
    }

    fun setAllowOptionalGpsCapture(allow: Boolean) {
        viewModelScope.launch {
            repository.setAllowOptionalGpsCapture(allow)
            feedbackManager.showInfo("Preference updated")
        }
    }

    fun setDefaultPingHost(host: String) {
        val validated = SecurityInputValidator.validateHostOrIp(host)
        if (validated == null) {
            feedbackManager.showWarning("Enter a valid hostname or IP")
            return
        }
        viewModelScope.launch {
            repository.setDefaultPingHost(validated)
            feedbackManager.showSuccess("Settings saved")
        }
    }

    fun dismissOnboarding() { viewModelScope.launch { repository.dismissOnboarding() } }

    fun resetSettings() {
        viewModelScope.launch {
            repository.resetSettings()
            liveController.updateConfig(MonitoringConfig())
            feedbackManager.showInfo("Settings reset")
        }
    }

    fun dismissRecoveryWarning() = repository.dismissRecoveryWarning()

    // Phase 5 Smart Signal Mapping & Location Intelligence Actions
    fun saveHierarchicalLocation(
        editingId: Long?,
        name: String,
        parentLocationId: Long?,
        category: LocationNodeCategory,
        description: String?,
        buildingName: String?,
        floorName: String?,
        roomName: String?,
        latitude: Double?,
        longitude: Double?
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                mappingRepository.saveLocation(
                    editingId = editingId,
                    name = name,
                    parentLocationId = parentLocationId,
                    category = category,
                    description = description,
                    buildingName = buildingName,
                    floorName = floorName,
                    roomName = roomName,
                    latitude = latitude,
                    longitude = longitude
                )
            }.onSuccess {
                feedbackManager.showSuccess(if (editingId == null) "Location saved" else "Location updated")
            }.onFailure {
                feedbackManager.showError("Could not save location")
            }
        }
    }

    fun deleteHierarchicalLocation(locationId: Long, deleteMeasurements: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                mappingRepository.deleteLocation(locationId, deleteMeasurements)
            }.onSuccess {
                feedbackManager.showInfo(
                    if (deleteMeasurements) "Location deleted" else "Location deleted; history kept"
                )
            }.onFailure {
                feedbackManager.showError("Could not delete location")
            }
        }
    }

    fun measureAtHierarchicalLocation(locationId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            _phase5Controls.update { it.copy(isRecordingMeasurement = true) }
            try {
                val fresh = repository.captureNetworkSnapshot()
                val loc = phase5State.value.savedLocations.firstOrNull { it.id == locationId }
                // Only attach latency/jitter/loss from a very recent Phase 3 report (<= 2 min)
                val recentReport = phase3State.value.healthReport?.takeIf {
                    (System.currentTimeMillis() - it.timestampMillis) <= 120_000L
                }
                mappingRepository.recordMeasurement(
                    locationId = locationId,
                    snapshot = fresh,
                    downloadMbps = null,
                    uploadMbps = null,
                    latencyMs = recentReport?.latencyResult?.avgMs,
                    jitterMs = recentReport?.jitterResult?.averageJitterMs,
                    probeFailureRate = recentReport?.probeReliabilityResult?.failureRatePercent,
                    measurementMethod = if (recentReport != null) "Live + Recent Diagnostics" else "Live Snapshot",
                    latitude = loc?.latitude,
                    longitude = loc?.longitude
                )
                feedbackManager.showSuccess("Measurement saved")
            } catch (_: Exception) {
                feedbackManager.showError("Measurement failed")
            } finally {
                _phase5Controls.update { it.copy(isRecordingMeasurement = false) }
            }
        }
    }

    fun deleteLocationMeasurementRecord(recordId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { mappingRepository.deleteMeasurementRecord(recordId) }
                .onSuccess { feedbackManager.showInfo("Record deleted") }
        }
    }

    fun createFloorPlan(name: String, floorName: String, buildingLocationId: Long?, imageUri: Uri?) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                mappingRepository.createFloorPlan(name, floorName, buildingLocationId, imageUri)
            }.onSuccess { newId ->
                _phase5Controls.update { it.copy(selectedFloorPlanId = newId) }
                feedbackManager.showSuccess("Floor plan saved")
            }.onFailure {
                feedbackManager.showError("Could not save floor plan")
            }
        }
    }

    fun renameFloorPlan(plan: FloorPlanEntity, newName: String, newFloorName: String, buildingId: Long?) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                mappingRepository.renameFloorPlan(plan, newName, newFloorName, buildingId)
            }.onSuccess {
                feedbackManager.showSuccess("Floor plan updated")
            }
        }
    }

    fun replaceFloorPlanImage(plan: FloorPlanEntity, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = mappingRepository.replaceFloorPlanImage(plan, uri)
            if (ok) feedbackManager.showSuccess("Image updated")
            else feedbackManager.showError("Could not import image")
        }
    }

    fun deleteFloorPlan(plan: FloorPlanEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { mappingRepository.deleteFloorPlan(plan) }
                .onSuccess { feedbackManager.showInfo("Floor plan deleted") }
        }
    }

    fun selectFloorPlan(floorPlanId: Long) {
        _phase5Controls.update { it.copy(selectedFloorPlanId = floorPlanId) }
    }

    fun addFloorPlanMarker(floorPlanId: Long, locationId: Long?, label: String, nx: Float, ny: Float) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                mappingRepository.addMeasurementPoint(floorPlanId, locationId, label, nx, ny)
            }.onSuccess {
                feedbackManager.showSuccess("Marker added")
            }
        }
    }

    fun moveFloorPlanMarker(point: MeasurementPointEntity, nx: Float, ny: Float) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { mappingRepository.moveMeasurementPoint(point, nx, ny) }
                .onSuccess { feedbackManager.showInfo("Marker moved") }
        }
    }

    fun deleteFloorPlanMarker(pointId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { mappingRepository.deleteMeasurementPoint(pointId) }
                .onSuccess { feedbackManager.showInfo("Marker deleted") }
        }
    }

    fun setHeatmapMetric(metric: HeatmapMetric) {
        _phase5Controls.update { it.copy(selectedMetric = metric) }
    }

    fun setHeatmapTransport(transport: HeatmapTransportFilter) {
        _phase5Controls.update { it.copy(selectedTransport = transport) }
    }

    fun setShowEstimatedInterpolation(enabled: Boolean) {
        _phase5Controls.update { it.copy(showEstimatedInterpolation = enabled) }
    }

    // Phase 6 Smart Network Optimization & Guided Troubleshooting Actions
    fun refreshPhase6Optimization() {
        viewModelScope.launch(Dispatchers.IO) {
            _phase6State.update { it.copy(isAnalyzing = true) }
            try {
                val now = System.currentTimeMillis()
                val fresh = repository.captureNetworkSnapshot()
                val dnsSince = hanDatabase.dnsDiagnosticDao().getSince(now - 24L * 60L * 60L * 1000L)
                val locSummaries = LocationIntelligenceEngine.summarizeAll(
                    phase5State.value.savedLocations,
                    phase5State.value.locationMeasurements
                )
                val bestHint = locSummaries
                    .filter { it.avgWifiRssi != null && it.wifiCount >= 1 }
                    .maxByOrNull { it.avgWifiRssi ?: Double.NEGATIVE_INFINITY }
                    ?.breadcrumb

                val problems = NetworkProblemDetector.detectProblems(
                    snapshot = fresh,
                    recentSignalMeasurements = recentSignalMeasurements.value,
                    recentDiagnostics = diagnosticSessions.value,
                    recentDnsRecords = dnsSince,
                    recentEvents = roomNetworkEvents.value,
                    recentSpeedTests = roomSpeedTests.value,
                    locationSummaries = locSummaries,
                    nowMillis = now
                )
                val dismissed = _phase6State.value.dismissedRecommendationIds
                val recs = OptimizationRecommendationEngine.generate(
                    problems = problems,
                    dismissedIds = dismissed,
                    bestSavedLocationHint = bestHint
                )
                val netLabel = OptimizationBaselineCollector.transportLabel(fresh)
                val qualityLabel = when {
                    !fresh.isOnline -> "Offline"
                    !fresh.isValidated -> "Connected (No Internet)"
                    problems.any { it.severity == OptimizationPriority.CRITICAL } -> "Critical Issues"
                    problems.any { it.severity == OptimizationPriority.HIGH } -> "Needs Attention"
                    problems.isNotEmpty() -> "Minor Issues"
                    else -> "Healthy"
                }

                _phase6State.update {
                    it.copy(
                        currentNetworkLabel = if (fresh.primaryNetworkName.isNotBlank()) "$netLabel • ${fresh.primaryNetworkName}" else netLabel,
                        currentQualityLabel = qualityLabel,
                        isOnline = fresh.isOnline,
                        isValidated = fresh.isValidated,
                        lastAnalyzedAtMillis = now,
                        detectedProblems = problems,
                        recommendations = recs,
                        bestSavedLocationHint = bestHint,
                        isAnalyzing = false
                    )
                }
            } catch (_: Exception) {
                _phase6State.update { it.copy(isAnalyzing = false) }
            }
        }
    }

    fun startGuidedWorkflowFromRecommendation(rec: SmartOptimizationRecommendation) {
        val problem = _phase6State.value.detectedProblems.firstOrNull { it.problemKey == rec.problemKey }
            ?: DetectedNetworkProblem(
                problemKey = rec.problemKey,
                type = rec.problemType,
                title = rec.problemTitle,
                severity = rec.priority,
                affectedMetric = rec.problemType.label,
                observedEvidence = rec.evidence,
                possibleCauses = listOf(rec.possibleCause),
                sampleCount = 1,
                detectedAtMillis = System.currentTimeMillis()
            )
        startGuidedWorkflowInternal(problem, rec.id, rec.workflowType)
    }

    fun startGeneralGuidedWorkflow() {
        val synthetic = DetectedNetworkProblem(
            problemKey = "general_check",
            type = ProblemType.HIGH_LATENCY,
            title = "General Network Check",
            severity = OptimizationPriority.INFORMATIONAL,
            affectedMetric = "Overall Connection",
            observedEvidence = "User-initiated guided optimization check.",
            possibleCauses = listOf("Checking baseline signal, congestion, and response stability."),
            sampleCount = 1,
            detectedAtMillis = System.currentTimeMillis()
        )
        startGuidedWorkflowInternal(synthetic, null, TroubleshootingWorkflowType.GENERAL_OPTIMIZATION)
    }

    private fun startGuidedWorkflowInternal(
        problem: DetectedNetworkProblem,
        recId: String?,
        workflowType: TroubleshootingWorkflowType
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val fresh = repository.captureNetworkSnapshot()
            val baseline = OptimizationBaselineCollector.captureFromSnapshot(
                snapshot = fresh,
                recentDiagnostic = diagnosticSessions.value.firstOrNull(),
                recentSpeedTest = roomSpeedTests.value.firstOrNull(),
                healthReport = phase3State.value.healthReport
            )
            val sessionId = optimizationHistoryRepo.startSession(
                problem = problem,
                recommendationId = recId,
                workflowType = workflowType,
                baseline = baseline
            )
            val wf = TroubleshootingWorkflowEngine.startWorkflow(
                sessionId = sessionId,
                problem = problem,
                workflowType = workflowType,
                baseline = baseline,
                bestLocationHint = _phase6State.value.bestSavedLocationHint
            )
            _phase6State.update { it.copy(activeWorkflow = wf) }
            feedbackManager.showInfo("Optimization started")
        }
    }

    fun resumeOptimizationSession(session: OptimizationSessionEntity) {
        val wf = TroubleshootingWorkflowEngine.resumeWorkflow(
            sessionId = session.id,
            problemKey = session.problemKey,
            problemType = ProblemType.fromKey(session.problemType),
            problemTitle = session.problemTitle,
            workflowType = TroubleshootingWorkflowType.fromKey(session.workflowType),
            savedStepIndex = session.currentStepIndex,
            bestLocationHint = _phase6State.value.bestSavedLocationHint
        )
        _phase6State.update { it.copy(activeWorkflow = wf) }
        feedbackManager.showInfo("Workflow resumed")
    }

    fun executeCurrentWorkflowStep() {
        val wf = _phase6State.value.activeWorkflow ?: return
        val step = wf.currentStep ?: return
        viewModelScope.launch(Dispatchers.IO) {
            when (step.kind) {
                WorkflowStepKind.AUTO_CHECK -> {
                    _phase6State.update { it.copy(activeWorkflow = wf.copy(isRunningCheck = true)) }
                    val fresh = repository.captureNetworkSnapshot()
                    val captured = OptimizationBaselineCollector.captureFromSnapshot(
                        snapshot = fresh,
                        recentDiagnostic = diagnosticSessions.value.firstOrNull(),
                        recentSpeedTest = roomSpeedTests.value.firstOrNull(),
                        healthReport = phase3State.value.healthReport
                    )
                    val note = OptimizationBaselineCollector.summarizeBaseline(captured)
                    val updated = TroubleshootingWorkflowEngine.advanceAfterComplete(
                        state = wf,
                        stepIndex = step.index,
                        note = note,
                        updatedBaseline = wf.baseline ?: captured
                    )
                    optimizationHistoryRepo.recordStepAction(
                        sessionId = wf.sessionId,
                        stepIndex = step.index,
                        actionType = step.kind.name,
                        actionDescription = step.title,
                        isUserAction = false,
                        status = "COMPLETED"
                    )
                    optimizationHistoryRepo.updateProgress(wf.sessionId, updated.currentStepIndex, updated.baseline)
                    _phase6State.update { it.copy(activeWorkflow = updated) }
                    feedbackManager.showSuccess("Diagnostics completed")
                }

                WorkflowStepKind.SETTINGS_INTENT -> {
                    val action = step.safeAction ?: SafeActionType.OPEN_WIFI_SETTINGS
                    val res = SafeNetworkActionManager.launch(getApplication(), action)
                    val statusStr = res.outcome.storageKey
                    val updated = TroubleshootingWorkflowEngine.advanceAfterComplete(
                        state = wf,
                        stepIndex = step.index,
                        note = res.message
                    )
                    optimizationHistoryRepo.recordStepAction(
                        sessionId = wf.sessionId,
                        stepIndex = step.index,
                        actionType = action.storageKey,
                        actionDescription = step.title,
                        isUserAction = true,
                        status = statusStr,
                        failureReason = if (res.outcome == SafeActionLaunchOutcome.UNAVAILABLE) res.message else null
                    )
                    optimizationHistoryRepo.updateProgress(wf.sessionId, updated.currentStepIndex)
                    _phase6State.update { it.copy(activeWorkflow = updated) }
                    if (res.outcome == SafeActionLaunchOutcome.UNAVAILABLE) {
                        feedbackManager.showWarning("Action unavailable")
                    } else {
                        feedbackManager.showInfo("Settings opened")
                    }
                }

                WorkflowStepKind.USER_ACTION -> {
                    val updated = TroubleshootingWorkflowEngine.advanceAfterComplete(
                        state = wf,
                        stepIndex = step.index,
                        note = "Confirmed manually"
                    )
                    optimizationHistoryRepo.recordStepAction(
                        sessionId = wf.sessionId,
                        stepIndex = step.index,
                        actionType = step.kind.name,
                        actionDescription = step.title,
                        isUserAction = true,
                        status = "COMPLETED"
                    )
                    optimizationHistoryRepo.updateProgress(wf.sessionId, updated.currentStepIndex)
                    _phase6State.update { it.copy(activeWorkflow = updated) }
                    feedbackManager.showInfo("Action completed")
                }

                WorkflowStepKind.COMPARE_RESULT -> {
                    _phase6State.update { it.copy(isVerifying = true, activeWorkflow = wf.copy(isRunningCheck = true)) }
                    val fresh = repository.captureNetworkSnapshot()
                    val after = OptimizationBaselineCollector.captureFromSnapshot(
                        snapshot = fresh,
                        recentDiagnostic = diagnosticSessions.value.firstOrNull(),
                        recentSpeedTest = roomSpeedTests.value.firstOrNull(),
                        healthReport = phase3State.value.healthReport
                    )
                    val baseline = wf.baseline ?: after
                    val comparison = OptimizationVerificationEngine.compare(baseline, after)
                    optimizationHistoryRepo.recordStepAction(
                        sessionId = wf.sessionId,
                        stepIndex = step.index,
                        actionType = step.kind.name,
                        actionDescription = step.title,
                        isUserAction = false,
                        status = "COMPLETED"
                    )
                    optimizationHistoryRepo.completeSession(wf.sessionId, comparison)
                    val updated = TroubleshootingWorkflowEngine.advanceAfterComplete(
                        state = wf,
                        stepIndex = step.index,
                        note = comparison.outcome.label,
                        comparison = comparison
                    )
                    _phase6State.update {
                        it.copy(
                            activeWorkflow = updated,
                            latestComparison = comparison,
                            isVerifying = false
                        )
                    }
                    when (comparison.outcome) {
                        OptimizationOutcome.IMPROVED -> feedbackManager.showSuccess("Performance improved")
                        OptimizationOutcome.NO_SIGNIFICANT_CHANGE -> feedbackManager.showInfo("No significant change")
                        else -> feedbackManager.showInfo("Comparison completed")
                    }
                    refreshPhase6Optimization()
                }
            }
        }
    }

    fun skipCurrentWorkflowStep() {
        val wf = _phase6State.value.activeWorkflow ?: return
        val step = wf.currentStep ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val updated = TroubleshootingWorkflowEngine.advanceAfterSkip(wf, step.index)
            optimizationHistoryRepo.recordStepAction(
                sessionId = wf.sessionId,
                stepIndex = step.index,
                actionType = step.kind.name,
                actionDescription = step.title,
                isUserAction = true,
                status = "SKIPPED"
            )
            optimizationHistoryRepo.updateProgress(wf.sessionId, updated.currentStepIndex)
            _phase6State.update { it.copy(activeWorkflow = updated) }
        }
    }

    fun cancelActiveWorkflow() {
        val wf = _phase6State.value.activeWorkflow ?: return
        viewModelScope.launch(Dispatchers.IO) {
            if (wf.latestComparison == null) {
                optimizationHistoryRepo.cancelSession(wf.sessionId)
                feedbackManager.showInfo("Optimization cancelled")
            }
            _phase6State.update { it.copy(activeWorkflow = null) }
        }
    }

    fun launchSafeSystemAction(action: SafeActionType) {
        val res = SafeNetworkActionManager.launch(getApplication(), action)
        when (res.outcome) {
            SafeActionLaunchOutcome.UNAVAILABLE -> feedbackManager.showWarning("Action unavailable")
            else -> feedbackManager.showInfo("Settings opened")
        }
    }

    fun dismissPhase6Recommendation(recId: String) {
        _phase6State.update { current ->
            val updatedDismissed = current.dismissedRecommendationIds + recId
            current.copy(
                dismissedRecommendationIds = updatedDismissed,
                recommendations = current.recommendations.filterNot { it.id == recId }
            )
        }
    }

    fun deleteOptimizationHistorySession(sessionId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            optimizationHistoryRepo.deleteSession(sessionId)
            feedbackManager.showInfo("Record deleted")
        }
    }

    fun clearOptimizationHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            optimizationHistoryRepo.clearAllHistory()
            feedbackManager.showInfo("History cleared")
        }
    }

    // ==================== Phase 7 Smart Alerts & Widget Preferences ====================

    fun runPhase7AlertCheckNow() {
        viewModelScope.launch(Dispatchers.IO) {
            NetworkNotificationManager.ensureChannels(getApplication())
            val emitted = BackgroundMonitoringManager.evaluateAndDispatchAlerts(getApplication())
            if (emitted.isEmpty()) {
                feedbackManager.showInfo("No new alerts")
            } else {
                feedbackManager.showInfo("${emitted.size} alert update(s)")
            }
        }
    }

    fun updatePhase7Rules(transform: (AlertRuleSettings) -> AlertRuleSettings) {
        alertRuleRepo.updateRules(transform)
        val updated = alertRuleRepo.getRules()
        BackgroundMonitoringManager.applySettings(getApplication(), updated)
    }

    fun updatePhase7WidgetPrefs(transform: (WidgetDisplayPreferences) -> WidgetDisplayPreferences) {
        alertRuleRepo.updateWidgetPrefs(transform)
        viewModelScope.launch(Dispatchers.IO) {
            HanWidgetUpdater.updateAllWidgets(getApplication(), measureFreshDelta = false)
            feedbackManager.showSuccess("Widgets updated")
        }
    }

    fun resolvePhase7Alert(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            notificationHistoryRepo.resolveAlertById(id)
            feedbackManager.showSuccess("Alert resolved")
        }
    }

    fun deletePhase7Alert(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            notificationHistoryRepo.deleteAlert(id)
            feedbackManager.showInfo("Alert deleted")
        }
    }

    fun clearPhase7AlertHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            notificationHistoryRepo.clearAll()
            feedbackManager.showInfo("Alert history cleared")
        }
    }

    fun selectPhase7HistoryCategory(category: AlertCategory?) {
        _phase7UiOverrides.update { it.copy(selectedCategory = category) }
    }

    fun togglePhase7ShowOnlyActive(onlyActive: Boolean) {
        _phase7UiOverrides.update { it.copy(showOnlyActive = onlyActive) }
    }

    fun refreshWidgetsNow() {
        viewModelScope.launch(Dispatchers.IO) {
            HanWidgetUpdater.updateAllWidgets(getApplication(), measureFreshDelta = true)
            feedbackManager.showSuccess("Widgets refreshed")
        }
    }

    fun onNotificationPermissionChanged(granted: Boolean) {
        _phase7UiOverrides.update { it.copy(hasPermission = granted) }
        _permissionSnapshot.value = HanPermissionManager.inspect(
            getApplication(),
            if (granted) _permanentlyDeniedKeys.value - HanPermissionManager.KEY_NOTIFICATIONS
            else _permanentlyDeniedKeys.value
        )
    }

    // ==================== Phase 8 Network Usage Analytics ====================

    fun selectUsagePeriod(period: UsagePeriod) {
        _phase8UiOverrides.update { it.copy(period = period) }
        refreshPhase8AppUsageIfPermitted()
    }

    fun selectUsageNetworkFilter(filter: UsageNetworkFilter) {
        _phase8UiOverrides.update { it.copy(networkFilter = filter) }
        refreshPhase8AppUsageIfPermitted()
    }

    fun selectUsageCustomDateRange(startMillis: Long, endMillis: Long) {
        _phase8UiOverrides.update {
            it.copy(
                period = UsagePeriod.CUSTOM,
                customStartMillis = startMillis,
                customEndMillis = endMillis
            )
        }
        refreshPhase8AppUsageIfPermitted()
    }

    fun syncPhase8UsageNow() {
        viewModelScope.launch(Dispatchers.IO) {
            val activeMonitoringId = phase1State.value.activeSessionId
            val outcome = usageRepository.sampleAndRecord(
                activeTransport = snapshot.value.transport,
                monitoringSessionId = activeMonitoringId
            )
            val hasExact = usageRepository.networkStatsProvider.hasUsageAccessPermission()
            _phase8UiOverrides.update {
                it.copy(
                    isTrackingSupported = outcome.isSupported,
                    isUsingExactStats = hasExact
                )
            }
            refreshPhase8AppUsageIfPermitted()
            // Evaluate advisory limit alerts through Phase 7 pipeline
            val now = System.currentTimeMillis()
            val buckets = usageRepository.getAllBucketsSnapshot()
            val today = UsageAnalyticsEngine.buildSummary(UsagePeriod.DAILY, buckets, UsageNetworkFilter.ALL, now).totals
            val week = UsageAnalyticsEngine.buildSummary(UsagePeriod.WEEKLY, buckets, UsageNetworkFilter.ALL, now).totals
            val month = UsageAnalyticsEngine.buildSummary(UsagePeriod.MONTHLY, buckets, UsageNetworkFilter.ALL, now)
            val settings = usageRepository.limitRepo.getSettings()
            val progress = UsageLimitEvaluator.buildProgress(
                settings = settings,
                todayTotals = today,
                weekTotals = week,
                monthTotals = month.totals,
                monthWifiTotals = month.wifiTotals,
                monthMobileTotals = month.mobileTotals,
                nowMillis = now
            )
            val crossed = UsageLimitEvaluator.evaluateAlerts(
                settings = settings,
                progressList = progress,
                hasFired = { scope, key, threshold -> usageRepository.limitRepo.hasFiredThreshold(scope, key, threshold) },
                markFired = { scope, key, threshold -> usageRepository.limitRepo.markThresholdFired(scope, key, threshold) },
                nowMillis = now
            )
            if (crossed.isNotEmpty()) {
                val rules = alertRuleRepo.getRules()
                crossed.forEach { event ->
                    val suppressed = QuietHoursEvaluator.shouldSuppressNotification(rules, event.severity, event.timestampMillis)
                    val notified = if (!suppressed) NetworkNotificationManager.postAlert(getApplication(), event, rules) else false
                    runCatching { notificationHistoryRepo.recordEvent(event, notified, suppressed) }
                }
            }
            feedbackManager.showInfo(
                when {
                    !outcome.isSupported -> "Traffic counters unavailable"
                    outcome.isFirstBaseline -> "Usage baseline recorded"
                    outcome.wasCounterReset -> "Counter reset handled"
                    else -> "Usage synced"
                }
            )
        }
    }

    fun refreshPhase8AppUsageIfPermitted() {
        viewModelScope.launch(Dispatchers.IO) {
            val overrides = _phase8UiOverrides.value
            val (start, end) = UsageAnalyticsEngine.periodBounds(
                period = overrides.period,
                nowMillis = System.currentTimeMillis(),
                customStartMillis = overrides.customStartMillis,
                customEndMillis = overrides.customEndMillis
            )
            val (availability, entries) = usageRepository.networkStatsProvider.queryAppUsage(
                startMillis = start,
                endMillis = end,
                networkFilter = overrides.networkFilter
            )
            _phase8UiOverrides.update {
                it.copy(
                    appAvailability = availability,
                    appEntries = entries,
                    isUsingExactStats = availability == AppUsageAvailability.AVAILABLE
                )
            }
        }
    }

    fun updatePhase8Limits(transform: (UsageLimitSettings) -> UsageLimitSettings) {
        usageRepository.limitRepo.updateSettings(transform)
    }

    fun openUsageAccessSettings() {
        val opened = usageRepository.networkStatsProvider.openUsageAccessSettings()
        if (!opened) {
            feedbackManager.showWarning("Usage Access settings unavailable")
        }
    }

    fun clearPhase8UsageHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            usageRepository.clearAllUsageHistory()
        }
    }

    fun refreshPhase9Baseline() {
        viewModelScope.launch(Dispatchers.IO) {
            val snap = snapshot.value
            val events = hanDatabase.networkEventDao().getAllSnapshot()
            val signals = recentSignalMeasurements.value
            val sessions = hanDatabase.diagnosticSessionDao()
                .getSince(System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L)
            val latestSpeed = roomSpeedTests.value.firstOrNull {
                it.testStatus.equals("COMPLETED", true) || it.downloadAverageMbps != null
            }
            val latestSession = sessions.lastOrNull()
            val stability = StabilityAnalyzer.analyze(events, signals, sessions)
            val inputs = HealthEvaluationInputs(
                latencyMs = latestSession?.averageLatency,
                packetLossPercent = latestSession?.packetLossOrProbeFailureRate,
                dnsResolved = latestSession?.dnsStatus?.let { !it.contains("fail", ignoreCase = true) },
                dnsMs = null,
                downloadMbps = latestSpeed?.downloadAverageMbps,
                uploadMbps = latestSpeed?.uploadAverageMbps,
                stabilityPercent = stability.stabilityPercent,
                interruptionCount = stability.interruptionCount
            )
            val scoreResult = NetworkHealthScorer.evaluate(snap, inputs)
            val detection = HealthProblemDetector.detect(snap, inputs, stability)
            _phase9WorkingState.update {
                if (it.progress.isRunning) it
                else it.copy(
                    scoreResult = scoreResult,
                    issues = detection.issues,
                    recommendations = detection.recommendations,
                    stabilityReport = stability
                )
            }
        }
    }

    fun runOneTapDiagnosis() {
        if (phase9DiagnosisJob?.isActive == true) return
        phase9DiagnosisJob = viewModelScope.launch(Dispatchers.IO) {
            val snap = snapshot.value
            val events = hanDatabase.networkEventDao().getAllSnapshot()
            val signals = recentSignalMeasurements.value
            val sessions = hanDatabase.diagnosticSessionDao()
                .getSince(System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L)
            val latestSpeed = roomSpeedTests.value.firstOrNull {
                it.testStatus.equals("COMPLETED", true) || it.downloadAverageMbps != null
            }

            runCatching {
                oneTapDiagnosisRunner.run(
                    snapshot = snap,
                    recentEvents = events,
                    recentSignals = signals,
                    recentSessions = sessions,
                    latestSpeedTest = latestSpeed,
                    pingHost = settings.value.defaultPingHost.ifBlank { "1.1.1.1" },
                    onProgress = { progress ->
                        _phase9WorkingState.update { it.copy(progress = progress) }
                    }
                )
            }.onSuccess { output ->
                _phase9WorkingState.update {
                    it.copy(
                        scoreResult = output.scoreResult,
                        issues = output.issues,
                        recommendations = output.recommendations,
                        stabilityReport = output.stabilityReport,
                        lastDiagnosedMillis = output.savedReport.timestamp,
                        lastAlertMessage = output.alertSentMessage
                    )
                }
                feedbackManager.showSuccess("Health: ${output.scoreResult.overallScore}/100 (${output.scoreResult.status.label})")
            }.onFailure { err ->
                _phase9WorkingState.update {
                    it.copy(
                        progress = OneTapDiagnosisProgress(
                            isRunning = false,
                            statusMessage = "Diagnosis interrupted.",
                            errorMessage = err.message ?: "Unable to complete diagnostic checks."
                        )
                    )
                }
                feedbackManager.showWarning("Diagnosis failed")
            }
        }
    }

    fun toggleCompareHealthReport(reportId: Long) {
        _phase9WorkingState.update { state ->
            val current = state.selectedCompareIds.toMutableSet()
            if (reportId in current) {
                current.remove(reportId)
            } else {
                if (current.size >= 2) {
                    current.remove(current.first())
                }
                current.add(reportId)
            }
            state.copy(selectedCompareIds = current)
        }
    }

    fun deleteHealthReport(reportId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            healthReportRepo.deleteById(reportId)
            feedbackManager.showInfo("Report deleted")
        }
    }

    fun clearHealthReports() {
        viewModelScope.launch(Dispatchers.IO) {
            healthReportRepo.deleteAll()
            _phase9WorkingState.update { it.copy(selectedCompareIds = emptySet(), comparison = null) }
            feedbackManager.showInfo("Health reports cleared")
        }
    }

    fun refreshPhase10State() {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val retention = retentionRepo.getSettings()
            val battery = BatteryPolicyManager.inspect(ctx, retention.adaptiveBatteryEnabled)
            val securityChecks = ProductionAuditProvider.runSecurityChecks(ctx, retention)
            val phaseAudit = ProductionAuditProvider.buildPhaseAudit()
            _phase10WorkingState.update {
                it.copy(
                    batteryStatus = battery,
                    securityChecks = securityChecks,
                    phaseAudit = phaseAudit,
                    isCheckingDb = true
                )
            }
            val dbReport = runCatching { maintenanceManager.inspectDatabase() }
                .getOrElse { err ->
                    _phase10WorkingState.value.dbReport.copy(
                        integrityPassed = false,
                        integrityMessage = "Inspection failed: ${err.message ?: "error"}",
                        checkedAtMillis = System.currentTimeMillis()
                    )
                }
            _phase10WorkingState.update {
                it.copy(
                    dbReport = dbReport,
                    isCheckingDb = false
                )
            }
        }
    }

    fun updateRetentionSettings(transform: (RetentionSettings) -> RetentionSettings) {
        retentionRepo.updateSettings(transform)
        val ctx = getApplication<Application>()
        val updated = retentionRepo.getSettings()
        _phase10WorkingState.update {
            it.copy(
                batteryStatus = BatteryPolicyManager.inspect(ctx, updated.adaptiveBatteryEnabled),
                securityChecks = ProductionAuditProvider.runSecurityChecks(ctx, updated)
            )
        }
    }

    fun applyRecommendedBatteryIntervals() {
        val battery = _phase10WorkingState.value.batteryStatus
        setForegroundTrafficIntervalSec(battery.recommendedForegroundSec)
        setBackgroundTrafficIntervalSec(battery.recommendedBackgroundSec)
        updatePhase7Rules { it.copy(backgroundCheckIntervalMinutes = battery.recommendedWorkIntervalMin) }
        feedbackManager.showSuccess("Applied ${battery.modeLabel} intervals")
    }

    fun runDbIntegrityCheck() {
        if (_phase10WorkingState.value.isCheckingDb) return
        viewModelScope.launch(Dispatchers.IO) {
            _phase10WorkingState.update { it.copy(isCheckingDb = true) }
            val report = runCatching { maintenanceManager.inspectDatabase() }
                .getOrElse { err ->
                    _phase10WorkingState.value.dbReport.copy(
                        integrityPassed = false,
                        integrityMessage = "Check failed: ${err.message ?: "error"}",
                        checkedAtMillis = System.currentTimeMillis()
                    )
                }
            _phase10WorkingState.update { it.copy(dbReport = report, isCheckingDb = false) }
            if (report.integrityPassed) {
                feedbackManager.showSuccess("Database integrity OK (${report.totalRows} rows)")
            } else {
                feedbackManager.showWarning("Database check reported an issue")
            }
        }
    }

    fun cleanupExpiredData() {
        if (_phase10WorkingState.value.isCleaningDb) return
        viewModelScope.launch(Dispatchers.IO) {
            _phase10WorkingState.update { it.copy(isCleaningDb = true) }
            val window = retentionRepo.getSettings().retentionWindow
            val deleted = runCatching { maintenanceManager.cleanupExpiredRecords(window) }.getOrDefault(0)
            val refreshed = runCatching { maintenanceManager.inspectDatabase() }
                .getOrDefault(_phase10WorkingState.value.dbReport)
            _phase10WorkingState.update {
                it.copy(
                    dbReport = refreshed,
                    isCleaningDb = false
                )
            }
            feedbackManager.showInfo(
                if (deleted > 0) "Cleaned $deleted expired record(s)" else "No expired records found"
            )
        }
    }

    // --- Phase 13: Wi-Fi Security Intelligence & Protection ---

    private fun evaluateWifiSecurity(snap: com.example.data.telemetry.NetworkSnapshot, forceAlert: Boolean) {
        val ctx = getApplication<Application>()
        val settings = _wifiSecurityState.value.settings
        if (!settings.monitoringEnabled) return

        val key = wifiSecurityEngine.deriveNetworkKey(snap)
        val existingBaseline = if (snap.wifiConnected) wifiSecurityStore.getBaseline(key) else null
        val assessment = wifiSecurityEngine.evaluate(
            WifiSecurityEngine.EvaluationInput(
                snapshot = snap,
                baseline = existingBaseline,
                previousGateway = prevSecGateway,
                previousDnsServers = prevSecDns,
                previousBssid = prevSecBssid,
                previousNetworkKey = prevSecNetworkKey,
                recentUnexpectedDisconnectCount = recentUnexpectedDisconnects
            )
        )

        if (snap.wifiConnected) {
            wifiSecurityStore.recordObservation(
                networkKey = key,
                displayName = assessment.displayName,
                gateway = snap.gatewayAddress,
                dnsServers = snap.dnsServers,
                securityType = snap.wifiSecurityType,
                bssid = snap.wifiBssid,
                riskScore = assessment.riskScore,
                riskLevel = assessment.riskLevel
            )
            prevSecNetworkKey = key
            prevSecGateway = snap.gatewayAddress
            prevSecDns = snap.dnsServers
            prevSecBssid = snap.wifiBssid
        } else if (prevSecNetworkKey != null) {
            WifiSecurityNotifier.dismissAlert(ctx)
            prevSecNetworkKey = null
            prevSecGateway = null
            prevSecDns = emptyList()
            prevSecBssid = null
            lastRecordedSecFingerprint = null
        }

        val shouldContextualAlert = WifiSecurityNotifier.shouldEmitContextualAlert(
            assessment = assessment,
            riskThreshold = settings.riskThreshold
        )
        val trustedMinorOnly = assessment.networkType == WifiNetworkType.TRUSTED_PERSONAL &&
            settings.quietAlertsWhenTrusted &&
            !assessment.riskLevel.isHighOrCritical

        var historyUpdated = _wifiSecurityState.value.history
        val shouldLogEvent = snap.wifiConnected &&
            (assessment.findings.isNotEmpty() || assessment.classificationNeedsReview) &&
            assessment.alertFingerprint != lastRecordedSecFingerprint

        var alertResult = "None"
        var actionLabel = "Monitored"

        if (shouldContextualAlert && !trustedMinorOnly) {
            val shouldNotify = forceAlert || (
                settings.threatAlertsEnabled &&
                    wifiSecurityStore.shouldNotifyWithCooldown(
                        fingerprint = assessment.alertFingerprint,
                        cooldownMinutes = settings.cooldownMinutes
                    )
                )
            if (shouldNotify) {
                val posted = WifiSecurityNotifier.postSecurityAlert(ctx, assessment)
                actionLabel = if (settings.automaticProtectionEnabled) "Auto-Protect Prompt" else "Alert Sent"
                alertResult = if (posted) "Notified" else "Alert suppressed (no permission)"
            }
            if (settings.automaticProtectionEnabled && assessment.riskLevel.isHighOrCritical) {
                actionLabel = "Disconnect Recommended"
                alertResult = if (WifiSecurityProtector.isWifiCurrentlyConnected(ctx)) {
                    "User action required (Android restriction)"
                } else {
                    "Disconnected"
                }
            }
        }

        if (shouldLogEvent) {
            lastRecordedSecFingerprint = assessment.alertFingerprint
            val event = WifiSecurityEvent(
                id = "${System.currentTimeMillis()}_${assessment.networkKey}",
                timestampMillis = assessment.assessedAtMillis,
                networkKey = assessment.networkKey,
                networkDisplayName = assessment.displayName,
                riskScore = assessment.riskScore,
                riskLevel = assessment.riskLevel,
                conditionSummary = assessment.findings.joinToString("; ") { it.title },
                protectiveAction = actionLabel,
                actionResult = alertResult
            )
            historyUpdated = wifiSecurityStore.appendHistoryEvent(event)
        }

        _wifiSecurityState.update {
            it.copy(
                assessment = assessment,
                knownNetworks = wifiSecurityStore.loadBaselines().values.sortedByDescending { b -> b.lastSeenMillis },
                history = historyUpdated,
                lastDisconnectResult = if (!snap.wifiConnected && it.lastDisconnectResult != null) {
                    it.lastDisconnectResult.copy(
                        isDisconnectedConfirmed = true,
                        requiresUserAction = false,
                        statusLabel = "Disconnected",
                        detail = "Wi-Fi disconnection confirmed by Android."
                    )
                } else {
                    it.lastDisconnectResult
                },
                isLocationPermissionGranted = snap.hasLocationPermission,
                isNotificationPermissionGranted = WifiSecurityNotifier.hasNotificationPermission(ctx),
                isDeviceOwnerManaged = WifiSecurityProtector.isDeviceOwnerManaged(ctx)
            )
        }
    }

    fun updateWifiSecuritySettings(newSettings: WifiSecuritySettings) {
        wifiSecurityStore.saveSettings(newSettings)
        _wifiSecurityState.update { it.copy(settings = newSettings) }
        if (newSettings.monitoringEnabled) {
            reassessWifiSecurityNow()
        }
        feedbackManager.showSuccess("Security settings updated")
    }

    fun setWifiNetworkClassification(networkKey: String, displayName: String, networkType: WifiNetworkType) {
        wifiSecurityStore.setNetworkClassification(networkKey, displayName, networkType)
        _wifiSecurityState.update {
            it.copy(
                knownNetworks = wifiSecurityStore.loadBaselines().values.sortedByDescending { b -> b.lastSeenMillis }
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            evaluateWifiSecurity(snapshot.value, forceAlert = false)
        }
        feedbackManager.showInfo("Classified as ${networkType.label}")
    }

    fun setWifiNetworkTrust(networkKey: String, displayName: String, trustLevel: WifiTrustLevel) {
        setWifiNetworkClassification(networkKey, displayName, trustLevel.toNetworkType())
    }

    fun removeSavedWifiNetwork(networkKey: String) {
        wifiSecurityStore.removeBaseline(networkKey)
        _wifiSecurityState.update {
            it.copy(
                knownNetworks = wifiSecurityStore.loadBaselines().values.sortedByDescending { b -> b.lastSeenMillis }
            )
        }
        feedbackManager.showInfo("Saved network removed")
    }

    fun clearWifiSecurityHistory() {
        wifiSecurityStore.clearHistory()
        lastRecordedSecFingerprint = null
        _wifiSecurityState.update { it.copy(history = emptyList()) }
        feedbackManager.showSuccess("Security history cleared")
    }

    fun reassessWifiSecurityNow() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshTelemetryNow(force = true)
            evaluateWifiSecurity(snapshot.value, forceAlert = false)
        }
    }

    fun recordWifiDisconnectAttempt() {
        val current = _wifiSecurityState.value.assessment
        viewModelScope.launch(Dispatchers.IO) {
            val event = WifiSecurityEvent(
                id = "${System.currentTimeMillis()}_disconnect",
                timestampMillis = System.currentTimeMillis(),
                networkKey = current.networkKey,
                networkDisplayName = current.displayName,
                riskScore = current.riskScore,
                riskLevel = current.riskLevel,
                conditionSummary = current.findings.firstOrNull()?.title ?: "Manual disconnect requested",
                protectiveAction = "Open Android Internet Settings",
                actionResult = "Awaiting user confirmation"
            )
            val updated = wifiSecurityStore.appendHistoryEvent(event)
            _wifiSecurityState.update { it.copy(history = updated) }
        }
    }

    fun verifyWifiDisconnectState() {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val result = WifiSecurityProtector.verifyDisconnectState(ctx)
            val current = _wifiSecurityState.value.assessment
            val event = WifiSecurityEvent(
                id = "${System.currentTimeMillis()}_verify",
                timestampMillis = System.currentTimeMillis(),
                networkKey = current.networkKey,
                networkDisplayName = current.displayName,
                riskScore = current.riskScore,
                riskLevel = current.riskLevel,
                conditionSummary = "Connection state verified",
                protectiveAction = "Verify Disconnect",
                actionResult = result.statusLabel
            )
            val updated = wifiSecurityStore.appendHistoryEvent(event)
            _wifiSecurityState.update {
                it.copy(
                    lastDisconnectResult = result,
                    history = updated
                )
            }
            if (result.isDisconnectedConfirmed) {
                WifiSecurityNotifier.dismissAlert(ctx)
                feedbackManager.showSuccess("Disconnected")
            } else {
                feedbackManager.showWarning("Still connected — user action required")
            }
        }
    }

    fun showFeedback(message: String, type: FeedbackType = FeedbackType.INFO) {
        feedbackManager.show(message, type)
    }

    fun dismissFeedback(id: Long? = null) {
        feedbackManager.dismiss(id)
    }
}
