package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.wifi.ScanResult
import android.telephony.ServiceState
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NetworkTransport
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalQuality
import com.example.monitoring.cellular.CellularGeneration
import com.example.monitoring.cellular.CellularMetricsParser
import com.example.monitoring.common.InsightSeverity
import com.example.monitoring.common.SignalHistoryCollector
import com.example.monitoring.common.SignalHistoryStatsCalculator
import com.example.monitoring.common.SignalIntelligence
import com.example.monitoring.wifi.WifiChannelMapper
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
class HanPhase2SignalAnalyzerTest {

    @Test
    fun wifiChannelMapper_maps24_5_and_6GhzBandsChannelsStandardsAndSecurity() {
        assertEquals("2.4 GHz", WifiChannelMapper.frequencyToBand(2412))
        assertEquals(1, WifiChannelMapper.frequencyToChannel(2412))
        assertEquals(6, WifiChannelMapper.frequencyToChannel(2437))
        assertEquals(11, WifiChannelMapper.frequencyToChannel(2462))
        assertEquals(14, WifiChannelMapper.frequencyToChannel(2484))

        assertEquals("5 GHz", WifiChannelMapper.frequencyToBand(5180))
        assertEquals(36, WifiChannelMapper.frequencyToChannel(5180))
        assertEquals(149, WifiChannelMapper.frequencyToChannel(5745))

        assertEquals("6 GHz", WifiChannelMapper.frequencyToBand(5935))
        assertEquals(2, WifiChannelMapper.frequencyToChannel(5935))
        assertEquals(37, WifiChannelMapper.frequencyToChannel(6135))
        assertNull(WifiChannelMapper.frequencyToChannel(1234))

        assertEquals("Wi-Fi 6 (802.11ax)", WifiChannelMapper.standardLabel(ScanResult.WIFI_STANDARD_11AX, 5180))
        assertEquals("Wi-Fi 6E (802.11ax)", WifiChannelMapper.standardLabel(ScanResult.WIFI_STANDARD_11AX, 6135))
        assertEquals("Wi-Fi 7 (802.11be)", WifiChannelMapper.standardLabel(ScanResult.WIFI_STANDARD_11BE, 6135))

        assertEquals("WPA2/WPA3", WifiChannelMapper.parseSecurityFromCapabilities("[WPA2-PSK-CCMP][WPA3-SAE-CCMP][ESS]"))
        assertEquals("WPA3-SAE", WifiChannelMapper.parseSecurityFromCapabilities("[RSN-SAE-CCMP][ESS]"))
        assertEquals("WPA2-PSK", WifiChannelMapper.parseSecurityFromCapabilities("[WPA2-PSK-CCMP][ESS]"))
        assertEquals("Enhanced Open (OWE)", WifiChannelMapper.parseSecurityFromCapabilities("[RSN-OWE-CCMP][ESS]"))
        assertEquals("Open", WifiChannelMapper.parseSecurityFromCapabilities("[ESS]"))
    }

    @Test
    fun cellularMetricsParser_classifiesGenerationsServiceStatesAndTimingAdvance() {
        assertEquals("In service", CellularMetricsParser.serviceStateLabel(ServiceState.STATE_IN_SERVICE))
        assertEquals("Out of service", CellularMetricsParser.serviceStateLabel(ServiceState.STATE_OUT_OF_SERVICE))
        assertEquals("Emergency only", CellularMetricsParser.serviceStateLabel(ServiceState.STATE_EMERGENCY_ONLY))
        assertEquals("Unknown", CellularMetricsParser.serviceStateLabel(null))

        assertEquals(
            CellularGeneration.GEN_5G_NSA,
            CellularMetricsParser.classifyGeneration(
                dataNetworkType = TelephonyManager.NETWORK_TYPE_LTE,
                overrideNetworkType = TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA,
                hasNrMetrics = true,
                hasLteMetrics = true
            )
        )
        assertEquals(
            CellularGeneration.GEN_5G_SA,
            CellularMetricsParser.classifyGeneration(
                dataNetworkType = TelephonyManager.NETWORK_TYPE_NR,
                overrideNetworkType = null,
                hasNrMetrics = true,
                hasLteMetrics = false
            )
        )
        assertEquals(
            CellularGeneration.GEN_4G_LTE,
            CellularMetricsParser.classifyGeneration(TelephonyManager.NETWORK_TYPE_LTE)
        )
        assertEquals(
            CellularGeneration.GEN_3G,
            CellularMetricsParser.classifyGeneration(TelephonyManager.NETWORK_TYPE_HSPA)
        )
        assertEquals(
            CellularGeneration.GEN_2G,
            CellularMetricsParser.classifyGeneration(TelephonyManager.NETWORK_TYPE_EDGE)
        )

        assertEquals("10 (≈ 781 m)", CellularMetricsParser.timingAdvanceLabel(10))
        assertEquals("20 (≈ 1.6 km)", CellularMetricsParser.timingAdvanceLabel(20))
        assertNull(CellularMetricsParser.timingAdvanceLabel(-1))
    }

