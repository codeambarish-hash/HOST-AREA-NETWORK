package com.example.monitoring

import android.content.Context
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.HanDiagnosticsRepository
import com.example.data.telemetry.AndroidNetworkMonitor
import com.example.data.telemetry.NetworkSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow

/**
 * Android implementation of [MonitoringNetworkSource] backed strictly by native
 * ConnectivityManager / NetworkCapabilities callbacks.
 */
class AndroidMonitoringNetworkSource(
    private val monitor: AndroidNetworkMonitor
) : MonitoringNetworkSource {
    override fun captureSnapshot(): NetworkSnapshot = monitor.captureSnapshot()
    override fun observeNetworkEvents(): Flow<Unit> = monitor.observeRadioAndNetworkEvents()
}

/**
 * Process-scoped single-instance holder for [LiveNetworkMonitoringEngine] so
 * HanViewModel and optional NetworkMonitoringService ALWAYS share the exact same
 * monitoring engine and session — preventing duplicate loops or duplicate services.
 */
object HanMonitoringHolder {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var engineInstance: LiveNetworkMonitoringEngine? = null

    @Volatile
    private var notificationCallback: ((Phase1MonitoringState) -> Unit)? = null

    fun setNotificationCallback(callback: ((Phase1MonitoringState) -> Unit)?) {
        notificationCallback = callback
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
            networkSource = AndroidMonitoringNetworkSource(networkMonitor),
            diagnosticsRepository = diagRepo,
            onNotificationUpdate = { state -> notificationCallback?.invoke(state) }
        )
    }
}
