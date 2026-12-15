package com.example.data.telemetry

import com.example.data.local.MetricStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * Abstraction over Android hardware telemetry & power/battery APIs so the real-time
 * monitoring controller can be deterministically verified in unit tests.
 */
interface LiveTelemetrySource {
    fun captureSnapshot(): NetworkSnapshot
    fun observeEvents(): Flow<Unit>
    fun getBatteryPercent(): Int?
    fun isScreenInteractive(): Boolean
}

class AndroidLiveTelemetrySource(
    private val monitor: AndroidNetworkMonitor
) : LiveTelemetrySource {
    override fun captureSnapshot(): NetworkSnapshot = monitor.captureSnapshot()
    override fun observeEvents(): Flow<Unit> = monitor.observeRadioAndNetworkEvents()
    override fun getBatteryPercent(): Int? = monitor.getBatteryPercent()
    override fun isScreenInteractive(): Boolean = monitor.isScreenInteractive()
}

/**
 * Spec Section 26.4: Live monitoring controller contract.
 */
interface LiveMonitoringController {
    val state: StateFlow<MonitoringState>
    val liveSnapshot: StateFlow<LiveNetworkSnapshot>
    val recentPoints: StateFlow<List<LiveMeasurementPoint>>
    val signalHistoryLast10Minutes: StateFlow<List<LiveMeasurementPoint>>

    suspend fun start(config: MonitoringConfig)
    suspend fun pause(reason: String? = null)
    suspend fun resume()
    suspend fun stop()
    suspend fun refreshNow()
    fun updateConfig(config: MonitoringConfig)
    fun recordManualSpeedSuccess(
        summary: SpeedTestSummary,
        snapshot: NetworkSnapshot,
        completedAtMillis: Long = System.currentTimeMillis()
    )
    fun recordManualSpeedFailure(
        reason: String,
        snapshot: NetworkSnapshot,
        failedAtMillis: Long = System.currentTimeMillis()
    )
    fun recordDiagnosticsCompleted(completedAtMillis: Long = System.currentTimeMillis())
    fun clearLivePoints()
    fun close()
}

/**
 * Spec Section 26.2–26.12: Structured-concurrency real-time monitoring controller.
 *
 * - Strictly separates passive Android API observations from active HTTP speed tests.
 * - Prevents duplicate sessions under rapid Start/Stop/Resume clicks via Mutex + single session Job.
 * - Preserves previous actual speed measurements & original speedUpdatedAtMillis when a new
 *   active attempt fails (never replaces with 0, records explicit FAILED_ATTEMPT point).
 * - Enforces battery, screen-state, mobile-data, and metered-network safeguards before any
 *   periodic active speed cycle.
 */
