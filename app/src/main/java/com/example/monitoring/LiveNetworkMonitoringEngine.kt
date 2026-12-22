package com.example.monitoring

import android.os.SystemClock
import com.example.data.local.room.HanDiagnosticsRepository
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.NetworkMonitoringSessionEntity
import com.example.data.telemetry.NetworkSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Abstraction over Android network state & events for deterministic unit testing.
 */
interface MonitoringNetworkSource {
    fun captureSnapshot(): NetworkSnapshot
    fun observeNetworkEvents(): Flow<Unit>
    fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
    fun currentTimeMillis(): Long = System.currentTimeMillis()
}

/**
 * Single-source-of-truth Phase 1 live network monitoring engine.
 *
 * Guarantees:
 * - Strictly ONE active traffic sampling loop and ONE network event observer at a time (Mutex + single Job).
 * - Uses native Android ConnectivityManager callbacks + TrafficStats byte-counter differences.
 * - Keeps high-frequency samples in memory (ring-buffer capped) and persists aggregated snapshots
 *   to Room every 30s; persists critical state-transition events immediately.
 * - Automatically adjusts sampling cadence between foreground (1-2s) and background (5-10s).
 * - Zero fake, simulated, or random values.
 */
class LiveNetworkMonitoringEngine(
    private val parentScope: CoroutineScope,
    private val networkSource: MonitoringNetworkSource,
    private val diagnosticsRepository: HanDiagnosticsRepository?,
    private val trafficMonitor: TrafficMonitor = TrafficMonitor(),
    private val dropDetector: NetworkDropDetector = NetworkDropDetector(),
    private val uptimeTracker: ConnectionUptimeTracker = ConnectionUptimeTracker(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onNotificationUpdate: ((Phase1MonitoringState) -> Unit)? = null
) {
    private val mutex = Mutex()

    private val _state = MutableStateFlow(Phase1MonitoringState())
    val state: StateFlow<Phase1MonitoringState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<DetectedNetworkEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<DetectedNetworkEvent> = _events.asSharedFlow()

    private var monitoringJob: Job? = null
    private var networkObserverJob: Job? = null

    @Volatile
    private var foregroundIntervalMs: Long = DEFAULT_FOREGROUND_INTERVAL_MS

    @Volatile
    private var backgroundIntervalMs: Long = DEFAULT_BACKGROUND_INTERVAL_MS

    @Volatile
    private var isAppInForeground: Boolean = true

    @Volatile
    private var isBackgroundEnabled: Boolean = false

    @Volatile
    private var activeSessionId: Long? = null

    @Volatile
    private var sessionStartWallMillis: Long? = null

    @Volatile
    private var lastSessionPersistElapsedMs: Long = 0L

    private val sessionEvents = mutableListOf<DetectedNetworkEvent>()

    fun configureSampling(
        foregroundIntervalSec: Int,
        backgroundIntervalSec: Int,
        backgroundEnabled: Boolean
    ) {
        foregroundIntervalMs = (foregroundIntervalSec.coerceIn(1, 5)) * 1000L
        backgroundIntervalMs = (backgroundIntervalSec.coerceIn(5, 30)) * 1000L
        isBackgroundEnabled = backgroundEnabled
        _state.update {
            it.copy(
                isBackgroundMonitoringEnabled = backgroundEnabled,
                activeSamplingIntervalMs = currentSamplingIntervalMs()
            )
        }
    }

    /**
     * Informs the engine whether the app UI is currently visible so it automatically
     * throttles sampling when backgrounded (or stops sampling if background monitoring is off).
     */
    suspend fun onAppVisibilityChanged(inForeground: Boolean) {
        mutex.withLock {
            isAppInForeground = inForeground
            val currentStatus = _state.value.engineStatus
            _state.update {
                it.copy(
                    isAppInForeground = inForeground,
                    activeSamplingIntervalMs = currentSamplingIntervalMs()
                )
            }
            if (currentStatus == Phase1EngineStatus.ACTIVE || currentStatus == Phase1EngineStatus.BACKGROUND) {
                if (!inForeground && !isBackgroundEnabled) {
                    // Pause periodic traffic sampling when UI leaves screen & background monitoring is OFF
                    cancelSamplingJobLocked()
                    uptimeTracker.pause(networkSource.elapsedRealtimeMs())
                    _state.update { it.copy(engineStatus = Phase1EngineStatus.PAUSED) }
                } else {
                    val nextStatus = if (inForeground) Phase1EngineStatus.ACTIVE else Phase1EngineStatus.BACKGROUND
                    _state.update { it.copy(engineStatus = nextStatus) }
                    if (monitoringJob?.isActive != true) {
                        startSamplingLoopLocked()
                    }
                }
            }
        }
    }

    /**
     * Starts a new monitoring session (or keeps the existing active session running without duplicating loops).
     */
    suspend fun start() {
        mutex.withLock {
            if (monitoringJob?.isActive == true &&
                (_state.value.engineStatus == Phase1EngineStatus.ACTIVE ||
                    _state.value.engineStatus == Phase1EngineStatus.BACKGROUND)
            ) {
                return
            }

            cancelAllJobsLocked()
            trafficMonitor.reset()
            dropDetector.reset()
            sessionEvents.clear()

            val nowWall = networkSource.currentTimeMillis()
            val nowElapsed = networkSource.elapsedRealtimeMs()
            val initialConn = runCatching {
                NetworkStateObserver.classify(networkSource.captureSnapshot(), nowElapsed)
            }.getOrElse { err ->
                _state.update {
                    it.copy(
                        engineStatus = Phase1EngineStatus.ERROR,
                        lastError = err.message ?: "Unable to read network state"
                    )
                }
                return
            }

            uptimeTracker.startSession(initialConn)
            dropDetector.process(initialConn)

            val createdSessionId = runCatching {
                diagnosticsRepository?.insertMonitoringSession(
                    NetworkMonitoringSessionEntity(
                        id = 0L,
                        startTime = nowWall,
                        endTime = null,
                        networkType = initialConn.networkTypeLabel,
                        monitoringStatus = Phase1EngineStatus.ACTIVE.name
                    )
                )
            }.getOrNull()

            activeSessionId = createdSessionId
            sessionStartWallMillis = nowWall
            lastSessionPersistElapsedMs = nowElapsed

            val targetStatus = if (isAppInForeground) Phase1EngineStatus.ACTIVE else Phase1EngineStatus.BACKGROUND
            _state.update {
                it.copy(
                    engineStatus = targetStatus,
                    activeSessionId = createdSessionId,
                    sessionStartWallMillis = nowWall,
                    connectionState = initialConn,
                    trafficHistory = emptyList(),
                    recentDetectedEvents = emptyList(),
                    uptime = uptimeTracker.snapshot(nowElapsed),
                    stability = StabilityAnalyzer.analyze(uptimeTracker.snapshot(nowElapsed), emptyList()),
                    isAppInForeground = isAppInForeground,
                    isBackgroundMonitoringEnabled = isBackgroundEnabled,
                    activeSamplingIntervalMs = currentSamplingIntervalMs(),
                    lastError = null
                )
            }

            startNetworkObserverLocked()
            startSamplingLoopLocked()
            onNotificationUpdate?.invoke(_state.value)
        }
    }

    /**
     * Temporarily stops periodic traffic sampling while retaining session data and uptime history.
     */
    suspend fun pause() {
        mutex.withLock {
            val status = _state.value.engineStatus
            if (status != Phase1EngineStatus.ACTIVE && status != Phase1EngineStatus.BACKGROUND) return
            cancelSamplingJobLocked()
            val nowElapsed = networkSource.elapsedRealtimeMs()
            uptimeTracker.pause(nowElapsed)
            val uptime = uptimeTracker.snapshot(nowElapsed)
            val stability = StabilityAnalyzer.analyze(uptime, sessionEvents.toList())
            _state.update {
                it.copy(
                    engineStatus = Phase1EngineStatus.PAUSED,
                    uptime = uptime,
                    stability = stability
                )
            }
            persistSessionProgressLocked(Phase1EngineStatus.PAUSED.name, endTime = null)
            onNotificationUpdate?.invoke(_state.value)
        }
    }

    /**
     * Resumes traffic sampling for the existing monitoring session.
     */
    suspend fun resume() {
        mutex.withLock {
            val status = _state.value.engineStatus
            if (status == Phase1EngineStatus.ACTIVE || status == Phase1EngineStatus.BACKGROUND) return
            if (status == Phase1EngineStatus.STOPPED || activeSessionId == null && sessionStartWallMillis == null) {
                // No paused session exists; start fresh outside re-entry
                dropDetector.reset()
                trafficMonitor.reset()
                sessionEvents.clear()
                val nowWall = networkSource.currentTimeMillis()
                val nowElapsed = networkSource.elapsedRealtimeMs()
                val conn = NetworkStateObserver.classify(networkSource.captureSnapshot(), nowElapsed)
                uptimeTracker.startSession(conn)
                dropDetector.process(conn)
                activeSessionId = runCatching {
                    diagnosticsRepository?.insertMonitoringSession(
                        NetworkMonitoringSessionEntity(
                            startTime = nowWall,
                            networkType = conn.networkTypeLabel,
                            monitoringStatus = Phase1EngineStatus.ACTIVE.name
                        )
                    )
                }.getOrNull()
                sessionStartWallMillis = nowWall
            } else {
                val nowElapsed = networkSource.elapsedRealtimeMs()
                val conn = runCatching {
                    NetworkStateObserver.classify(networkSource.captureSnapshot(), nowElapsed)
                }.getOrDefault(_state.value.connectionState.copy(elapsedRealtimeMs = nowElapsed))
                uptimeTracker.resume(nowElapsed, conn)
                // Re-anchor traffic baseline so pause duration doesn't create a fake spike
                trafficMonitor.reset()
            }

            val nextStatus = if (isAppInForeground) Phase1EngineStatus.ACTIVE else Phase1EngineStatus.BACKGROUND
            _state.update {
                it.copy(
                    engineStatus = nextStatus,
                    activeSamplingIntervalMs = currentSamplingIntervalMs(),
                    lastError = null
                )
            }
            if (networkObserverJob?.isActive != true) {
                startNetworkObserverLocked()
            }
            startSamplingLoopLocked()
            persistSessionProgressLocked(nextStatus.name, endTime = null)
            onNotificationUpdate?.invoke(_state.value)
        }
    }

    /**
     * Stops the monitoring session, flushes aggregated traffic samples, persists final session summary,
     * and releases all active coroutine collectors.
     */
    suspend fun stop() {
        mutex.withLock {
            if (_state.value.engineStatus == Phase1EngineStatus.STOPPED && monitoringJob == null) return
            cancelAllJobsLocked()
            val nowElapsed = networkSource.elapsedRealtimeMs()
            val nowWall = networkSource.currentTimeMillis()
            uptimeTracker.stopSession(nowElapsed)

            val pendingSnapshot = trafficMonitor.flushAggregatedSnapshot(activeSessionId, nowWall)
            if (pendingSnapshot != null) {
                runCatching { diagnosticsRepository?.insertTrafficSnapshot(pendingSnapshot) }
            }

            val finalUptime = uptimeTracker.snapshot(nowElapsed)
            val finalStability = StabilityAnalyzer.analyze(finalUptime, sessionEvents.toList())
            persistSessionProgressLocked(Phase1EngineStatus.STOPPED.name, endTime = nowWall)

            activeSessionId = null
            _state.update {
                it.copy(
                    engineStatus = Phase1EngineStatus.STOPPED,
                    activeSessionId = null,
                    uptime = finalUptime,
                    stability = finalStability
                )
            }
            onNotificationUpdate?.invoke(_state.value)
        }
    }

    /**
     * Forces an immediate passive network-state & counter read without spawning duplicate loops.
     */
    suspend fun refreshConnectionOnce() {
        runCatching {
            val nowElapsed = networkSource.elapsedRealtimeMs()
            val conn = NetworkStateObserver.classify(networkSource.captureSnapshot(), nowElapsed)
            handleConnectionUpdate(conn)
        }
    }

    private fun startNetworkObserverLocked() {
        networkObserverJob?.cancel()
        val job = SupervisorJob(parentScope.coroutineContext[Job])
        networkObserverJob = CoroutineScope(parentScope.coroutineContext + job + ioDispatcher).launch {
            try {
                networkSource.observeNetworkEvents().collect {
                    val nowElapsed = networkSource.elapsedRealtimeMs()
                    val conn = runCatching {
                        NetworkStateObserver.classify(networkSource.captureSnapshot(), nowElapsed)
                    }.getOrNull() ?: return@collect
                    handleConnectionUpdate(conn)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _state.update { it.copy(lastError = t.message ?: "Network observer error") }
            }
        }
    }

    private fun startSamplingLoopLocked() {
        monitoringJob?.cancel()
        val job = SupervisorJob(parentScope.coroutineContext[Job])
        monitoringJob = CoroutineScope(parentScope.coroutineContext + job + ioDispatcher).launch {
            try {
                // Capture immediate baseline tick
                performSamplingTick()
                while (isActive) {
                    val delayMs = currentSamplingIntervalMs()
                    delay(delayMs)
                    performSamplingTick()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        engineStatus = Phase1EngineStatus.ERROR,
                        lastError = t.message ?: "Monitoring loop error"
                    )
                }
            }
        }
    }

    private suspend fun performSamplingTick() {
        val nowElapsed = networkSource.elapsedRealtimeMs()
        val conn = runCatching {
            NetworkStateObserver.classify(networkSource.captureSnapshot(), nowElapsed)
        }.getOrNull() ?: _state.value.connectionState.copy(elapsedRealtimeMs = nowElapsed)

        handleConnectionUpdate(conn)

        val (point, aggEntity) = trafficMonitor.sample(
            networkTypeLabel = conn.networkTypeLabel,
            isConnected = conn.isConnected,
            sessionId = activeSessionId
        )

        if (aggEntity != null) {
            runCatching { diagnosticsRepository?.insertTrafficSnapshot(aggEntity) }
        }

        val uptime = uptimeTracker.snapshot(nowElapsed)
        val stability = StabilityAnalyzer.analyze(uptime, sessionEvents.toList())
        val rateSnapshot = TrafficRateSnapshot(
            downloadBytesPerSec = point.downloadBytesPerSec,
            uploadBytesPerSec = point.uploadBytesPerSec,
            appDownloadBytesPerSec = point.appDownloadBytesPerSec,
            appUploadBytesPerSec = point.appUploadBytesPerSec,
            isDeviceTrafficSupported = point.isSupported,
            isAppTrafficSupported = point.appDownloadBytesPerSec != null || point.isSupported,
            sampledAtMillis = point.timestampMillis,
            statusNote = if (!point.isSupported) "Traffic counters unavailable on this device." else null
        )

        _state.update { current ->
            val updatedHistory = if (point.downloadBytesPerSec != null || !point.isSupported) {
                (current.trafficHistory + point).takeLast(MAX_LIVE_TRAFFIC_POINTS)
            } else {
                current.trafficHistory
            }
            current.copy(
                connectionState = conn,
                trafficRate = rateSnapshot,
                trafficHistory = updatedHistory,
                uptime = uptime,
                stability = stability,
                activeSamplingIntervalMs = currentSamplingIntervalMs()
            )
        }

        // Persist session progress at most every 30s to stay battery/I/O friendly
        if (activeSessionId != null && (nowElapsed - lastSessionPersistElapsedMs) >= SESSION_PERSIST_INTERVAL_MS) {
            lastSessionPersistElapsedMs = nowElapsed
            persistSessionProgressLocked(_state.value.engineStatus.name, endTime = null)
        }

        onNotificationUpdate?.invoke(_state.value)
    }

    private suspend fun handleConnectionUpdate(conn: NetworkConnectionState) {
        uptimeTracker.onStateChanged(conn)
        val detected = dropDetector.process(conn)
        if (detected.isNotEmpty()) {
            synchronized(sessionEvents) {
                sessionEvents.addAll(detected)
                if (sessionEvents.size > MAX_IN_MEMORY_EVENTS) {
                    sessionEvents.subList(0, sessionEvents.size - MAX_IN_MEMORY_EVENTS).clear()
                }
            }
            detected.forEach { ev ->
                _events.tryEmit(ev)
                runCatching {
                    diagnosticsRepository?.insertNetworkEvent(
                        NetworkEventEntity(
                            timestamp = ev.timestampMillis,
                            eventType = ev.eventType,
                            previousNetworkType = ev.previousNetworkType,
                            currentNetworkType = ev.currentNetworkType,
                            description = ev.description,
                            sessionId = activeSessionId,
                            previousState = ev.previousState,
                            currentState = ev.currentState,
                            duration = ev.durationMillis
                        )
                    )
                }
            }
        }

        val uptime = uptimeTracker.snapshot(conn.elapsedRealtimeMs)
        val stability = StabilityAnalyzer.analyze(uptime, synchronized(sessionEvents) { sessionEvents.toList() })
        _state.update {
            it.copy(
                connectionState = conn,
                uptime = uptime,
                stability = stability,
                recentDetectedEvents = synchronized(sessionEvents) {
                    sessionEvents.takeLast(20).reversed()
                }
            )
        }
    }

    private suspend fun persistSessionProgressLocked(statusName: String, endTime: Long?) {
        val sid = activeSessionId ?: return
        val startWall = sessionStartWallMillis ?: return
        val uptime = uptimeTracker.snapshot(networkSource.elapsedRealtimeMs())
        val stability = StabilityAnalyzer.analyze(uptime, synchronized(sessionEvents) { sessionEvents.toList() })
        runCatching {
            diagnosticsRepository?.updateMonitoringSession(
                NetworkMonitoringSessionEntity(
                    id = sid,
                    startTime = startWall,
                    endTime = endTime,
                    networkType = _state.value.connectionState.networkTypeLabel,
                    totalConnectedDuration = uptime.totalConnectedDurationMs,
                    totalDisconnectedDuration = uptime.totalDisconnectedDurationMs,
                    interruptionCount = stability.interruptionCount,
                    internetChangeCount = stability.internetChangeCount,
                    longestConnectionDuration = uptime.longestContinuousConnectionMs,
                    monitoringStatus = statusName
                )
            )
        }
    }

    private fun currentSamplingIntervalMs(): Long =
        if (isAppInForeground) foregroundIntervalMs else backgroundIntervalMs

    private fun cancelSamplingJobLocked() {
        monitoringJob?.cancel()
        monitoringJob = null
    }

    private fun cancelAllJobsLocked() {
        monitoringJob?.cancel()
        monitoringJob = null
        networkObserverJob?.cancel()
        networkObserverJob = null
    }

    companion object {
        const val DEFAULT_FOREGROUND_INTERVAL_MS = 2_000L
        const val DEFAULT_BACKGROUND_INTERVAL_MS = 5_000L
        const val SESSION_PERSIST_INTERVAL_MS = 30_000L
        const val MAX_LIVE_TRAFFIC_POINTS = 60
        const val MAX_IN_MEMORY_EVENTS = 100
    }
}