    @Test
    fun signalIntelligence_usesUnitSpecificThresholds_andProducesHonestInsights() {
        // Wi-Fi RSSI thresholds
        assertEquals(SignalQuality.EXCELLENT, SignalIntelligence.classifyWifiRssi(-45))
        assertEquals("Good", SignalIntelligence.wifiRssiLabel(-55))
        assertEquals("Fair", SignalIntelligence.wifiRssiLabel(-65))
        assertEquals("Weak", SignalIntelligence.wifiRssiLabel(-75))
        assertEquals("Very Weak", SignalIntelligence.wifiRssiLabel(-85))

        // LTE/NR RSRP vs RSRQ vs SINR (strictly separate!)
        assertEquals(SignalQuality.EXCELLENT, SignalIntelligence.classifyRsrp(-75))
        assertEquals(SignalQuality.POOR, SignalIntelligence.classifyRsrp(-115))
        assertEquals(SignalQuality.GOOD, SignalIntelligence.classifyRsrq(-12))
        assertEquals(SignalQuality.POOR, SignalIntelligence.classifyRsrq(-22))
        assertEquals(SignalQuality.EXCELLENT, SignalIntelligence.classifySinr(22))
        assertEquals(SignalQuality.POOR, SignalIntelligence.classifySinr(-3))

        val weakWifiInsights = SignalIntelligence.analyzeWifi(
            NetworkSnapshot(
                isOnline = true,
                isValidated = false,
                transport = NetworkTransport.WIFI,
                wifiConnected = true,
                wifiRssiDbm = -78
            )
        )
        assertTrue(weakWifiInsights.any { it.severity == InsightSeverity.CRITICAL && it.title.contains("weak") })
        assertTrue(weakWifiInsights.any { it.title.contains("without verified internet") })

        val lteWeakInsights = SignalIntelligence.analyzeCellular(
            NetworkSnapshot(
                isOnline = true,
                transport = NetworkTransport.CELLULAR,
                cellularGeneration = CellularGeneration.GEN_4G_LTE,
                lteRsrpDbm = -114,
                lteRsrqDb = -21
            )
        )
        assertTrue(lteWeakInsights.any { it.title.contains("LTE coverage is weak") })
        assertTrue(lteWeakInsights.any { it.title.contains("LTE signal quality is low") })
    }

    @Test
    fun signalHistoryStats_andCollector_aggregateWithoutExcessiveWrites() {
        assertFalse(SignalHistoryStatsCalculator.calculate(emptyList()).hasData)

        val stats = SignalHistoryStatsCalculator.calculate(listOf(-70, -60, -80, -62))
        assertTrue(stats.hasData)
        assertEquals(-62, stats.currentDbm)
        assertEquals(-60, stats.bestDbm)
        assertEquals(-80, stats.weakestDbm)
        assertEquals(-68.0, stats.averageDbm ?: 0.0, 0.01)
        assertEquals(20, stats.fluctuationRangeDb)

        val collector = SignalHistoryCollector(aggregationWindowMs = 30_000L)
        assertNull(
            collector.record(
                NetworkSnapshot(
                    transport = NetworkTransport.WIFI,
                    wifiConnected = true,
                    wifiRssiDbm = -50,
                    wifiFrequencyMhz = 5180,
                    wifiChannel = 36,
                    wifiLinkSpeedMbps = 866,
                    timestampMillis = 1_000L
                )
            )
        )
        assertNull(
            collector.record(
                NetworkSnapshot(
                    transport = NetworkTransport.WIFI,
                    wifiConnected = true,
                    wifiRssiDbm = -60,
                    wifiFrequencyMhz = 5180,
                    wifiChannel = 36,
                    wifiLinkSpeedMbps = 700,
                    timestampMillis = 15_000L
                )
            )
        )
        val flushed = collector.record(
            NetworkSnapshot(
                transport = NetworkTransport.WIFI,
                wifiConnected = true,
                wifiRssiDbm = -70,
                wifiFrequencyMhz = 5180,
                wifiChannel = 36,
                wifiLinkSpeedMbps = 534,
                timestampMillis = 32_000L
            )
        )
        assertNotNull(flushed)
        assertEquals("Wi-Fi", flushed!!.networkType)
        assertEquals(-60, flushed.wifiRssi)
        assertEquals(700, flushed.wifiLinkSpeed)
    }

    @Test
    fun roomMigration2To3_preservesExistingData_andSupportsSignalMeasurements() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile: File = context.getDatabasePath("test_han_migration_v2_v3.db")
        if (dbFile.exists()) dbFile.delete()
        dbFile.parentFile?.mkdirs()

