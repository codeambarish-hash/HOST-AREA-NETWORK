package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.HanExportManager
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.NetworkHealthReportEntity
import com.example.data.local.room.SavedLocationEntity
import com.example.data.local.room.SignalMeasurementEntity
import com.example.production.AuditStatus
import com.example.production.BatteryPolicyManager
import com.example.production.DataMaintenanceManager
import com.example.production.DataRetentionRepository
import com.example.production.ProductionAuditProvider
import com.example.production.RetentionWindow
import com.example.production.SecurityInputValidator
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanPhase10ProductionTest {

    private lateinit var context: Context
    private lateinit var db: HanDatabase
    private lateinit var retentionRepo: DataRetentionRepository
    private lateinit var maintenanceManager: DataMaintenanceManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, HanDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        retentionRepo = DataRetentionRepository(context)
        maintenanceManager = DataMaintenanceManager(db, retentionRepo)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun validator_acceptsSafeHostsAndRejectsUnsafeInputs() {
        assertEquals("1.1.1.1", SecurityInputValidator.validateHostOrIp(" 1.1.1.1 "))
        assertEquals("dns.google", SecurityInputValidator.validateHostOrIp("dns.google"))
        assertNull(SecurityInputValidator.validateHostOrIp(""))
        assertNull(SecurityInputValidator.validateHostOrIp("-flag"))
        assertNull(SecurityInputValidator.validateHostOrIp("bad..host"))
        assertNull(SecurityInputValidator.validateHostOrIp("host;rm -rf /"))
        assertNull(SecurityInputValidator.validateHostOrIp("https://example.com"))
    }

    @Test
    fun validator_guardsImportPayloadSize() {
        assertTrue(SecurityInputValidator.validateImportPayloadSize("").isFailure)
        assertTrue(SecurityInputValidator.validateImportPayloadSize("   ").isFailure)
        assertTrue(SecurityInputValidator.validateImportPayloadSize("{\"ok\":true}").isSuccess)

        val oversized = "a".repeat(SecurityInputValidator.MAX_IMPORT_BYTES + 1)
        assertTrue(SecurityInputValidator.validateImportPayloadSize(oversized).isFailure)
    }

    @Test
    fun csvSanitizer_blocksFormulaTriggersButPreservesNegativeNumbers() {
        assertEquals("'=SUM(A1:A2)", SecurityInputValidator.sanitizeCsvCell("=SUM(A1:A2)"))
        assertEquals("'+cmd", SecurityInputValidator.sanitizeCsvCell("+cmd"))
        assertEquals("'@foo", SecurityInputValidator.sanitizeCsvCell("@foo"))
        assertEquals("'-not-a-number", SecurityInputValidator.sanitizeCsvCell("-not-a-number"))

        // Real signal/metric numbers stay unprefixed
        assertEquals("-65", SecurityInputValidator.sanitizeCsvCell("-65"))
        assertEquals("-12.5", SecurityInputValidator.sanitizeCsvCell("-12.5"))

        // HanExportManager delegates to the same guard
        assertEquals("'=1+1", HanExportManager.escapeCsvCell("=1+1"))
        assertEquals("-72", HanExportManager.escapeCsvCell("-72"))
    }

    @Test
    fun validator_redactsIpAndMacIdentifiers() {
        val raw = "Gateway 192.168.1.1 BSSID AA:BB:CC:DD:EE:FF Local 10.0.0.42"
        val redacted = SecurityInputValidator.redactSensitiveText(raw)
        assertFalse(redacted.contains("192.168.1.1"))
        assertFalse(redacted.contains("10.0.0.42"))
        assertFalse(redacted.contains("AA:BB:CC:DD:EE:FF"))
        assertTrue(redacted.contains("[REDACTED-IP]"))
        assertTrue(redacted.contains("[REDACTED-MAC]"))
    }

    @Test
    fun batteryPolicy_adaptsAcrossAllModes() {
        val saver = BatteryPolicyManager.computePolicy(
            batteryPercent = 55,
            isCharging = false,
            isPowerSaveMode = true,
            adaptiveEnabled = true
        )
        assertEquals("Battery Saver Active", saver.modeLabel)
        assertEquals(60, saver.recommendedWorkIntervalMin)

        val critical = BatteryPolicyManager.computePolicy(
            batteryPercent = 12,
            isCharging = false,
            isPowerSaveMode = false,
            adaptiveEnabled = true
        )
        assertEquals("Critical Low Battery", critical.modeLabel)
        assertEquals(180, critical.recommendedBackgroundSec)

        val eco = BatteryPolicyManager.computePolicy(
            batteryPercent = 25,
            isCharging = false,
            isPowerSaveMode = false,
            adaptiveEnabled = true
        )
        assertEquals("Low Battery Eco", eco.modeLabel)
        assertEquals(60, eco.recommendedBackgroundSec)

        val charging = BatteryPolicyManager.computePolicy(
            batteryPercent = 80,
            isCharging = true,
            isPowerSaveMode = false,
            adaptiveEnabled = true
        )
        assertEquals("Charging", charging.modeLabel)
        assertEquals(1, charging.recommendedForegroundSec)

        val balanced = BatteryPolicyManager.computePolicy(
            batteryPercent = 70,
            isCharging = false,
            isPowerSaveMode = false,
            adaptiveEnabled = true
        )
        assertEquals("Balanced", balanced.modeLabel)

        val adaptiveOff = BatteryPolicyManager.computePolicy(
            batteryPercent = 10,
            isCharging = false,
            isPowerSaveMode = true,
            adaptiveEnabled = false
        )
        assertEquals("Fixed (Adaptive Off)", adaptiveOff.modeLabel)
    }

    @Test
    fun maintenance_inspectsIntegrityAndCleansOnlyExpiredTimeSeriesRows() = runBlocking {
        val now = 1_700_000_000_000L
        val oldTs = now - (45L * 24L * 60L * 60L * 1000L) // 45 days ago
        val recentTs = now - (5L * 24L * 60L * 60L * 1000L) // 5 days ago

        db.signalMeasurementDao().insert(
            SignalMeasurementEntity(timestamp = oldTs, networkType = "WIFI", signalDbm = -70, wifiRssi = -70)
        )
        db.signalMeasurementDao().insert(
            SignalMeasurementEntity(timestamp = recentTs, networkType = "WIFI", signalDbm = -58, wifiRssi = -58)
        )
        db.networkHealthReportDao().insert(
            NetworkHealthReportEntity(timestamp = oldTs, networkType = "WIFI", healthScore = 60, statusLabel = "Fair")
        )
        db.networkHealthReportDao().insert(
            NetworkHealthReportEntity(timestamp = recentTs, networkType = "WIFI", healthScore = 92, statusLabel = "Excellent")
        )
        db.savedLocationDao().insert(
            SavedLocationEntity(name = "Living Room", category = "ROOM", createdAt = oldTs, updatedAt = oldTs)
        )

        val before = maintenanceManager.inspectDatabase()
        assertTrue(before.integrityPassed)
        assertEquals(5, before.totalRows)

        val deleted = maintenanceManager.cleanupExpiredRecords(RetentionWindow.DAYS_30, nowMillis = now)
        assertEquals(2, deleted)

        val after = maintenanceManager.inspectDatabase()
        assertTrue(after.integrityPassed)
        assertEquals(3, after.totalRows)
        assertNotNull(after.lastCleanupMillis)
        assertEquals(2, after.lastDeletedCount)

        // Saved Locations must never be pruned by time-series cleanup
        val savedLocationsCount = after.tableStats.first { it.tableName == "saved_locations" }.rowCount
        assertEquals(1, savedLocationsCount)
    }

    @Test
    fun auditProvider_classifiesWebAsNotSupportedAndSigningAsNeedsImprovement() {
        val audit = ProductionAuditProvider.buildPhaseAudit()
        val web = audit.first { it.feature.contains("Web", ignoreCase = true) }
        val signing = audit.first { it.feature.contains("Signing", ignoreCase = true) }
        val phase10 = audit.first { it.phase == "Phase 10" }

        assertEquals(AuditStatus.NOT_SUPPORTED, web.status)
        assertEquals(AuditStatus.NEEDS_IMPROVEMENT, signing.status)
        assertEquals(AuditStatus.COMPLETED, phase10.status)
    }
}
