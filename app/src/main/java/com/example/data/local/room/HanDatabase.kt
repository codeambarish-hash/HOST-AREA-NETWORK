package com.example.data.local.room

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SignalDiagnosticEntity::class,
        SpeedTestEntity::class,
        NetworkEventEntity::class,
        NetworkMonitoringSessionEntity::class,
        NetworkTrafficSnapshotEntity::class,
        SignalMeasurementEntity::class,
        DiagnosticSessionEntity::class,
        DnsDiagnosticEntity::class,
        LatencyDiagnosticEntity::class,
        NetworkInsightEntity::class,
        NetworkAnomalyEntity::class,
        NetworkRecommendationEntity::class,
        SavedLocationEntity::class,
        FloorPlanEntity::class,
        MeasurementPointEntity::class,
        LocationMeasurementEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class HanDatabase : RoomDatabase() {
    abstract fun signalDiagnosticDao(): SignalDiagnosticDao
    abstract fun speedTestDao(): SpeedTestDao
    abstract fun networkEventDao(): NetworkEventDao
    abstract fun networkMonitoringSessionDao(): NetworkMonitoringSessionDao
    abstract fun networkTrafficSnapshotDao(): NetworkTrafficSnapshotDao
    abstract fun signalMeasurementDao(): SignalMeasurementDao
    abstract fun diagnosticSessionDao(): DiagnosticSessionDao
    abstract fun dnsDiagnosticDao(): DnsDiagnosticDao
    abstract fun latencyDiagnosticDao(): LatencyDiagnosticDao
    abstract fun networkInsightDao(): NetworkInsightDao
    abstract fun networkAnomalyDao(): NetworkAnomalyDao
    abstract fun networkRecommendationDao(): NetworkRecommendationDao
    abstract fun savedLocationDao(): SavedLocationDao
    abstract fun floorPlanDao(): FloorPlanDao
    abstract fun measurementPointDao(): MeasurementPointDao
    abstract fun locationMeasurementDao(): LocationMeasurementDao

    companion object {
        private const val DATABASE_NAME = "han_local_diagnostics.db"

        /**
         * Non-destructive migration from v1 to v2:
         * - Preserves all existing signal_diagnostics, speed_tests, and network_events rows.
         * - Adds nullable Phase 1 event columns (sessionId, previousState, currentState, duration) + index.
         * - Creates network_monitoring_sessions and network_traffic_snapshots with indexes.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE network_events ADD COLUMN sessionId INTEGER")
                db.execSQL("ALTER TABLE network_events ADD COLUMN previousState TEXT")
                db.execSQL("ALTER TABLE network_events ADD COLUMN currentState TEXT")
                db.execSQL("ALTER TABLE network_events ADD COLUMN duration INTEGER")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_network_events_sessionId " +
                        "ON network_events (sessionId)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS network_monitoring_sessions (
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
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_network_monitoring_sessions_startTime " +
                        "ON network_monitoring_sessions (startTime)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_network_monitoring_sessions_monitoringStatus " +
                        "ON network_monitoring_sessions (monitoringStatus)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS network_traffic_snapshots (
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
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_network_traffic_snapshots_timestamp " +
                        "ON network_traffic_snapshots (timestamp)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_network_traffic_snapshots_sessionId " +
                        "ON network_traffic_snapshots (sessionId)"
                )
            }
        }

        /**
         * Non-destructive migration from v2 to v3:
         * - Preserves all v1 & v2 records intact.
         * - Adds signal_measurements table with timestamp and networkType indexes.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS signal_measurements (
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
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_signal_measurements_timestamp " +
                        "ON signal_measurements (timestamp)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_signal_measurements_networkType " +
                        "ON signal_measurements (networkType)"
                )
            }
        }

        /**
         * Non-destructive migration from v3 to v4:
         * - Preserves all v1, v2, and v3 records intact.
         * - Adds diagnostic_sessions, dns_diagnostics, and latency_diagnostics tables with indexes.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS diagnostic_sessions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        networkType TEXT NOT NULL,
                        internetStatus TEXT NOT NULL,
                        overallStatus TEXT NOT NULL,
                        averageLatency REAL,
                        averageJitter REAL,
                        packetLossOrProbeFailureRate REAL,
                        probeMethodLabel TEXT,
                        dnsStatus TEXT,
                        gatewayStatus TEXT,
                        httpsStatus TEXT,
                        summary TEXT NOT NULL,
                        interrupted INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_diagnostic_sessions_timestamp " +
                        "ON diagnostic_sessions (timestamp)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_diagnostic_sessions_networkType " +
                        "ON diagnostic_sessions (networkType)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_diagnostic_sessions_overallStatus " +
                        "ON diagnostic_sessions (overallStatus)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS dns_diagnostics (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sessionId INTEGER NOT NULL,
                        resolverAddress TEXT NOT NULL,
                        domain TEXT NOT NULL,
                        responseTime INTEGER,
                        resolvedAddress TEXT,
                        success INTEGER NOT NULL,
                        errorMessage TEXT,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_dns_diagnostics_sessionId " +
                        "ON dns_diagnostics (sessionId)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_dns_diagnostics_timestamp " +
                        "ON dns_diagnostics (timestamp)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS latency_diagnostics (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sessionId INTEGER NOT NULL,
                        destination TEXT NOT NULL,
                        probeMethod TEXT NOT NULL,
                        latency REAL,
                        success INTEGER NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_latency_diagnostics_sessionId " +
                        "ON latency_diagnostics (sessionId)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_latency_diagnostics_timestamp " +
                        "ON latency_diagnostics (timestamp)"
                )
            }
        }

        /**
         * Non-destructive migration from v4 to v5:
         * - Preserves all v1, v2, v3, and v4 records intact.
         * - Adds network_insights, network_anomalies, and network_recommendations tables with indexes.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS network_insights (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        insightKey TEXT NOT NULL,
                        insightType TEXT NOT NULL,
                        title TEXT NOT NULL,
                        description TEXT NOT NULL,
                        evidence TEXT NOT NULL,
                        severity TEXT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        relatedMetric TEXT,
                        sampleCount INTEGER NOT NULL,
                        dismissed INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_insights_timestamp ON network_insights (timestamp)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_insights_insightType ON network_insights (insightType)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_insights_insightKey ON network_insights (insightKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_insights_dismissed ON network_insights (dismissed)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS network_anomalies (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        anomalyKey TEXT NOT NULL,
                        metricType TEXT NOT NULL,
                        previousValue REAL,
                        currentValue REAL NOT NULL,
                        baselineValue REAL NOT NULL,
                        deviation REAL NOT NULL,
                        severity TEXT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        explanation TEXT NOT NULL,
                        dismissed INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_anomalies_timestamp ON network_anomalies (timestamp)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_anomalies_metricType ON network_anomalies (metricType)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_anomalies_anomalyKey ON network_anomalies (anomalyKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_anomalies_dismissed ON network_anomalies (dismissed)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS network_recommendations (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        recommendationType TEXT NOT NULL,
                        dedupKey TEXT NOT NULL,
                        title TEXT NOT NULL,
                        description TEXT NOT NULL,
                        evidence TEXT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        dismissed INTEGER NOT NULL,
                        relatedAnomalyId INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_recommendations_timestamp ON network_recommendations (timestamp)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_recommendations_recommendationType ON network_recommendations (recommendationType)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_recommendations_dedupKey ON network_recommendations (dedupKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_network_recommendations_dismissed ON network_recommendations (dismissed)")
            }
        }

        /**
         * Non-destructive migration from v5 to v6:
         * - Preserves all Phase 1-4 records intact.
         * - Adds saved_locations, floor_plans, measurement_points, and location_measurements with indexes.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS saved_locations (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        parentLocationId INTEGER,
                        category TEXT NOT NULL,
                        description TEXT,
                        buildingName TEXT,
                        floorName TEXT,
                        roomName TEXT,
                        latitude REAL,
                        longitude REAL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_locations_parentLocationId ON saved_locations (parentLocationId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_locations_category ON saved_locations (category)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_locations_updatedAt ON saved_locations (updatedAt)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS floor_plans (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        buildingLocationId INTEGER,
                        floorName TEXT NOT NULL,
                        name TEXT NOT NULL,
                        imagePath TEXT,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_floor_plans_buildingLocationId ON floor_plans (buildingLocationId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_floor_plans_updatedAt ON floor_plans (updatedAt)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS measurement_points (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        floorPlanId INTEGER NOT NULL,
                        locationId INTEGER,
                        label TEXT NOT NULL,
                        normalizedX REAL NOT NULL,
                        normalizedY REAL NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_measurement_points_floorPlanId ON measurement_points (floorPlanId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_measurement_points_locationId ON measurement_points (locationId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS location_measurements (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        locationId INTEGER,
                        measurementTimestamp INTEGER NOT NULL,
                        networkType TEXT NOT NULL,
                        downloadSpeed REAL,
                        uploadSpeed REAL,
                        latency REAL,
                        jitter REAL,
                        probeFailureRate REAL,
                        wifiRssi INTEGER,
                        wifiFrequency INTEGER,
                        wifiChannel INTEGER,
                        cellularDbm INTEGER,
                        cellularMetricLabel TEXT,
                        stability TEXT,
                        internetAvailable INTEGER,
                        measurementMethod TEXT NOT NULL,
                        sourceDiagnosticId INTEGER,
                        latitude REAL,
                        longitude REAL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_location_measurements_locationId ON location_measurements (locationId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_location_measurements_measurementTimestamp ON location_measurements (measurementTimestamp)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_location_measurements_networkType ON location_measurements (networkType)")
            }
        }

        @Volatile
        private var INSTANCE: HanDatabase? = null

        fun getInstance(context: Context): HanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HanDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
