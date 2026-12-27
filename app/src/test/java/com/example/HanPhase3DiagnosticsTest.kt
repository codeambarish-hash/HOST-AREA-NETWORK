package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NetworkTransport
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticEntity
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.LatencyDiagnosticEntity
import com.example.data.telemetry.NetworkSnapshot
import com.example.diagnostics.DiagnosticHealthClassification
import com.example.diagnostics.DnsDiagnosticsRunner
import com.example.diagnostics.DnsQueryResult
import com.example.diagnostics.GatewayDiagnosticResult
import com.example.diagnostics.HttpsDiagnosticResult
import com.example.diagnostics.HttpsDiagnosticsRunner
import com.example.diagnostics.InternetConnectivityAnalyzer
import com.example.diagnostics.InternetDiagnosticState
import com.example.diagnostics.LatencyJitterLossEngine
import com.example.diagnostics.LatencySample
import com.example.diagnostics.NetworkHealthReportBuilder
import com.example.diagnostics.ProbeMethod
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
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanPhase3DiagnosticsTest {

    @Test
    fun dnsPacket_encodesQuery_andParsesIpv4AndIpv6Answers_withCompressionPointer() {
        val query = DnsDiagnosticsRunner.buildDnsQueryPacket("dns.google", 0x1234, DnsDiagnosticsRunner.QTYPE_A)
        assertNotNull(query)
        assertEquals(0x12.toByte(), query!![0])
        assertEquals(0x34.toByte(), query[1])

        // Build synthetic RFC 1035 response containing A (8.8.8.8) and AAAA (2001:4860:4860::8888)
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0, 1, 0, 2, 0, 0, 0, 0))
        // Question: dns.google QTYPE=A QCLASS=IN
        out.write(byteArrayOf(3, 'd'.code.toByte(), 'n'.code.toByte(), 's'.code.toByte()))
        out.write(byteArrayOf(6, 'g'.code.toByte(), 'o'.code.toByte(), 'o'.code.toByte(), 'g'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(), 0))
        out.write(byteArrayOf(0, 1, 0, 1))
        // Answer 1: compressed name 0xC00C, A, IN, TTL=60, len=4, 8.8.8.8
        out.write(byteArrayOf(0xC0.toByte(), 0x0C, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 8, 8, 8, 8))
        // Answer 2: compressed name 0xC00C, AAAA, IN, TTL=60, len=16, 2001:4860:4860::8888
        out.write(byteArrayOf(0xC0.toByte(), 0x0C, 0, 28, 0, 1, 0, 0, 0, 60, 0, 16))
        out.write(
            byteArrayOf(
                0x20, 0x01, 0x48, 0x60, 0x48, 0x60, 0, 0,
                0, 0, 0, 0, 0, 0, 0x88.toByte(), 0x88.toByte()
            )
        )

        val parsed = DnsDiagnosticsRunner.parseDnsResponsePacket(out.toByteArray(), 0x1234)
        assertNotNull(parsed)
        assertEquals(0, parsed!!.rcode)
        assertFalse(parsed.truncated)
        assertEquals(2, parsed.addresses.size)
        assertTrue(parsed.addresses.contains("8.8.8.8"))
        assertTrue(parsed.addresses.any { it.contains("2001:4860:4860") })

        // Wrong transaction ID rejected
        assertNull(DnsDiagnosticsRunner.parseDnsResponsePacket(out.toByteArray(), 0x9999))
    }

    @Test
    fun latencyJitterAndReliability_excludeFailedSamples_andNeverFakeZeroJitter() {
        val singleValid = listOf(
            LatencySample(1, "1.1.1.1", ProbeMethod.TCP_443, 20.0, true),
            LatencySample(2, "1.1.1.1", ProbeMethod.TCP_443, null, false)
        )
        val jitterSingle = LatencyJitterLossEngine.buildJitterResult(singleValid)
        assertTrue(jitterSingle.isInsufficientData)
        assertNull(jitterSingle.averageJitterMs)

        val samples = listOf(
            LatencySample(1, "1.1.1.1", ProbeMethod.TCP_443, 10.0, true),
            LatencySample(2, "1.1.1.1", ProbeMethod.TCP_443, null, false),
            LatencySample(3, "1.1.1.1", ProbeMethod.TCP_443, 20.0, true),
            LatencySample(4, "1.1.1.1", ProbeMethod.TCP_443, 50.0, true)
        )
        val latency = LatencyJitterLossEngine.buildLatencyResult("1.1.1.1", ProbeMethod.TCP_443, samples)
        assertEquals(4, latency.totalAttempts)
        assertEquals(3, latency.successCount)
        assertEquals(1, latency.failedCount)
        assertEquals(10.0, latency.minMs ?: 0.0, 0.01)
        assertEquals(50.0, latency.maxMs ?: 0.0, 0.01)
        assertEquals(80.0 / 3.0, latency.avgMs ?: 0.0, 0.01)

        // Consecutive valid diffs: |20 - 10| = 10, |50 - 20| = 30 => avg 20.0
        val jitter = LatencyJitterLossEngine.buildJitterResult(samples)
        assertFalse(jitter.isInsufficientData)
        assertEquals(20.0, jitter.averageJitterMs ?: 0.0, 0.01)
        assertEquals(10.0, jitter.minVariationMs ?: 0.0, 0.01)
        assertEquals(30.0, jitter.maxVariationMs ?: 0.0, 0.01)

        // TCP must be labeled "Probe failure rate", ICMP labeled "Packet loss"
        val tcpRel = LatencyJitterLossEngine.buildProbeReliabilityResult(ProbeMethod.TCP_443, samples)
        assertEquals("Probe failure rate", tcpRel.label)
        assertEquals(25.0, tcpRel.failureRatePercent ?: 0.0, 0.01)

        val icmpRel = LatencyJitterLossEngine.buildProbeReliabilityResult(ProbeMethod.ICMP, samples)
        assertEquals("Packet loss", icmpRel.label)
    }

    @Test
    fun internetConnectivityAnalyzer_distinguishesWifiNoInternet_dns_https_timeout_andRestored() {
        val offline = InternetConnectivityAnalyzer.analyze(NetworkSnapshot())
        assertEquals(InternetDiagnosticState.NO_ACTIVE_NETWORK, offline.state)

        val wifiNoInternet = InternetConnectivityAnalyzer.analyze(
            NetworkSnapshot(transport = NetworkTransport.WIFI, wifiConnected = true, isOnline = true, isValidated = false)
        )
        assertEquals(InternetDiagnosticState.CONNECTED_WITHOUT_INTERNET, wifiNoInternet.state)

        val dnsFail = InternetConnectivityAnalyzer.analyze(
            snapshot = NetworkSnapshot(transport = NetworkTransport.WIFI, wifiConnected = true, isOnline = true, isValidated = true),
            dnsResult = DnsQueryResult("8.8.8.8", "Google", "dns.google", false, null, emptyList(), "SERVFAIL")
        )
        assertEquals(InternetDiagnosticState.DNS_RESOLUTION_FAILURE, dnsFail.state)

        val dnsTimeout = InternetConnectivityAnalyzer.analyze(
            snapshot = NetworkSnapshot(transport = NetworkTransport.WIFI, wifiConnected = true, isOnline = true, isValidated = true),
            dnsResult = DnsQueryResult("8.8.8.8", "Google", "dns.google", false, null, emptyList(), "Timeout", timedOut = true)
        )
        assertEquals(InternetDiagnosticState.CONNECTION_TIMEOUT, dnsTimeout.state)

        val httpsFail = InternetConnectivityAnalyzer.analyze(
            snapshot = NetworkSnapshot(transport = NetworkTransport.CELLULAR, cellularAvailable = true, isOnline = true, isValidated = true),
            httpsResult = HttpsDiagnosticResult("https://example.com", false, null, 20.0, null, null, null, null, errorMessage = "TLS error")
        )
        assertEquals(InternetDiagnosticState.HTTPS_CONNECTION_FAILURE, httpsFail.state)

        val restored = InternetConnectivityAnalyzer.analyze(
            snapshot = NetworkSnapshot(transport = NetworkTransport.WIFI, wifiConnected = true, isOnline = true, isValidated = true),
            wasPreviouslyOffline = true
        )
        assertEquals(InternetDiagnosticState.NETWORK_RESTORED, restored.state)
    }

    @Test
    fun httpsUrlNormalization_blocksPlaintextHttp() {
        assertNull(HttpsDiagnosticsRunner.normalizeHttpsUrl("http://example.com"))
        assertEquals("https://example.com", HttpsDiagnosticsRunner.normalizeHttpsUrl("example.com"))
        assertEquals("https://www.google.com/generate_204", HttpsDiagnosticsRunner.normalizeHttpsUrl("https://www.google.com/generate_204"))
    }

    @Test
    fun healthReportBuilder_marksIncompleteWhenInterrupted_andHealthyWhenAllPass() {
        val internetOk = InternetConnectivityAnalyzer.analyze(
            NetworkSnapshot(transport = NetworkTransport.WIFI, wifiConnected = true, isOnline = true, isValidated = true)
        )
        val dnsOk = DnsQueryResult("System", "System DNS", "dns.google", true, 18L, listOf("8.8.8.8"))
        val samples = listOf(
            LatencySample(1, "1.1.1.1", ProbeMethod.TCP_443, 18.0, true),
            LatencySample(2, "1.1.1.1", ProbeMethod.TCP_443, 21.0, true),
            LatencySample(3, "1.1.1.1", ProbeMethod.TCP_443, 20.0, true)
        )
        val lat = LatencyJitterLossEngine.buildLatencyResult("1.1.1.1", ProbeMethod.TCP_443, samples)
        val jit = LatencyJitterLossEngine.buildJitterResult(samples)
        val rel = LatencyJitterLossEngine.buildProbeReliabilityResult(ProbeMethod.TCP_443, samples)
        val gw = GatewayDiagnosticResult("wlan0", "192.168.1.5", null, "192.168.1.1", true, 2.5, ProbeMethod.TCP_80, "Reachable", "OK")
        val httpsOk = HttpsDiagnosticResult("https://www.google.com/generate_204", true, 204, 15.0, 28.0, 52.0, "TLSv1.3", "TLS_AES_128_GCM_SHA256")

        val healthy = NetworkHealthReportBuilder.build("Wi-Fi", internetOk, dnsOk, lat, jit, rel, gw, httpsOk)
        assertEquals(DiagnosticHealthClassification.HEALTHY, healthy.classification)

        val interrupted = NetworkHealthReportBuilder.build("Wi-Fi", internetOk, dnsOk, null, null, null, null, null, interrupted = true)
        assertEquals(DiagnosticHealthClassification.INCOMPLETE_TEST, interrupted.classification)
        assertTrue(interrupted.interrupted)
    }

    @Test
    fun roomMigration3To4_preservesV3Data_andPersistsPhase3DiagnosticTables() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile: File = context.getDatabasePath("test_han_migration_v3_v4.db")
        if (dbFile.exists()) dbFile.delete()
        dbFile.parentFile?.mkdirs()

        val v3Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v3Db.execSQL(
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
        v3Db.execSQL("CREATE INDEX index_signal_diagnostics_timestamp ON signal_diagnostics (timestamp)")
        v3Db.execSQL("CREATE INDEX index_signal_diagnostics_networkType ON signal_diagnostics (networkType)")
        v3Db.execSQL(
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
        v3Db.execSQL("CREATE INDEX index_speed_tests_timestamp ON speed_tests (timestamp)")
        v3Db.execSQL("CREATE INDEX index_speed_tests_networkType ON speed_tests (networkType)")
        v3Db.execSQL(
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
        v3Db.execSQL("CREATE INDEX index_network_events_timestamp ON network_events (timestamp)")
        v3Db.execSQL("CREATE INDEX index_network_events_eventType ON network_events (eventType)")
        v3Db.execSQL("CREATE INDEX index_network_events_sessionId ON network_events (sessionId)")
        v3Db.execSQL(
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
        v3Db.execSQL("CREATE INDEX index_network_monitoring_sessions_startTime ON network_monitoring_sessions (startTime)")
        v3Db.execSQL("CREATE INDEX index_network_monitoring_sessions_monitoringStatus ON network_monitoring_sessions (monitoringStatus)")
        v3Db.execSQL(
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
        v3Db.execSQL("CREATE INDEX index_network_traffic_snapshots_timestamp ON network_traffic_snapshots (timestamp)")
        v3Db.execSQL("CREATE INDEX index_network_traffic_snapshots_sessionId ON network_traffic_snapshots (sessionId)")
        v3Db.execSQL(
            """
            CREATE TABLE signal_measurements (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                timestamp INTEGER NOT NULL,
                networkType TEXT NOT NULL,
                signalDbm INTEGER,
                wifiRssi INTEGER,
                wifiFrequency INTEGER,
                wifiChannel INTEGER,
                wifiLinkSpeed INTEGER,
                cellularTechnology TEXT,
                lteRsrp INTEGER,
                lteRsrq INTEGER,
                lteRssnr INTEGER,
                nrSsRsrp INTEGER,
                nrSsRsrq INTEGER,
                nrSsSinr INTEGER
            )
            """.trimIndent()
        )
        v3Db.execSQL("CREATE INDEX index_signal_measurements_timestamp ON signal_measurements (timestamp)")
        v3Db.execSQL("CREATE INDEX index_signal_measurements_networkType ON signal_measurements (networkType)")
        v3Db.execSQL(
            "INSERT INTO signal_measurements (timestamp, networkType, signalDbm, wifiRssi) VALUES (1700000000000, 'Wi-Fi', -58, -58)"
        )
        v3Db.version = 3
        v3Db.close()

        val migratedDb = Room.databaseBuilder(context, HanDatabase::class.java, dbFile.name)
            .addMigrations(HanDatabase.MIGRATION_1_2, HanDatabase.MIGRATION_2_3, HanDatabase.MIGRATION_3_4, HanDatabase.MIGRATION_4_5, HanDatabase.MIGRATION_5_6, HanDatabase.MIGRATION_6_7, HanDatabase.MIGRATION_7_8, HanDatabase.MIGRATION_8_9, HanDatabase.MIGRATION_9_10, HanDatabase.MIGRATION_10_11)
            .allowMainThreadQueries()
            .build()

        try {
            val prev = migratedDb.signalMeasurementDao().observeRecent(10).first()
            assertEquals(1, prev.size)
            assertEquals(-58, prev.first().wifiRssi)

            val sessionId = migratedDb.diagnosticSessionDao().insert(
                DiagnosticSessionEntity(
                    timestamp = 1700000100000L,
                    networkType = "Wi-Fi",
                    internetStatus = "Internet Available",
                    overallStatus = "Healthy",
                    averageLatency = 21.4,
                    averageJitter = 3.2,
                    packetLossOrProbeFailureRate = 0.0,
                    probeMethodLabel = "Probe failure rate",
                    dnsStatus = "OK (18 ms)",
                    gatewayStatus = "Reachable",
                    httpsStatus = "HTTP 204",
                    summary = "Healthy on Wi-Fi"
                )
            )
            migratedDb.dnsDiagnosticDao().insertAll(
                listOf(
                    DnsDiagnosticEntity(
                        sessionId = sessionId,
                        resolverAddress = "1.1.1.1",
                        domain = "dns.google",
                        responseTime = 18L,
                        resolvedAddress = "8.8.8.8",
                        success = true,
                        timestamp = 1700000100000L
                    )
                )
            )
            migratedDb.latencyDiagnosticDao().insertAll(
                listOf(
                    LatencyDiagnosticEntity(
                        sessionId = sessionId,
                        destination = "1.1.1.1",
                        probeMethod = "TCP Connect (443)",
                        latency = 21.4,
                        success = true,
                        timestamp = 1700000100000L
                    )
                )
            )

            assertEquals(1, migratedDb.diagnosticSessionDao().observeRecent(10).first().size)
            assertEquals(1, migratedDb.dnsDiagnosticDao().getBySession(sessionId).size)
            assertEquals(1, migratedDb.latencyDiagnosticDao().getBySession(sessionId).size)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }
}