class DefaultLiveMonitoringController(
    private val parentScope: CoroutineScope,
    private val telemetrySource: LiveTelemetrySource,
    private val activeSpeedRunner: suspend (MonitoringConfig, NetworkSnapshot) -> Result<SpeedTestSummary>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val onActiveCycleCompleted: (suspend (SpeedTestSummary, NetworkSnapshot) -> Unit)? = null
) : LiveMonitoringController {

    private val mutex = Mutex()

    private val _state = MutableStateFlow(MonitoringState.STOPPED)
    override val state: StateFlow<MonitoringState> = _state.asStateFlow()

    private val _liveSnapshot = MutableStateFlow(LiveNetworkSnapshot())
    override val liveSnapshot: StateFlow<LiveNetworkSnapshot> = _liveSnapshot.asStateFlow()

    private val _recentPoints = MutableStateFlow<List<LiveMeasurementPoint>>(emptyList())
    override val recentPoints: StateFlow<List<LiveMeasurementPoint>> = _recentPoints.asStateFlow()

    private val _signalHistoryLast10Minutes = MutableStateFlow<List<LiveMeasurementPoint>>(emptyList())
    override val signalHistoryLast10Minutes: StateFlow<List<LiveMeasurementPoint>> =
        _signalHistoryLast10Minutes.asStateFlow()

    @Volatile
    private var currentConfig: MonitoringConfig = MonitoringConfig()

    private var sessionJob: Job? = null
    private var activeCycleJob: Job? = null
    private var lastEventCaptureMillis: Long = 0L

    override suspend fun start(config: MonitoringConfig) {
        val validConfig = if (config.isValid) config else MonitoringConfig()
        mutex.withLock {
            currentConfig = validConfig
            // Prevent duplicate monitoring sessions if already active
            if (sessionJob?.isActive == true && _state.value.isRunning) {
                restartActiveCycleLoopLocked()
                return
            }
            startSessionLocked()
        }
    }

    override suspend fun pause(reason: String?) {
        mutex.withLock {
            cancelSessionJobsLocked()
            _state.value = MonitoringState.PAUSED
            _liveSnapshot.update {
                it.copy(
                    monitoringState = MonitoringState.PAUSED,
                    activeTestId = null,
                    pauseOrBlockReason = reason ?: "Paused by user"
                )
            }
        }
    }

    override suspend fun resume() {
        mutex.withLock {
            if (sessionJob?.isActive == true && _state.value.isRunning) return
            startSessionLocked()
        }
    }

    override suspend fun stop() {
        mutex.withLock {
            cancelSessionJobsLocked()
            _state.value = MonitoringState.STOPPED
            _liveSnapshot.update {
                it.copy(
                    monitoringState = MonitoringState.STOPPED,
                    activeTestId = null,
                    pauseOrBlockReason = null
                )
            }
        }
    }

    /**
     * Spec Section 26.13: Refresh Now performs a PASSIVE Android telemetry read only.
     * It NEVER launches an active speed test or generates download/upload traffic.
     */
    override suspend fun refreshNow() {
        val snap = runCatching { telemetrySource.captureSnapshot() }.getOrNull() ?: return
        applyPassiveObservation(snap)
    }

    override fun updateConfig(config: MonitoringConfig) {
        if (!config.isValid) return
        val previous = currentConfig
        currentConfig = config
        _recentPoints.update { it.takeLast(config.retainLivePoints) }

        if (_state.value.isRunning) {
            val activeChanged = previous.activeSpeedMonitoringEnabled != config.activeSpeedMonitoringEnabled ||
                previous.activeTestIntervalMinutes != config.activeTestIntervalMinutes ||
                previous.dataUseNoticeAccepted != config.dataUseNoticeAccepted
            if (activeChanged) {
                parentScope.launch(ioDispatcher) {
                    mutex.withLock {
                        if (sessionJob?.isActive == true && _state.value.isRunning) {
                            restartActiveCycleLoopLocked()
                        }
                    }
                }
            }
        }
    }

    override fun recordManualSpeedSuccess(
        summary: SpeedTestSummary,
        snapshot: NetworkSnapshot,
        completedAtMillis: Long
    ) {
        applyPassiveObservation(snapshot, appendPassivePoint = false)
        applyActiveSpeedSuccess(summary, snapshot, completedAtMillis)
    }

    override fun recordManualSpeedFailure(
        reason: String,
        snapshot: NetworkSnapshot,
        failedAtMillis: Long
    ) {
        applyPassiveObservation(snapshot, appendPassivePoint = false)
        applyActiveSpeedFailure(reason, snapshot, failedAtMillis)
    }

    override fun recordDiagnosticsCompleted(completedAtMillis: Long) {
        _liveSnapshot.update { current ->
            current.copy(
                timestamps = current.timestamps.copy(diagnosticsUpdatedAtMillis = completedAtMillis)
            )
        }
    }

    override fun clearLivePoints() {
        _recentPoints.value = emptyList()
        _signalHistoryLast10Minutes.value = emptyList()
    }

    override fun close() {
        activeCycleJob?.cancel()
        activeCycleJob = null
        sessionJob?.cancel()
        sessionJob = null
        _state.value = MonitoringState.STOPPED
    }

    private fun startSessionLocked() {
        cancelSessionJobsLocked()
        _state.value = MonitoringState.STARTING
        _liveSnapshot.update {
            it.copy(
                monitoringState = MonitoringState.STARTING,
                pauseOrBlockReason = null
            )
        }

        val job = SupervisorJob(parentScope.coroutineContext[Job])
        sessionJob = job
        val sessionScope = CoroutineScope(parentScope.coroutineContext + job + ioDispatcher)

        // 1. Immediate passive capture + passive periodic polling loop
        sessionScope.launch {
            try {
                val initial = telemetrySource.captureSnapshot()
                applyPassiveObservation(initial)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _state.value = MonitoringState.FAILED
                _liveSnapshot.update {
                    it.copy(
                        monitoringState = MonitoringState.FAILED,
                        pauseOrBlockReason = t.message ?: "Unable to read Android network telemetry"
                    )
                }
                return@launch
            }

            while (isActive) {
                val intervalSec = currentConfig.passiveSignalIntervalSeconds
                    .coerceAtLeast(MonitoringConfig.MIN_PASSIVE_INTERVAL_SEC)
                delay(intervalSec * 1000L)
                val snap = runCatching { telemetrySource.captureSnapshot() }.getOrNull() ?: continue
                applyPassiveObservation(snap)
            }
        }

        // 2. Android ConnectivityManager + API 31+ TelephonyCallback event listener (debounced)
        sessionScope.launch {
            telemetrySource.observeEvents().collect {
                val now = clock()
                if (now - lastEventCaptureMillis >= 800L) {
                    lastEventCaptureMillis = now
                    val snap = runCatching { telemetrySource.captureSnapshot() }.getOrNull() ?: return@collect
                    applyPassiveObservation(snap)
                }
            }
        }

        // 3. Optional periodic active speed monitoring loop (OFF by default)
        restartActiveCycleLoopLocked(sessionScope)
    }

    private fun restartActiveCycleLoopLocked(existingScope: CoroutineScope? = null) {
        activeCycleJob?.cancel()
        activeCycleJob = null

        val parent = sessionJob ?: return
        if (!parent.isActive) return
        if (!currentConfig.activeSpeedMonitoringEnabled || !currentConfig.dataUseNoticeAccepted) {
            _liveSnapshot.update { it.copy(pauseOrBlockReason = null) }
            return
        }

        val scope = existingScope ?: CoroutineScope(parentScope.coroutineContext + parent + ioDispatcher)
        activeCycleJob = scope.launch {
            while (isActive) {
                val intervalMinutes = currentConfig.activeTestIntervalMinutes
                    .coerceAtLeast(MonitoringConfig.MIN_ACTIVE_INTERVAL_MIN)
                delay(intervalMinutes * 60_000L)
                runScheduledActiveSpeedCycle()
            }
        }
    }

    private suspend fun runScheduledActiveSpeedCycle() {
        val cfg = currentConfig
        if (!cfg.activeSpeedMonitoringEnabled || !cfg.dataUseNoticeAccepted) return

        val snap = runCatching { telemetrySource.captureSnapshot() }.getOrNull() ?: return
        applyPassiveObservation(snap, appendPassivePoint = false)

        val battery = telemetrySource.getBatteryPercent()
        val interactive = telemetrySource.isScreenInteractive()
        val skipReason = ActiveMonitoringSafeguards.evaluateSkipReason(
            config = cfg,
            snapshot = snap,
            batteryPercent = battery,
            isScreenInteractive = interactive
        )

        if (skipReason != null) {
            _liveSnapshot.update { it.copy(pauseOrBlockReason = skipReason) }
            return
        }

        val testId = UUID.randomUUID().toString()
        _state.value = MonitoringState.RUNNING_ACTIVE_TEST
        _liveSnapshot.update {
            it.copy(
                monitoringState = MonitoringState.RUNNING_ACTIVE_TEST,
                activeTestId = testId,
                pauseOrBlockReason = null
            )
        }

        val result = try {
            activeSpeedRunner(cfg, snap)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }

        val postSnap = runCatching { telemetrySource.captureSnapshot() }.getOrDefault(snap)
        val now = clock()
        result.onSuccess { summary ->
            applyActiveSpeedSuccess(summary, postSnap, now)
            onActiveCycleCompleted?.invoke(summary, postSnap)
        }.onFailure { err ->
            val reason = err.toHanError("active monitoring").toUserVisibleError().explanation
            applyActiveSpeedFailure(reason, postSnap, now)
        }

        val restored = derivePassiveState(postSnap)
        _state.value = restored
        _liveSnapshot.update {
            it.copy(
                monitoringState = restored,
                activeTestId = null
            )
        }
    }

    private fun applyPassiveObservation(
        snap: NetworkSnapshot,
        appendPassivePoint: Boolean = true
    ) {
        val now = snap.timestampMillis.takeIf { it > 0L } ?: clock()
        val nextState = if (_state.value == MonitoringState.RUNNING_ACTIVE_TEST) {
            MonitoringState.RUNNING_ACTIVE_TEST
        } else if (_state.value == MonitoringState.PAUSED || _state.value == MonitoringState.STOPPED) {
            _state.value
        } else {
            derivePassiveState(snap)
        }

        if (_state.value.isRunning && _state.value != MonitoringState.RUNNING_ACTIVE_TEST) {
            _state.value = nextState
        }

        val hasWifiReading = snap.wifiConnected && (snap.wifiRssiDbm != null || snap.wifiStatus == MetricStatus.ACTUAL)
        val hasCellularReading = snap.primaryCellularDbm != null || snap.cellularStatus == MetricStatus.ACTUAL

        _liveSnapshot.update { current ->
            val updatedTimestamps = current.timestamps.copy(
                wifiUpdatedAtMillis = if (hasWifiReading) now else current.timestamps.wifiUpdatedAtMillis,
                cellularUpdatedAtMillis = if (hasCellularReading) now else current.timestamps.cellularUpdatedAtMillis
            )
            current.copy(
                capturedAtMillis = now,
                monitoringState = nextState,
                network = snap,
                timestamps = updatedTimestamps,
                isPassiveObservation = current.lastActualDownloadMbps == null && current.lastActualPingMs == null
            )
        }

        if (appendPassivePoint && (snap.wifiRssiDbm != null || snap.primaryCellularDbm != null)) {
            appendPoint(
                LiveMeasurementPoint(
                    timestampMillis = now,
                    wifiRssiDbm = snap.wifiRssiDbm,
                    cellularSignalDbm = snap.primaryCellularDbm,
                    lteRsrpDbm = snap.lteRsrpDbm,
                    nrSsRsrpDbm = snap.nrSsRsrpDbm,
                    source = LivePointSource.PASSIVE_ANDROID_OBSERVATION
                )
            )
        }
    }

    private fun applyActiveSpeedSuccess(
        summary: SpeedTestSummary,
        snapshot: NetworkSnapshot,
        completedAtMillis: Long
    ) {
        val hasAnySpeedMetric = summary.downloadMbps != null || summary.uploadMbps != null || summary.pingMs != null
        _liveSnapshot.update { current ->
            current.copy(
                capturedAtMillis = completedAtMillis,
                network = snapshot,
                lastActualDownloadMbps = summary.downloadMbps ?: current.lastActualDownloadMbps,
                lastActualUploadMbps = summary.uploadMbps ?: current.lastActualUploadMbps,
                lastActualPingMs = summary.pingMs ?: current.lastActualPingMs,
                lastActualJitterMs = summary.jitterMs ?: current.lastActualJitterMs,
                lastActualPacketLossPercent = summary.packetLossPercent ?: current.lastActualPacketLossPercent,
                lastSpeedEndpointLabel = summary.endpointLabel,
                lastSpeedTransport = snapshot.transport,
                lastSpeedAttemptFailed = false,
                lastSpeedFailureReason = null,
                timestamps = current.timestamps.copy(
                    speedUpdatedAtMillis = if (hasAnySpeedMetric) completedAtMillis else current.timestamps.speedUpdatedAtMillis
                ),
                isPassiveObservation = false
            )
        }

        if (hasAnySpeedMetric) {
            appendPoint(
                LiveMeasurementPoint(
                    timestampMillis = completedAtMillis,
                    wifiRssiDbm = snapshot.wifiRssiDbm,
                    cellularSignalDbm = snapshot.primaryCellularDbm,
                    lteRsrpDbm = snapshot.lteRsrpDbm,
                    nrSsRsrpDbm = snapshot.nrSsRsrpDbm,
                    downloadMbps = summary.downloadMbps,
                    uploadMbps = summary.uploadMbps,
                    pingMs = summary.pingMs,
                    jitterMs = summary.jitterMs,
                    packetLossPercent = summary.packetLossPercent,
                    source = LivePointSource.ACTIVE_SPEED_TEST
                )
            )
        }
    }

    /**
     * Spec Section 26.8 & 26.10: On failed active speed attempt, NEVER overwrite previous actual
     * metrics or speedUpdatedAtMillis, and NEVER record 0 on the chart. Record an explicit
     * FAILED_ATTEMPT point with null throughput values so charts draw a gap + failure marker.
     */
    private fun applyActiveSpeedFailure(
        reason: String,
        snapshot: NetworkSnapshot,
        failedAtMillis: Long
    ) {
        _liveSnapshot.update { current ->
            current.copy(
                network = snapshot,
                lastSpeedAttemptFailed = true,
                lastSpeedFailureReason = reason
            )
        }
        appendPoint(
            LiveMeasurementPoint(
                timestampMillis = failedAtMillis,
                wifiRssiDbm = snapshot.wifiRssiDbm,
                cellularSignalDbm = snapshot.primaryCellularDbm,
                downloadMbps = null,
                uploadMbps = null,
                pingMs = null,
                jitterMs = null,
                packetLossPercent = null,
                source = LivePointSource.FAILED_ATTEMPT,
                failureReason = reason
            )
        )
    }

    private fun appendPoint(point: LiveMeasurementPoint) {
        val cap = currentConfig.retainLivePoints.coerceIn(
            MonitoringConfig.MIN_RETAIN_POINTS,
            MonitoringConfig.MAX_RETAIN_POINTS
        )
        _recentPoints.update { existing -> (existing + point).takeLast(cap) }

        if (point.wifiRssiDbm != null || point.cellularSignalDbm != null || point.source == LivePointSource.FAILED_ATTEMPT) {
            val cutoff = maxOf(clock(), point.timestampMillis) - SignalFluctuationAnalytics.TEN_MINUTES_MILLIS
            _signalHistoryLast10Minutes.update { existing ->
                (existing + point)
                    .filter { it.timestampMillis >= cutoff }
                    .takeLast(MAX_TEN_MINUTE_SIGNAL_POINTS)
            }
        }
    }

    private fun derivePassiveState(snap: NetworkSnapshot): MonitoringState = when {
        !snap.isOnline -> MonitoringState.CONNECTION_LOST
        snap.wifiStatus == MetricStatus.PERMISSION_DENIED &&
            snap.cellularStatus == MetricStatus.PERMISSION_DENIED -> MonitoringState.PERMISSION_REQUIRED
        else -> MonitoringState.RUNNING_PASSIVE
    }

    private fun cancelSessionJobsLocked() {
        activeCycleJob?.cancel()
        activeCycleJob = null
        sessionJob?.cancel()
        sessionJob = null
    }

    companion object {
        private const val MAX_TEN_MINUTE_SIGNAL_POINTS = 600
    }
}
