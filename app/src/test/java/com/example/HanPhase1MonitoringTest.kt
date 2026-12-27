package com.example

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NetworkTransport
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.NetworkMonitoringSessionEntity
import com.example.data.local.room.NetworkTrafficSnapshotEntity
import com.example.data.telemetry.NetworkSnapshot
import com.example.monitoring.ConnectionStatus
import com.example.monitoring.ConnectionUptimeTracker
import com.example.monitoring.InternetAvailability
import com.example.monitoring.LiveStabilityStatus
import com.example.monitoring.NetworkConnectionState
import com.example.monitoring.NetworkDropDetector
import com.example.monitoring.NetworkEventTypes
import com.example.monitoring.NetworkStateObserver
import com.example.monitoring.Phase1Formatters
import com.example.monitoring.RawTrafficCounters
import com.example.monitoring.StabilityAnalyzer
import com.example.monitoring.TrafficMonitor
import com.example.service.NetworkMonitoringService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanPhase1MonitoringTest {

    @Test
    fun trafficMonitor_computesExactDelta_separatesAppAndDevice_andHandlesResets() {
        val samples = ArrayDeque(
            listOf(
                // Baseline
                RawTrafficCounters(1_000L, 500L, 100L, 50L, elapsedRealtimeMs = 1_000L, timestampMillis = 10_000L),
                // +4096 RX, +2048 TX over 2.0s => 2048 B/s DL, 1024 B/s UL; app +400 RX, +200 TX => 200 / 100 B/s
                RawTrafficCounters(5_096L, 2_548L, 500L, 250L, elapsedRealtimeMs = 3_000L, timestampMillis = 12_000L),
                // Reboot / counter reset (RX dropped below previous) => null rate, no negative value
                RawTrafficCounters(100L, 50L, 10L, 5L, elapsedRealtimeMs = 5_000L, timestampMillis = 14_000L),
                // Next valid delta after reset over 1.0s
                RawTrafficCounters(1_100L, 350L, 60L, 25L, elapsedRealtimeMs = 6_000L, timestampMillis = 15_000L)
            )
        )

        val monitor = TrafficMonitor(
            counterProvider = { samples.removeFirst() },
            snapshotIntervalMs = 30_000L
        )

        val (first, snap1) = monitor.sample("Wi-Fi", isConnected = true, sessionId = 1L)
        assertTrue(first.isSupported)
        assertNull(first.downloadBytesPerSec)
        assertNull(first.uploadBytesPerSec)
        assertNull(snap1)

        val (second, snap2) = monitor.sample("Wi-Fi", isConnected = true, sessionId = 1L)
        assertEquals(2_048L, second.downloadBytesPerSec)
        assertEquals(1_024L, second.uploadBytesPerSec)
        assertEquals(200L, second.appDownloadBytesPerSec)
        assertEquals(100L, second.appUploadBytesPerSec)
        assertNull(snap2)

        val (third, _) = monitor.sample("Wi-Fi", isConnected = true, sessionId = 1L)
        assertNull(third.downloadBytesPerSec)
        assertNull(third.uploadBytesPerSec)

        val (fourth, _) = monitor.sample("Wi-Fi", isConnected = true, sessionId = 1L)
        assertEquals(1_000L, fourth.downloadBytesPerSec)
        assertEquals(300L, fourth.uploadBytesPerSec)
        assertEquals(50L, fourth.appDownloadBytesPerSec)
        assertEquals(20L, fourth.appUploadBytesPerSec)

        val flushed = monitor.flushAggregatedSnapshot(sessionId = 1L, nowMillis = 16_000L)
        assertNotNull(flushed)
        assertEquals(1_524L, flushed!!.downloadBytesPerSecond) // avg(2048, 1000)
        assertEquals(662L, flushed.uploadBytesPerSecond) // avg(1024, 300)
        assertEquals(125L, flushed.appDownloadBytesPerSecond) // avg(200, 50)
        assertEquals(60L, flushed.appUploadBytesPerSecond) // avg(100, 20)
    }

    @Test
    fun trafficMonitor_handlesUnsupportedCountersGracefully() {
        val monitor = TrafficMonitor(
            counterProvider = {
                RawTrafficCounters(-1L, -1L, -1L, -1L, elapsedRealtimeMs = 1_000L, timestampMillis = 10_000L)
            }
        )
        val (pt, snap) = monitor.sample("Wi-Fi", isConnected = true, sessionId = 1L)
        assertFalse(pt.isSupported)
        assertNull(pt.downloadBytesPerSec)
        assertNull(pt.uploadBytesPerSec)
        assertNull(snap)
        assertEquals("Unavailable", Phase1Formatters.formatBytesPerSecond(pt.downloadBytesPerSec, pt.isSupported))
    }

    @Test
    fun networkStateObserver_separatesTransportFromInternetValidation() {
        val wifiValidated = NetworkStateObserver.classify(
            NetworkSnapshot(
                isOnline = true,
                isValidated = true,
                transport = NetworkTransport.WIFI,
                wifiConnected = true
            ),
            elapsedRealtimeMs = 100L
        )
        assertEquals(ConnectionStatus.CONNECTED, wifiValidated.status)
        assertEquals("Wi-Fi", wifiValidated.networkTypeLabel)
        assertEquals(InternetAvailability.VALIDATED, wifiValidated.internetAvailability)

        val wifiNoInternet = NetworkStateObserver.classify(
            NetworkSnapshot(
                isOnline = false,
                isValidated = false,
                transport = NetworkTransport.WIFI,
                wifiConnected = true
            ),
            elapsedRealtimeMs = 200L
        )
        assertEquals(ConnectionStatus.CONNECTED, wifiNoInternet.status)
        assertEquals("Wi-Fi", wifiNoInternet.networkTypeLabel)
        assertEquals(InternetAvailability.NO_INTERNET, wifiNoInternet.internetAvailability)

        val mobileNotValidated = NetworkStateObserver.classify(
            NetworkSnapshot(
                isOnline = true,
                isValidated = false,
                transport = NetworkTransport.CELLULAR,
                cellularAvailable = true
            ),
            elapsedRealtimeMs = 300L
        )
        assertEquals(ConnectionStatus.CONNECTED, mobileNotValidated.status)
        assertEquals("Mobile Data", mobileNotValidated.networkTypeLabel)
        assertEquals(InternetAvailability.NOT_VALIDATED, mobileNotValidated.internetAvailability)

        val ethernetValidated = NetworkStateObserver.classify(
            NetworkSnapshot(
                isOnline = true,
                isValidated = true,
                transport = NetworkTransport.ETHERNET
            ),
            elapsedRealtimeMs = 400L
        )
        assertEquals("Ethernet", ethernetValidated.networkTypeLabel)
        assertEquals(InternetAvailability.VALIDATED, ethernetValidated.internetAvailability)

        val disconnected = NetworkStateObserver.classify(
            NetworkSnapshot(
                isOnline = false,
                isValidated = false,
                transport = NetworkTransport.NONE
            ),
            elapsedRealtimeMs = 500L
        )
        assertEquals(ConnectionStatus.DISCONNECTED, disconnected.status)
        assertEquals("None", disconnected.networkTypeLabel)
        assertEquals(InternetAvailability.NO_INTERNET, disconnected.internetAvailability)
    }

    @Test
    fun networkDropDetector_deduplicates_tracksOutages_andFlagsRepeatedDrops() {
        val detector = NetworkDropDetector(
            debounceMs = 1_200L,
            repeatedDropWindowMs = 10L * 60L * 1000L,
            repeatedDropThreshold = 3
        )

        fun state(
            status: ConnectionStatus,
            transport: NetworkTransport,
            label: String,
            internet: InternetAvailability,
            wallMs: Long,
            elapsedMs: Long
        ) = NetworkConnectionState(
            status = status,
            transport = transport,
            networkTypeLabel = label,
            internetAvailability = internet,
            timestampMillis = wallMs,
            elapsedRealtimeMs = elapsedMs
        )

        val wifiOk = state(ConnectionStatus.CONNECTED, NetworkTransport.WIFI, "Wi-Fi", InternetAvailability.VALIDATED, 1_000L, 1_000L)
        val offline = state(ConnectionStatus.DISCONNECTED, NetworkTransport.NONE, "None", InternetAvailability.NO_INTERNET, 5_000L, 5_000L)
        val wifiOk2 = state(ConnectionStatus.CONNECTED, NetworkTransport.WIFI, "Wi-Fi", InternetAvailability.VALIDATED, 15_000L, 15_000L)
        val mobileOk = state(ConnectionStatus.CONNECTED, NetworkTransport.CELLULAR, "Mobile Data", InternetAvailability.VALIDATED, 20_000L, 20_000L)
        val mobileNoNet = state(ConnectionStatus.CONNECTED, NetworkTransport.CELLULAR, "Mobile Data", InternetAvailability.NO_INTERNET, 25_000L, 25_000L)
        val mobileRestored = state(ConnectionStatus.CONNECTED, NetworkTransport.CELLULAR, "Mobile Data", InternetAvailability.VALIDATED, 32_000L, 32_000L)

        // Baseline emits nothing
        assertTrue(detector.process(wifiOk).isEmpty())
        // Duplicate state suppressed
        assertTrue(detector.process(wifiOk.copy(timestampMillis = 2_000L, elapsedRealtimeMs = 2_000L)).isEmpty())

        // Drop #1
        val evLost1 = detector.process(offline)
        assertEquals(1, evLost1.size)
        assertEquals(NetworkEventTypes.CONNECTION_LOST, evLost1.first().eventType)

        // Restore after 10s outage
        val evRestore1 = detector.process(wifiOk2)
        assertEquals(1, evRestore1.size)
        assertEquals(NetworkEventTypes.CONNECTION_RESTORED, evRestore1.first().eventType)
        assertEquals(10_000L, evRestore1.first().durationMillis)

        // Transport switch after debounce window
        val evSwitch = detector.process(mobileOk)
        assertEquals(1, evSwitch.size)
        assertEquals(NetworkEventTypes.NETWORK_CHANGED, evSwitch.first().eventType)

        // Internet unavailable -> restored (7s)
        val evNoNet = detector.process(mobileNoNet)
        assertEquals(NetworkEventTypes.INTERNET_UNAVAILABLE, evNoNet.first().eventType)
        val evNetBack = detector.process(mobileRestored)
        assertEquals(NetworkEventTypes.INTERNET_RESTORED, evNetBack.first().eventType)
        assertEquals(7_000L, evNetBack.first().durationMillis)

        // Drop #2 and #3 within 10 min => REPEATED_DISCONNECTION
        detector.process(offline.copy(timestampMillis = 40_000L, elapsedRealtimeMs = 40_000L))
        detector.process(wifiOk2.copy(timestampMillis = 45_000L, elapsedRealtimeMs = 45_000L))
        val drop3 = detector.process(offline.copy(timestampMillis = 50_000L, elapsedRealtimeMs = 50_000L))
        assertTrue(drop3.any { it.eventType == NetworkEventTypes.CONNECTION_LOST })
        assertTrue(drop3.any { it.eventType == NetworkEventTypes.REPEATED_DISCONNECTION })
    }

    @Test
    fun uptimeTracker_tracksMonotonicDurations_andHandlesRebootSafely() {
        val tracker = ConnectionUptimeTracker()
        val wifi = NetworkConnectionState(
            status = ConnectionStatus.CONNECTED,
            transport = NetworkTransport.WIFI,
            networkTypeLabel = "Wi-Fi",
            internetAvailability = InternetAvailability.VALIDATED,
            timestampMillis = 1_000L,
            elapsedRealtimeMs = 1_000L
        )
        val offline = wifi.copy(
            status = ConnectionStatus.DISCONNECTED,
            transport = NetworkTransport.NONE,
            networkTypeLabel = "None",
            internetAvailability = InternetAvailability.NO_INTERNET,
            timestampMillis = 11_000L,
            elapsedRealtimeMs = 11_000L
        )

        tracker.startSession(wifi)
        // Identical update keeps continuous duration running
        tracker.onStateChanged(wifi.copy(timestampMillis = 6_000L, elapsedRealtimeMs = 6_000L))
        val snapMid = tracker.snapshot(nowElapsedMs = 8_000L)
        assertEquals(7_000L, snapMid.currentStateDurationMs)
        assertEquals(7_000L, snapMid.totalConnectedDurationMs)

        // Disconnect at 11s
        tracker.onStateChanged(offline)
        val snapDown = tracker.snapshot(nowElapsedMs = 16_000L)
        assertFalse(snapDown.isConnected)
        assertEquals(5_000L, snapDown.currentStateDurationMs)
        assertEquals(10_000L, snapDown.totalConnectedDurationMs)
        assertEquals(5_000L, snapDown.totalDisconnectedDurationMs)

        // Simulate device reboot (elapsedRealtime jumped backwards to 200ms)
        tracker.onStateChanged(wifi.copy(timestampMillis = 20_000L, elapsedRealtimeMs = 200L))
        val snapPostReboot = tracker.snapshot(nowElapsedMs = 1_200L)
        assertTrue(snapPostReboot.isConnected)
        assertEquals(1_000L, snapPostReboot.currentStateDurationMs)
        assertTrue(snapPostReboot.totalConnectedDurationMs >= 10_000L)
    }

    @Test
    fun stabilityAnalyzer_returnsInsufficientDataUnder60s_andClassifiesAccurately() {
        val shortUptime = com.example.monitoring.UptimeSnapshot(
            isConnected = true,
            currentNetworkType = "Wi-Fi",
            totalConnectedDurationMs = 30_000L,
            totalDisconnectedDurationMs = 0L,
            longestContinuousConnectionMs = 30_000L,
            isSessionLive = true
        )
        val insufficient = StabilityAnalyzer.analyze(shortUptime, emptyList())
        assertEquals(LiveStabilityStatus.INSUFFICIENT_DATA, insufficient.status)
        assertNull(insufficient.stabilityScore)

        val stableUptime = shortUptime.copy(
            totalConnectedDurationMs = 120_000L,
            longestContinuousConnectionMs = 120_000L
        )
        val stable = StabilityAnalyzer.analyze(stableUptime, emptyList())
        assertEquals(LiveStabilityStatus.STABLE, stable.status)
        assertEquals(100, stable.stabilityScore)

        val drops = (1..4).map { i ->
            com.example.monitoring.DetectedNetworkEvent(
                eventType = NetworkEventTypes.CONNECTION_LOST,
                timestampMillis = i * 10_000L,
                previousState = "Wi-Fi (Validated)",
                currentState = "Disconnected",
                previousNetworkType = "Wi-Fi",
                currentNetworkType = "None",
                description = "Drop $i"
            )
        }
        val poorUptime = shortUptime.copy(
            totalConnectedDurationMs = 80_000L,
            totalDisconnectedDurationMs = 40_000L,
            longestContinuousConnectionMs = 30_000L
        )
        val poor = StabilityAnalyzer.analyze(poorUptime, drops)
        assertEquals(LiveStabilityStatus.POOR, poor.status)
        assertTrue((poor.stabilityScore ?: 100) < 60)
    }

    @Test
    fun roomMigration1To2_preservesExistingData_andEnablesNewTables() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile: File = context.getDatabasePath("test_han_migration_v1_v2.db")
        if (dbFile.exists()) dbFile.delete()
        dbFile.parentFile?.mkdirs()

        // 1. Manually create exact Room v1 schema and seed existing rows
        val v1Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v1Db.execSQL(
            """
            CREATE TABLE signal_diagnostics (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                timestamp INTEGER NOT NULL,
                networkType TEXT NOT NULL,
                wifiSSID TEXT,
                wifiSignalDbm INTEGER,
                wifiFrequency INTEGER,
                wifiChannel INTEGER,
                wifiLinkSpeed INTEGER,
                cellularOperator TEXT,
                cellularNetworkType TEXT,
                cellularSignalStrength INTEGER,
                lteRsrp INTEGER,
                lteRsrq INTEGER,
                lteSinr INTEGER,
                downloadSpeedMbps REAL,
                uploadSpeedMbps REAL,
                pingMs REAL,
                jitterMs REAL,
                packetLossPercentage REAL,
                connectionStatus TEXT NOT NULL,
                signalQuality TEXT NOT NULL,
                diagnosticSummary TEXT NOT NULL
            )
            """.trimIndent()
        )
        v1Db.execSQL("CREATE INDEX index_signal_diagnostics_timestamp ON signal_diagnostics (timestamp)")
        v1Db.execSQL("CREATE INDEX index_signal_diagnostics_networkType ON signal_diagnostics (networkType)")

        v1Db.execSQL(
            """
            CREATE TABLE speed_tests (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                timestamp INTEGER NOT NULL,
                networkType TEXT NOT NULL,
                downloadAverageMbps REAL,
                uploadAverageMbps REAL,
                downloadDurationSeconds REAL NOT NULL,
                uploadDurationSeconds REAL NOT NULL,
                pingMs REAL,
                jitterMs REAL,
                testEndpoint TEXT NOT NULL,
                testStatus TEXT NOT NULL
            )
            """.trimIndent()
        )
        v1Db.execSQL("CREATE INDEX index_speed_tests_timestamp ON speed_tests (timestamp)")
        v1Db.execSQL("CREATE INDEX index_speed_tests_networkType ON speed_tests (networkType)")

        v1Db.execSQL(
            """
            CREATE TABLE network_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                timestamp INTEGER NOT NULL,
                eventType TEXT NOT NULL,
                previousNetworkType TEXT,
                currentNetworkType TEXT,
                description TEXT NOT NULL
            )
            """.trimIndent()
        )
        v1Db.execSQL("CREATE INDEX index_network_events_timestamp ON network_events (timestamp)")
        v1Db.execSQL("CREATE INDEX index_network_events_eventType ON network_events (eventType)")

        v1Db.execSQL(
            """
            INSERT INTO signal_diagnostics (timestamp, networkType, wifiSSID, wifiSignalDbm, connectionStatus, signalQuality, diagnosticSummary)
            VALUES (1700000000000, 'Wi-Fi', 'OfficeNet', -58, 'Connected', 'Good', 'Legacy v1 diagnostic')
            """.trimIndent()
        )
        v1Db.execSQL(
            """
            INSERT INTO speed_tests (timestamp, networkType, downloadAverageMbps, uploadAverageMbps, downloadDurationSeconds, uploadDurationSeconds, testEndpoint, testStatus)
            VALUES (1700000001000, 'Wi-Fi', 84.5, 22.1, 8.0, 8.0, 'https://example.com', 'Completed')
            """.trimIndent()
        )
        v1Db.execSQL(
            """
            INSERT INTO network_events (timestamp, eventType, previousNetworkType, currentNetworkType, description)
            VALUES (1700000002000, 'CONNECTIVITY_CHANGE', 'Mobile Data', 'Wi-Fi', 'Legacy v1 event')
            """.trimIndent()
        )
        v1Db.version = 1
        v1Db.close()

        // 2. Open with Room v2 and MIGRATION_1_2 (Room validates the exact migrated schema!)
        val migratedDb = Room.databaseBuilder(context, HanDatabase::class.java, dbFile.name)
            .addMigrations(HanDatabase.MIGRATION_1_2, HanDatabase.MIGRATION_2_3, HanDatabase.MIGRATION_3_4, HanDatabase.MIGRATION_4_5, HanDatabase.MIGRATION_5_6, HanDatabase.MIGRATION_6_7, HanDatabase.MIGRATION_7_8, HanDatabase.MIGRATION_8_9, HanDatabase.MIGRATION_9_10, HanDatabase.MIGRATION_10_11)
            .allowMainThreadQueries()
            .build()

        try {
            val diagRows = migratedDb.signalDiagnosticDao().observeAll().first()
            assertEquals(1, diagRows.size)
            assertEquals("OfficeNet", diagRows.first().wifiSSID)

            val speedRows = migratedDb.speedTestDao().observeAll().first()
            assertEquals(1, speedRows.size)
            assertEquals(84.5, speedRows.first().downloadAverageMbps ?: 0.0, 0.01)

            val eventRows = migratedDb.networkEventDao().observeAll().first()
            assertEquals(1, eventRows.size)
            assertEquals("Legacy v1 event", eventRows.first().description)
            assertNull(eventRows.first().sessionId)
            assertNull(eventRows.first().duration)

            // 3. Write & read new Phase 1 tables
            val sessionId = migratedDb.networkMonitoringSessionDao().insert(
                NetworkMonitoringSessionEntity(
                    startTime = 1700000100000L,
                    networkType = "Wi-Fi",
                    monitoringStatus = "ACTIVE"
                )
            )
            migratedDb.networkTrafficSnapshotDao().insert(
                NetworkTrafficSnapshotEntity(
                    timestamp = 1700000130000L,
                    downloadBytesPerSecond = 2048L,
                    uploadBytesPerSecond = 512L,
                    appDownloadBytesPerSecond = 128L,
                    appUploadBytesPerSecond = 64L,
                    networkType = "Wi-Fi",
                    sessionId = sessionId
                )
            )

            val sessions = migratedDb.networkMonitoringSessionDao().observeAll().first()
            assertEquals(1, sessions.size)
            assertEquals(sessionId, sessions.first().id)

            val trafficRows = migratedDb.networkTrafficSnapshotDao().observeBySession(sessionId).first()
            assertEquals(1, trafficRows.size)
            assertEquals(2048L, trafficRows.first().downloadBytesPerSecond)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun backgroundServiceManifest_isNotExported_andUsesSpecialUseFgsType() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val component = android.content.ComponentName(context, NetworkMonitoringService::class.java)
        val info: ServiceInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getServiceInfo(component, PackageManager.ComponentInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getServiceInfo(component, 0)
        }
        assertFalse(info.exported)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            assertTrue((info.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) != 0)
        }
    }
}
