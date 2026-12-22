package com.example.data.local.room

import com.example.data.local.HanExportManager
import com.example.data.local.NetworkTransport
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalQuality
import com.example.data.telemetry.SpeedTestSummary
import com.example.data.telemetry.classifyWifiRssi
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Local-only Room repository managing immutable diagnostic history, 8-second speed test
 * results, and network/optimization events. Never touches cloud services and works 100% offline.
 */
class HanDiagnosticsRepository(
    private val diagnosticDao: SignalDiagnosticDao,
    private val speedTestDao: SpeedTestDao,
    private val networkEventDao: NetworkEventDao,
    private val sessionDao: NetworkMonitoringSessionDao? = null,
    private val trafficSnapshotDao: NetworkTrafficSnapshotDao? = null,
    private val signalMeasurementDao: SignalMeasurementDao? = null,
    private val diagnosticSessionDao: DiagnosticSessionDao? = null,
    private val dnsDiagnosticDao: DnsDiagnosticDao? = null,
    private val latencyDiagnosticDao: LatencyDiagnosticDao? = null
) {
    val allDiagnostics: Flow<List<SignalDiagnosticEntity>> = diagnosticDao.observeAll()
    val latestDiagnostic: Flow<SignalDiagnosticEntity?> = diagnosticDao.observeLatest()
    val allSpeedTests: Flow<List<SpeedTestEntity>> = speedTestDao.observeAll()
    val latestSpeedTest: Flow<SpeedTestEntity?> = speedTestDao.observeLatest()
    val allNetworkEvents: Flow<List<NetworkEventEntity>> = networkEventDao.observeAll()

    fun observeRecentNetworkEvents(limit: Int = 20): Flow<List<NetworkEventEntity>> =
        networkEventDao.observeRecent(limit)

    fun observeEventsBySession(sessionId: Long): Flow<List<NetworkEventEntity>> =
        networkEventDao.observeBySession(sessionId)

    fun observeEventsByDateRange(startMillis: Long, endMillis: Long): Flow<List<NetworkEventEntity>> =
        networkEventDao.observeByDateRange(startMillis, endMillis)

    fun observeMonitoringSessions(): Flow<List<NetworkMonitoringSessionEntity>>? =
        sessionDao?.observeAll()

    fun observeTrafficSnapshotsBySession(sessionId: Long): Flow<List<NetworkTrafficSnapshotEntity>>? =
        trafficSnapshotDao?.observeBySession(sessionId)

    fun observeRecentSignalMeasurements(limit: Int = 200): Flow<List<SignalMeasurementEntity>>? =
        signalMeasurementDao?.observeRecent(limit)

    fun observeSignalMeasurementsByNetworkType(networkType: String, limit: Int = 200): Flow<List<SignalMeasurementEntity>>? =
        signalMeasurementDao?.observeByNetworkType(networkType, limit)

    fun observeDiagnosticsByDateRange(startMillis: Long, endMillis: Long): Flow<List<SignalDiagnosticEntity>> =
        diagnosticDao.observeByDateRange(startMillis, endMillis)

    fun observeDiagnosticsByNetworkType(networkType: String): Flow<List<SignalDiagnosticEntity>> =
        diagnosticDao.observeByNetworkType(networkType)

    /**
     * Always inserts a brand-new row with id = 0 so Room auto-generates a fresh key
     * and never overwrites historical diagnostics.
     */
    suspend fun insertDiagnostic(entity: SignalDiagnosticEntity): Long =
        diagnosticDao.insert(entity.copy(id = 0L))

    suspend fun insertSpeedTest(entity: SpeedTestEntity): Long =
        speedTestDao.insert(entity.copy(id = 0L))

    suspend fun insertNetworkEvent(entity: NetworkEventEntity): Long =
        networkEventDao.insert(entity.copy(id = 0L))

    suspend fun insertMonitoringSession(entity: NetworkMonitoringSessionEntity): Long? =
        sessionDao?.insert(entity.copy(id = 0L))

    suspend fun updateMonitoringSession(entity: NetworkMonitoringSessionEntity) {
        sessionDao?.update(entity)
    }

    suspend fun getMonitoringSessionById(sessionId: Long): NetworkMonitoringSessionEntity? =
        sessionDao?.getById(sessionId)

    suspend fun insertTrafficSnapshot(entity: NetworkTrafficSnapshotEntity): Long? =
        trafficSnapshotDao?.insert(entity.copy(id = 0L))

    suspend fun pruneOldTrafficSnapshots(olderThanMillis: Long) {
        trafficSnapshotDao?.deleteOlderThan(olderThanMillis)
    }

    suspend fun insertSignalMeasurement(entity: SignalMeasurementEntity): Long? =
        signalMeasurementDao?.insert(entity.copy(id = 0L))

    suspend fun pruneOldSignalMeasurements(olderThanMillis: Long) {
        signalMeasurementDao?.deleteOlderThan(olderThanMillis)
    }

    fun observeDiagnosticSessions(limit: Int = 50): Flow<List<DiagnosticSessionEntity>>? =
        diagnosticSessionDao?.observeRecent(limit)

    suspend fun insertDiagnosticSessionBundle(
        session: DiagnosticSessionEntity,
        dnsRecords: List<DnsDiagnosticEntity> = emptyList(),
        latencyRecords: List<LatencyDiagnosticEntity> = emptyList()
    ): Long? {
        val dao = diagnosticSessionDao ?: return null
        val sessionId = dao.insert(session.copy(id = 0L))
        if (dnsRecords.isNotEmpty()) {
            dnsDiagnosticDao?.insertAll(dnsRecords.map { it.copy(id = 0L, sessionId = sessionId) })
        }
        if (latencyRecords.isNotEmpty()) {
            latencyDiagnosticDao?.insertAll(latencyRecords.map { it.copy(id = 0L, sessionId = sessionId) })
        }
        return sessionId
    }

    suspend fun getDnsRecordsForSession(sessionId: Long): List<DnsDiagnosticEntity> =
        dnsDiagnosticDao?.getBySession(sessionId).orEmpty()

    suspend fun getLatencyRecordsForSession(sessionId: Long): List<LatencyDiagnosticEntity> =
        latencyDiagnosticDao?.getBySession(sessionId).orEmpty()

    suspend fun deleteDiagnosticSession(sessionId: Long) {
        dnsDiagnosticDao?.deleteBySession(sessionId)
        latencyDiagnosticDao?.deleteBySession(sessionId)
        diagnosticSessionDao?.deleteById(sessionId)
    }

    suspend fun deleteAllDiagnosticSessions() {
        dnsDiagnosticDao?.deleteAll()
        latencyDiagnosticDao?.deleteAll()
        diagnosticSessionDao?.deleteAll()
    }

    suspend fun deleteDiagnostic(id: Long) = diagnosticDao.deleteById(id)
    suspend fun deleteSpeedTest(id: Long) = speedTestDao.deleteById(id)
    suspend fun deleteNetworkEvent(id: Long) = networkEventDao.deleteById(id)

    suspend fun deleteAllHistory() {
        diagnosticDao.deleteAll()
        speedTestDao.deleteAll()
        networkEventDao.deleteAll()
        sessionDao?.deleteAll()
        trafficSnapshotDao?.deleteAll()
        signalMeasurementDao?.deleteAll()
        dnsDiagnosticDao?.deleteAll()
        latencyDiagnosticDao?.deleteAll()
        diagnosticSessionDao?.deleteAll()
    }

    suspend fun getAllDiagnosticsSnapshot(): List<SignalDiagnosticEntity> = diagnosticDao.getAllSnapshot()
    suspend fun getAllSpeedTestsSnapshot(): List<SpeedTestEntity> = speedTestDao.getAllSnapshot()
    suspend fun getAllNetworkEventsSnapshot(): List<NetworkEventEntity> = networkEventDao.getAllSnapshot()

    /**
     * Build a complete offline JSON export containing all Room tables.
     */
    suspend fun buildRoomJsonExport(): String {
        val diagnostics = diagnosticDao.getAllSnapshot()
        val speedTests = speedTestDao.getAllSnapshot()
        val events = networkEventDao.getAllSnapshot()
        return buildRoomJsonExportFromLists(diagnostics, speedTests, events)
    }

    /**
     * Build an RFC-4180 CSV export of all Room diagnostics (nullable fields stay empty, never 0).
     */
    suspend fun buildRoomCsvExport(): String {
        val diagnostics = diagnosticDao.getAllSnapshot()
        return buildRoomCsvExportFromList(diagnostics)
    }

    companion object {
        const val NETWORK_TYPE_WIFI = "Wi-Fi"
        const val NETWORK_TYPE_MOBILE = "Mobile Data"
        const val NETWORK_TYPE_ETHERNET = "Ethernet"
        const val NETWORK_TYPE_NONE = "None"

        const val EVENT_OPTIMIZATION = "OPTIMIZATION"
        const val EVENT_AIRPLANE_REFRESH = "AIRPLANE_REFRESH"
        const val EVENT_CONNECTIVITY_CHANGE = "CONNECTIVITY_CHANGE"
        const val EVENT_DIAGNOSTIC_RUN = "DIAGNOSTIC_RUN"

        fun normalizeNetworkType(transport: NetworkTransport): String = when (transport) {
            NetworkTransport.WIFI -> NETWORK_TYPE_WIFI
            NetworkTransport.CELLULAR -> NETWORK_TYPE_MOBILE
            NetworkTransport.ETHERNET -> NETWORK_TYPE_ETHERNET
            NetworkTransport.NONE -> NETWORK_TYPE_NONE
            else -> transport.label
        }

        fun connectionStatusLabel(snapshot: NetworkSnapshot): String = when {
            snapshot.isValidated -> "Internet Verified"
            snapshot.isOnline -> "Connected (Unverified)"
            snapshot.wifiConnected || snapshot.cellularAvailable -> "Connected (No Internet)"
            else -> "Offline"
        }

        fun overallSignalQuality(snapshot: NetworkSnapshot): SignalQuality = when (snapshot.transport) {
            NetworkTransport.WIFI -> classifyWifiRssi(snapshot.wifiRssiDbm)
            NetworkTransport.CELLULAR -> snapshot.cellularQuality
            else -> {
                val wifiQ = classifyWifiRssi(snapshot.wifiRssiDbm)
                if (wifiQ != SignalQuality.UNAVAILABLE) wifiQ else snapshot.cellularQuality
            }
        }

        fun createDiagnosticEntity(
            snapshot: NetworkSnapshot,
            speedSummary: SpeedTestSummary? = null,
            diagnosticSummary: String,
            timestampMillis: Long = System.currentTimeMillis()
        ): SignalDiagnosticEntity {
            val netType = normalizeNetworkType(snapshot.transport)
            val quality = overallSignalQuality(snapshot)
            return SignalDiagnosticEntity(
                id = 0L,
                timestamp = timestampMillis,
                networkType = netType,
                wifiSSID = snapshot.wifiSsid,
                wifiSignalDbm = snapshot.wifiRssiDbm,
                wifiFrequency = snapshot.wifiFrequencyMhz,
                wifiChannel = snapshot.wifiChannel,
                wifiLinkSpeed = snapshot.wifiLinkSpeedMbps,
                cellularOperator = snapshot.cellularCarrier,
                cellularNetworkType = snapshot.cellularType,
                cellularSignalStrength = snapshot.primaryCellularDbm,
                lteRsrp = snapshot.lteRsrpDbm,
                lteRsrq = snapshot.lteRsrqDb,
                lteSinr = snapshot.lteRssnrDb,
                downloadSpeedMbps = speedSummary?.downloadMbps,
                uploadSpeedMbps = speedSummary?.uploadMbps,
                pingMs = speedSummary?.pingMs,
                jitterMs = speedSummary?.jitterMs,
                packetLossPercentage = speedSummary?.packetLossPercent,
                connectionStatus = connectionStatusLabel(snapshot),
                signalQuality = quality.label,
                diagnosticSummary = diagnosticSummary
            )
        }

        fun createSpeedTestEntity(
            snapshot: NetworkSnapshot,
            summary: SpeedTestSummary?,
            status: String,
            endpointLabel: String,
            timestampMillis: Long = System.currentTimeMillis()
        ): SpeedTestEntity = SpeedTestEntity(
            id = 0L,
            timestamp = timestampMillis,
            networkType = normalizeNetworkType(snapshot.transport),
            downloadAverageMbps = summary?.downloadMbps,
            uploadAverageMbps = summary?.uploadMbps,
            downloadDurationSeconds = summary?.downloadDurationSeconds ?: 0.0,
            uploadDurationSeconds = summary?.uploadDurationSeconds ?: 0.0,
            pingMs = summary?.pingMs,
            jitterMs = summary?.jitterMs,
            testEndpoint = endpointLabel,
            testStatus = status
        )

        fun buildRoomJsonExportFromLists(
            diagnostics: List<SignalDiagnosticEntity>,
            speedTests: List<SpeedTestEntity>,
            events: List<NetworkEventEntity>
        ): String {
            val root = JSONObject().apply {
                put("format", "han-room-history-export")
                put("schemaVersion", 1)
                put("exportedAt", HanExportManager.formatIsoUtc(System.currentTimeMillis()))
                put("signalDiagnostics", JSONArray().apply {
                    diagnostics.forEach { d ->
                        put(JSONObject().apply {
                            put("id", d.id)
                            put("timestamp", d.timestamp)
                            put("timestampIso", HanExportManager.formatIsoUtc(d.timestamp))
                            put("networkType", d.networkType)
                            putOpt("wifiSSID", d.wifiSSID)
                            putOpt("wifiSignalDbm", d.wifiSignalDbm)
                            putOpt("wifiFrequency", d.wifiFrequency)
                            putOpt("wifiChannel", d.wifiChannel)
                            putOpt("wifiLinkSpeed", d.wifiLinkSpeed)
                            putOpt("cellularOperator", d.cellularOperator)
                            putOpt("cellularNetworkType", d.cellularNetworkType)
                            putOpt("cellularSignalStrength", d.cellularSignalStrength)
                            putOpt("lteRsrp", d.lteRsrp)
                            putOpt("lteRsrq", d.lteRsrq)
                            putOpt("lteSinr", d.lteSinr)
                            putOpt("downloadSpeedMbps", d.downloadSpeedMbps)
                            putOpt("uploadSpeedMbps", d.uploadSpeedMbps)
                            putOpt("pingMs", d.pingMs)
                            putOpt("jitterMs", d.jitterMs)
                            putOpt("packetLossPercentage", d.packetLossPercentage)
                            put("connectionStatus", d.connectionStatus)
                            put("signalQuality", d.signalQuality)
                            put("diagnosticSummary", d.diagnosticSummary)
                        })
                    }
                })
                put("speedTests", JSONArray().apply {
                    speedTests.forEach { s ->
                        put(JSONObject().apply {
                            put("id", s.id)
                            put("timestamp", s.timestamp)
                            put("timestampIso", HanExportManager.formatIsoUtc(s.timestamp))
                            put("networkType", s.networkType)
                            putOpt("downloadAverageMbps", s.downloadAverageMbps)
                            putOpt("uploadAverageMbps", s.uploadAverageMbps)
                            put("downloadDurationSeconds", s.downloadDurationSeconds)
                            put("uploadDurationSeconds", s.uploadDurationSeconds)
                            putOpt("pingMs", s.pingMs)
                            putOpt("jitterMs", s.jitterMs)
                            put("testEndpoint", s.testEndpoint)
                            put("testStatus", s.testStatus)
                        })
                    }
                })
                put("networkEvents", JSONArray().apply {
                    events.forEach { e ->
                        put(JSONObject().apply {
                            put("id", e.id)
                            put("timestamp", e.timestamp)
                            put("timestampIso", HanExportManager.formatIsoUtc(e.timestamp))
                            put("eventType", e.eventType)
                            putOpt("previousNetworkType", e.previousNetworkType)
                            putOpt("currentNetworkType", e.currentNetworkType)
                            put("description", e.description)
                        })
                    }
                })
            }
            return root.toString(2)
        }

        fun buildRoomCsvExportFromList(diagnostics: List<SignalDiagnosticEntity>): String {
            val headers = listOf(
                "id",
                "timestamp_utc",
                "network_type",
                "wifi_ssid",
                "wifi_signal_dbm",
                "wifi_frequency_mhz",
                "wifi_channel",
                "wifi_link_speed_mbps",
                "cellular_operator",
                "cellular_network_type",
                "cellular_signal_dbm",
                "lte_rsrp_dbm",
                "lte_rsrq_db",
                "lte_sinr_db",
                "download_speed_mbps",
                "upload_speed_mbps",
                "ping_ms",
                "jitter_ms",
                "packet_loss_percentage",
                "connection_status",
                "signal_quality",
                "diagnostic_summary"
            )
            val sb = StringBuilder()
            sb.appendLine(headers.joinToString(","))
            diagnostics.forEach { d ->
                val row = listOf(
                    d.id.toString(),
                    HanExportManager.formatIsoUtc(d.timestamp),
                    d.networkType,
                    d.wifiSSID.orEmpty(),
                    d.wifiSignalDbm?.toString().orEmpty(),
                    d.wifiFrequency?.toString().orEmpty(),
                    d.wifiChannel?.toString().orEmpty(),
                    d.wifiLinkSpeed?.toString().orEmpty(),
                    d.cellularOperator.orEmpty(),
                    d.cellularNetworkType.orEmpty(),
                    d.cellularSignalStrength?.toString().orEmpty(),
                    d.lteRsrp?.toString().orEmpty(),
                    d.lteRsrq?.toString().orEmpty(),
                    d.lteSinr?.toString().orEmpty(),
                    d.downloadSpeedMbps?.let { formatNum(it) }.orEmpty(),
                    d.uploadSpeedMbps?.let { formatNum(it) }.orEmpty(),
                    d.pingMs?.let { formatNum(it) }.orEmpty(),
                    d.jitterMs?.let { formatNum(it) }.orEmpty(),
                    d.packetLossPercentage?.let { formatNum(it) }.orEmpty(),
                    d.connectionStatus,
                    d.signalQuality,
                    d.diagnosticSummary
                )
                sb.appendLine(row.joinToString(",") { HanExportManager.escapeCsvCell(it) })
            }
            return sb.toString()
        }

        private fun formatNum(value: Double): String =
            String.format(Locale.US, "%.2f", value)
    }
}
