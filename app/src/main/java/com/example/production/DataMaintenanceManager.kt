package com.example.production

import com.example.data.local.room.HanDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Local database consistency verifier and user-controlled historical data retention manager.
 * Never deletes user data silently unless auto-cleanup is explicitly enabled by the user.
 */
class DataMaintenanceManager(
    private val database: HanDatabase,
    private val retentionRepo: DataRetentionRepository
) {
    private val monitoredTables = listOf(
        "signal_diagnostics" to "Signal Diagnostics",
        "speed_tests" to "Speed Tests",
        "network_events" to "Network Events",
        "network_traffic_snapshots" to "Traffic Snapshots",
        "signal_measurements" to "Signal History",
        "diagnostic_sessions" to "Diagnostic Sessions",
        "network_alerts" to "Smart Alerts",
        "network_usage_buckets" to "Usage Buckets",
        "network_health_reports" to "Health Reports",
        "saved_locations" to "Saved Locations"
    )

    suspend fun inspectDatabase(): DatabaseMaintenanceReport = withContext(Dispatchers.IO) {
        val db = database.openHelper.readableDatabase
        val stats = mutableListOf<DatabaseTableStats>()
        var total = 0

        for ((table, label) in monitoredTables) {
            val count = runCatching {
                db.query("SELECT COUNT(*) FROM `$table`").use { c ->
                    if (c.moveToFirst()) c.getInt(0) else 0
                }
            }.getOrDefault(0)
            stats += DatabaseTableStats(tableName = table, displayName = label, rowCount = count)
            total += count
        }

        val (ok, msg) = runCatching {
            db.query("PRAGMA integrity_check").use { c ->
                val result = if (c.moveToFirst()) c.getString(0) else "unknown"
                (result.equals("ok", ignoreCase = true)) to
                    if (result.equals("ok", ignoreCase = true)) "Integrity check passed (ok)" else "Issue: $result"
            }
        }.getOrElse { err ->
            false to "Check failed: ${err.message ?: "database error"}"
        }

        DatabaseMaintenanceReport(
            integrityPassed = ok,
            integrityMessage = msg,
            totalRows = total,
            tableStats = stats,
            lastCleanupMillis = retentionRepo.lastCleanupMillis.takeIf { it > 0L },
            lastDeletedCount = retentionRepo.lastDeletedCount,
            checkedAtMillis = System.currentTimeMillis()
        )
    }

    /**
     * Deletes outdated records strictly older than [retentionWindow] across time-series tables.
     * Preserves Saved Locations, Floor Plans, and Measurement Points.
     * Returns total rows removed.
     */
    suspend fun cleanupExpiredRecords(
        retentionWindow: RetentionWindow,
        nowMillis: Long = System.currentTimeMillis()
    ): Int = withContext(Dispatchers.IO) {
        val days = retentionWindow.days ?: return@withContext 0
        val cutoffMillis = nowMillis - (days.toLong() * 24L * 60L * 60L * 1000L)
        val db = database.openHelper.writableDatabase
        var deletedTotal = 0

        val pruneTargets = listOf(
            "network_traffic_snapshots" to "timestamp",
            "signal_measurements" to "timestamp",
            "network_usage_buckets" to "hourBucketMillis",
            "network_alerts" to "startedAt",
            "network_health_reports" to "timestamp",
            "network_events" to "timestamp"
        )

        db.beginTransaction()
        try {
            for ((table, tsCol) in pruneTargets) {
                val stmt = db.compileStatement("DELETE FROM `$table` WHERE `$tsCol` < ?")
                stmt.bindLong(1, cutoffMillis)
                deletedTotal += runCatching { stmt.executeUpdateDelete() }.getOrDefault(0)
                stmt.close()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        retentionRepo.lastCleanupMillis = nowMillis
        retentionRepo.lastDeletedCount = deletedTotal
        deletedTotal
    }
}
