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
        SignalMeasurementEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class HanDatabase : RoomDatabase() {
    abstract fun signalDiagnosticDao(): SignalDiagnosticDao
    abstract fun speedTestDao(): SpeedTestDao
    abstract fun networkEventDao(): NetworkEventDao
    abstract fun networkMonitoringSessionDao(): NetworkMonitoringSessionDao
    abstract fun networkTrafficSnapshotDao(): NetworkTrafficSnapshotDao
    abstract fun signalMeasurementDao(): SignalMeasurementDao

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

        @Volatile
        private var INSTANCE: HanDatabase? = null

        fun getInstance(context: Context): HanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HanDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
