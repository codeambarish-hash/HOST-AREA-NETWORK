package com.example.monitoring

import android.content.Context
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.HanDiagnosticsRepository
import com.example.data.telemetry.AndroidNetworkMonitor
import com.example.data.telemetry.NetworkSnapshot
import com.example.overlay.OverlayPermissionStatus
import com.example.overlay.OverlayStateResolver
import com.example.overlay.OverlayUiSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Android implementation of [MonitoringNetworkSource] backed strictly by native
 * ConnectivityManager / NetworkCapabilities callbacks.
 */
class AndroidMonitoringNetworkSource(
    private val monitor: AndroidNetworkMonitor,
    private val onSnapshotCaptured: (NetworkSnapshot) -> Unit = {}
) : MonitoringNetworkSource {
    override fun captureSnapshot(): NetworkSnapshot =
        monitor.captureSnapshot().also(onSnapshotCaptured)

    override fun observeNetworkEvents(): Flow<Unit> = monitor.observeRadioAndNetworkEvents()
}

/**
 * Process-scoped single-instance holder for [LiveNetworkMonitoringEngine] so
 * HanViewModel and optional NetworkMonitoringService ALWAYS share the exact same
 * monitoring engine, session, and authoritative floating-overlay state — preventing
 * duplicate loops, duplicate windows, or duplicate services.
 */
object HanMonitoringHolder {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var engineInstance: LiveNetworkMonitoringEngine? = null

    @Volatile
    private var notificationCallback: ((Phase1MonitoringState) -> Unit)? = null

    private val _latestNetworkSnapshot = MutableStateFlow(NetworkSnapshot())
    val latestNetworkSnapshot: StateFlow<NetworkSnapshot> = _latestNetworkSnapshot.asStateFlow()

    private val _overlayState = MutableStateFlow(OverlayUiSnapshot())
    val overlayState: StateFlow<OverlayUiSnapshot> = _overlayState.asStateFlow()

    fun setNotificationCallback(callback: ((Phase1MonitoringState) -> Unit)?) {
        notificationCallback = callback
    }

    fun refreshOverlayState(
        context: Context,
        isOverlayEnabled: Boolean,
        isOverlayVisible: Boolean,
        isUsingNotificationFallback: Boolean
    ): OverlayUiSnapshot {
        val engineState = engineInstance?.state?.value ?: Phase1MonitoringState()
        val permission = OverlayStateResolver.checkPermission(context)
        val next = OverlayStateResolver.resolve(
            phase1State = engineState,
            snapshot = _latestNetworkSnapshot.value,
            isOverlayEnabled = isOverlayEnabled,
            isOverlayVisible = isOverlayVisible,
            isUsingNotificationFallback = isUsingNotificationFallback,
            permissionStatus = permission
        )
        _overlayState.value = next
        return next
    }

    fun getEngine(context: Context): LiveNetworkMonitoringEngine {
        return engineInstance ?: synchronized(this) {
            engineInstance ?: buildEngine(context.applicationContext).also {
                engineInstance = it
            }
        }
    }

    private fun buildEngine(appContext: Context): LiveNetworkMonitoringEngine {
        val db = HanDatabase.getInstance(appContext)
        val diagRepo = HanDiagnosticsRepository(
            diagnosticDao = db.signalDiagnosticDao(),
            speedTestDao = db.speedTestDao(),
            networkEventDao = db.networkEventDao(),
            sessionDao = db.networkMonitoringSessionDao(),
            trafficSnapshotDao = db.networkTrafficSnapshotDao()
        )
        val networkMonitor = AndroidNetworkMonitor(appContext)
        return LiveNetworkMonitoringEngine(
            parentScope = engineScope,
            networkSource = AndroidMonitoringNetworkSource(networkMonitor) { snap ->
                _latestNetworkSnapshot.value = snap
            },
            diagnosticsRepository = diagRepo,
            onNotificationUpdate = { state -> notificationCallback?.invoke(state) }
        )
    }
}