        // Create v2 SQLite DB with legacy + Phase 1 tables and seed records
        val v2Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v2Db.execSQL(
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
        v2Db.execSQL("CREATE INDEX index_signal_diagnostics_timestamp ON signal_diagnostics (timestamp)")
        v2Db.execSQL("CREATE INDEX index_signal_diagnostics_networkType ON signal_diagnostics (networkType)")

        v2Db.execSQL(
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
        v2Db.execSQL("CREATE INDEX index_speed_tests_timestamp ON speed_tests (timestamp)")
        v2Db.execSQL("CREATE INDEX index_speed_tests_networkType ON speed_tests (networkType)")

        v2Db.execSQL(
            """
            CREATE TABLE network_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                timestamp INTEGER NOT NULL,
                eventType TEXT NOT NULL,
                previousNetworkType TEXT,
                currentNetworkType TEXT,
                description TEXT NOT NULL,
                sessionId INTEGER,
                previousState TEXT,
                currentState TEXT,
                duration INTEGER
            )
            """.trimIndent()
        )
        v2Db.execSQL("CREATE INDEX index_network_events_timestamp ON network_events (timestamp)")
        v2Db.execSQL("CREATE INDEX index_network_events_eventType ON network_events (eventType)")
        v2Db.execSQL("CREATE INDEX index_network_events_sessionId ON network_events (sessionId)")

        v2Db.execSQL(
            """
            CREATE TABLE network_monitoring_sessions (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                startTime INTEGER NOT NULL,
                endTime INTEGER,
                networkType TEXT NOT NULL,
                totalConnectedDuration INTEGER NOT NULL,
                totalDisconnectedDuration INTEGER NOT NULL,
                interruptionCount INTEGER NOT NULL,
                internetChangeCount INTEGER NOT NULL,
                longestConnectionDuration INTEGER NOT NULL,
                monitoringStatus TEXT NOT NULL
            )
            """.trimIndent()
        )
        v2Db.execSQL("CREATE INDEX index_network_monitoring_sessions_startTime ON network_monitoring_sessions (startTime)")
        v2Db.execSQL("CREATE INDEX index_network_monitoring_sessions_monitoringStatus ON network_monitoring_sessions (monitoringStatus)")

        v2Db.execSQL(
            """
            CREATE TABLE network_traffic_snapshots (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                timestamp INTEGER NOT NULL,
                downloadBytesPerSecond INTEGER NOT NULL,
                uploadBytesPerSecond INTEGER NOT NULL,
                appDownloadBytesPerSecond INTEGER,
                appUploadBytesPerSecond INTEGER,
                networkType TEXT,
                sessionId INTEGER
            )
            """.trimIndent()
        )
        v2Db.execSQL("CREATE INDEX index_network_traffic_snapshots_timestamp ON network_traffic_snapshots (timestamp)")
        v2Db.execSQL("CREATE INDEX index_network_traffic_snapshots_sessionId ON network_traffic_snapshots (sessionId)")

        v2Db.execSQL(
            """
            INSERT INTO network_monitoring_sessions (startTime, networkType, totalConnectedDuration, totalDisconnectedDuration, interruptionCount, internetChangeCount, longestConnectionDuration, monitoringStatus)
            VALUES (1700000000000, 'Wi-Fi', 60000, 0, 0, 0, 60000, 'STOPPED')
            """.trimIndent()
        )
        v2Db.version = 2
        v2Db.close()

        val migratedDb = Room.databaseBuilder(context, HanDatabase::class.java, dbFile.name)
            .addMigrations(HanDatabase.MIGRATION_1_2, HanDatabase.MIGRATION_2_3, HanDatabase.MIGRATION_3_4, HanDatabase.MIGRATION_4_5, HanDatabase.MIGRATION_5_6, HanDatabase.MIGRATION_6_7, HanDatabase.MIGRATION_7_8, HanDatabase.MIGRATION_8_9, HanDatabase.MIGRATION_9_10, HanDatabase.MIGRATION_10_11)
            .allowMainThreadQueries()
            .build()

        try {
            val sessions = migratedDb.networkMonitoringSessionDao().observeAll().first()
            assertEquals(1, sessions.size)
            assertEquals("Wi-Fi", sessions.first().networkType)

            migratedDb.signalMeasurementDao().insert(
                SignalMeasurementEntity(
                    timestamp = 1700000050000L,
                    networkType = "Mobile Data",
                    signalDbm = -95,
                    cellularTechnology = "5G NSA",
                    lteRsrp = -96,
                    lteRsrq = -11,
                    lteRssnr = 15,
                    nrSsRsrp = -92,
                    nrSsRsrq = -10,
                    nrSsSinr = 18
                )
            )
            val measurements = migratedDb.signalMeasurementDao().observeRecent(10).first()
            assertEquals(1, measurements.size)
            assertEquals(-92, measurements.first().nrSsRsrp)
            assertEquals("5G NSA", measurements.first().cellularTechnology)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }
}
