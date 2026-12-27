package com.example.data.local.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SignalDiagnosticDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(diagnostic: SignalDiagnosticEntity): Long

    @Query("SELECT * FROM signal_diagnostics ORDER BY timestamp DESC, id DESC")
    fun observeAll(): Flow<List<SignalDiagnosticEntity>>

    @Query(
        "SELECT * FROM signal_diagnostics " +
            "WHERE timestamp >= :startMillis AND timestamp <= :endMillis " +
            "ORDER BY timestamp DESC, id DESC"
    )
    fun observeByDateRange(startMillis: Long, endMillis: Long): Flow<List<SignalDiagnosticEntity>>

    @Query("SELECT * FROM signal_diagnostics ORDER BY timestamp DESC, id DESC LIMIT 1")
    fun observeLatest(): Flow<SignalDiagnosticEntity?>

    @Query("SELECT * FROM signal_diagnostics ORDER BY timestamp DESC, id DESC LIMIT 1")
    suspend fun getLatestSnapshot(): SignalDiagnosticEntity?

    @Query(
        "SELECT * FROM signal_diagnostics " +
            "WHERE networkType = :networkType " +
            "ORDER BY timestamp DESC, id DESC"
    )
    fun observeByNetworkType(networkType: String): Flow<List<SignalDiagnosticEntity>>

    @Query("SELECT * FROM signal_diagnostics ORDER BY timestamp DESC, id DESC")
    suspend fun getAllSnapshot(): List<SignalDiagnosticEntity>

    @Query("DELETE FROM signal_diagnostics WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM signal_diagnostics")
    suspend fun deleteAll()
}

@Dao
interface SpeedTestDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(speedTest: SpeedTestEntity): Long

    @Query("SELECT * FROM speed_tests ORDER BY timestamp DESC, id DESC")
    fun observeAll(): Flow<List<SpeedTestEntity>>

    @Query(
        "SELECT * FROM speed_tests " +
            "WHERE timestamp >= :startMillis AND timestamp <= :endMillis " +
            "ORDER BY timestamp DESC, id DESC"
    )
    fun observeByDateRange(startMillis: Long, endMillis: Long): Flow<List<SpeedTestEntity>>

    @Query("SELECT * FROM speed_tests ORDER BY timestamp DESC, id DESC LIMIT 1")
    fun observeLatest(): Flow<SpeedTestEntity?>

    @Query("SELECT * FROM speed_tests ORDER BY timestamp DESC, id DESC LIMIT 1")
    suspend fun getLatestSnapshot(): SpeedTestEntity?

    @Query("SELECT * FROM speed_tests ORDER BY timestamp DESC, id DESC")
    suspend fun getAllSnapshot(): List<SpeedTestEntity>

    @Query("DELETE FROM speed_tests WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM speed_tests")
    suspend fun deleteAll()
}

@Dao
interface NetworkEventDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(event: NetworkEventEntity): Long

    @Query("SELECT * FROM network_events ORDER BY timestamp DESC, id DESC")
    fun observeAll(): Flow<List<NetworkEventEntity>>

    @Query("SELECT * FROM network_events ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<NetworkEventEntity>>

    @Query(
        "SELECT * FROM network_events " +
            "WHERE sessionId = :sessionId " +
            "ORDER BY timestamp DESC, id DESC"
    )
    fun observeBySession(sessionId: Long): Flow<List<NetworkEventEntity>>

    @Query(
        "SELECT * FROM network_events " +
            "WHERE timestamp >= :startMillis AND timestamp <= :endMillis " +
            "ORDER BY timestamp DESC, id DESC"
    )
    fun observeByDateRange(startMillis: Long, endMillis: Long): Flow<List<NetworkEventEntity>>

    @Query("SELECT * FROM network_events ORDER BY timestamp DESC, id DESC")
    suspend fun getAllSnapshot(): List<NetworkEventEntity>

    @Query("DELETE FROM network_events WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM network_events")
    suspend fun deleteAll()
}

@Dao
interface NetworkMonitoringSessionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(session: NetworkMonitoringSessionEntity): Long

    @Update
    suspend fun update(session: NetworkMonitoringSessionEntity)

    @Query("SELECT * FROM network_monitoring_sessions ORDER BY startTime DESC, id DESC")
    fun observeAll(): Flow<List<NetworkMonitoringSessionEntity>>

    @Query("SELECT * FROM network_monitoring_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getById(sessionId: Long): NetworkMonitoringSessionEntity?

    @Query("SELECT * FROM network_monitoring_sessions ORDER BY startTime DESC, id DESC LIMIT 1")
    suspend fun getLatestSnapshot(): NetworkMonitoringSessionEntity?

    @Query(
        "SELECT * FROM network_monitoring_sessions " +
            "WHERE startTime >= :startMillis AND startTime <= :endMillis " +
            "ORDER BY startTime DESC, id DESC"
    )
    fun observeByDateRange(startMillis: Long, endMillis: Long): Flow<List<NetworkMonitoringSessionEntity>>

    @Query("DELETE FROM network_monitoring_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM network_monitoring_sessions")
    suspend fun deleteAll()
}

@Dao
interface NetworkTrafficSnapshotDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(snapshot: NetworkTrafficSnapshotEntity): Long

    @Query(
        "SELECT * FROM network_traffic_snapshots " +
            "WHERE sessionId = :sessionId " +
            "ORDER BY timestamp ASC, id ASC"
    )
    fun observeBySession(sessionId: Long): Flow<List<NetworkTrafficSnapshotEntity>>

    @Query(
        "SELECT * FROM network_traffic_snapshots " +
            "WHERE timestamp >= :startMillis AND timestamp <= :endMillis " +
            "ORDER BY timestamp ASC, id ASC"
    )
    fun observeByDateRange(startMillis: Long, endMillis: Long): Flow<List<NetworkTrafficSnapshotEntity>>

    @Query("SELECT * FROM network_traffic_snapshots ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 120): Flow<List<NetworkTrafficSnapshotEntity>>

    @Query("DELETE FROM network_traffic_snapshots WHERE timestamp < :olderThanMillis")
    suspend fun deleteOlderThan(olderThanMillis: Long)

    @Query("DELETE FROM network_traffic_snapshots")
    suspend fun deleteAll()
}

@Dao
interface SignalMeasurementDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(measurement: SignalMeasurementEntity): Long

    @Query("SELECT * FROM signal_measurements ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<SignalMeasurementEntity>>

    @Query(
        "SELECT * FROM signal_measurements " +
            "WHERE networkType = :networkType " +
            "ORDER BY timestamp DESC, id DESC LIMIT :limit"
    )
    fun observeByNetworkType(networkType: String, limit: Int = 200): Flow<List<SignalMeasurementEntity>>

    @Query(
        "SELECT * FROM signal_measurements " +
            "WHERE timestamp >= :startMillis AND timestamp <= :endMillis " +
            "ORDER BY timestamp ASC, id ASC"
    )
    fun observeByDateRange(startMillis: Long, endMillis: Long): Flow<List<SignalMeasurementEntity>>

    @Query("DELETE FROM signal_measurements WHERE timestamp < :olderThanMillis")
    suspend fun deleteOlderThan(olderThanMillis: Long)

    @Query("DELETE FROM signal_measurements")
    suspend fun deleteAll()
}

@Dao
interface DiagnosticSessionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(session: DiagnosticSessionEntity): Long

    @Query("SELECT * FROM diagnostic_sessions ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<DiagnosticSessionEntity>>

    @Query("SELECT * FROM diagnostic_sessions WHERE timestamp >= :startMillis ORDER BY timestamp ASC, id ASC")
    suspend fun getSince(startMillis: Long): List<DiagnosticSessionEntity>

    @Query("DELETE FROM diagnostic_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM diagnostic_sessions")
    suspend fun deleteAll()
}

@Dao
interface DnsDiagnosticDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(records: List<DnsDiagnosticEntity>)

    @Query("SELECT * FROM dns_diagnostics WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    suspend fun getBySession(sessionId: Long): List<DnsDiagnosticEntity>

    @Query("SELECT * FROM dns_diagnostics WHERE timestamp >= :startMillis ORDER BY timestamp ASC, id ASC")
    suspend fun getSince(startMillis: Long): List<DnsDiagnosticEntity>

    @Query("DELETE FROM dns_diagnostics WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: Long)

    @Query("DELETE FROM dns_diagnostics")
    suspend fun deleteAll()
}

@Dao
interface LatencyDiagnosticDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(records: List<LatencyDiagnosticEntity>)

    @Query("SELECT * FROM latency_diagnostics WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    suspend fun getBySession(sessionId: Long): List<LatencyDiagnosticEntity>

    @Query("DELETE FROM latency_diagnostics WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: Long)

    @Query("DELETE FROM latency_diagnostics")
    suspend fun deleteAll()
}

@Dao
interface NetworkInsightDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(insight: NetworkInsightEntity): Long

    @Query("SELECT * FROM network_insights ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<NetworkInsightEntity>>

    @Query("SELECT * FROM network_insights ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun getRecentSnapshot(limit: Int = 200): List<NetworkInsightEntity>

    @Query("UPDATE network_insights SET dismissed = :dismissed WHERE id = :id")
    suspend fun setDismissed(id: Long, dismissed: Boolean)

    @Query("DELETE FROM network_insights WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM network_insights")
    suspend fun deleteAll()
}

@Dao
interface NetworkAnomalyDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(anomaly: NetworkAnomalyEntity): Long

    @Query("SELECT * FROM network_anomalies ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<NetworkAnomalyEntity>>

    @Query("SELECT * FROM network_anomalies ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun getRecentSnapshot(limit: Int = 200): List<NetworkAnomalyEntity>

    @Query("UPDATE network_anomalies SET dismissed = :dismissed WHERE id = :id")
    suspend fun setDismissed(id: Long, dismissed: Boolean)

    @Query("DELETE FROM network_anomalies WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM network_anomalies")
    suspend fun deleteAll()
}

@Dao
interface NetworkRecommendationDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(recommendation: NetworkRecommendationEntity): Long

    @Query("SELECT * FROM network_recommendations ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<NetworkRecommendationEntity>>

    @Query("SELECT * FROM network_recommendations ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun getRecentSnapshot(limit: Int = 200): List<NetworkRecommendationEntity>

    @Query("UPDATE network_recommendations SET dismissed = :dismissed WHERE id = :id")
    suspend fun setDismissed(id: Long, dismissed: Boolean)

    @Query("DELETE FROM network_recommendations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM network_recommendations")
    suspend fun deleteAll()
}

@Dao
interface SavedLocationDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(location: SavedLocationEntity): Long

    @Update
    suspend fun update(location: SavedLocationEntity)

    @Query("SELECT * FROM saved_locations ORDER BY name ASC, id ASC")
    fun observeAll(): Flow<List<SavedLocationEntity>>

    @Query("SELECT * FROM saved_locations ORDER BY name ASC, id ASC")
    suspend fun getAllSnapshot(): List<SavedLocationEntity>

    @Query("SELECT * FROM saved_locations WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SavedLocationEntity?

    @Query("UPDATE saved_locations SET parentLocationId = :newParentId WHERE parentLocationId = :oldParentId")
    suspend fun reparentChildren(oldParentId: Long, newParentId: Long?)

    @Query("DELETE FROM saved_locations WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface FloorPlanDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(plan: FloorPlanEntity): Long

    @Update
    suspend fun update(plan: FloorPlanEntity)

    @Query("SELECT * FROM floor_plans ORDER BY updatedAt DESC, id DESC")
    fun observeAll(): Flow<List<FloorPlanEntity>>

    @Query("SELECT * FROM floor_plans WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): FloorPlanEntity?

    @Query("UPDATE floor_plans SET buildingLocationId = NULL WHERE buildingLocationId = :locationId")
    suspend fun clearBuildingRef(locationId: Long)

    @Query("DELETE FROM floor_plans WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface MeasurementPointDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(point: MeasurementPointEntity): Long

    @Update
    suspend fun update(point: MeasurementPointEntity)

    @Query("SELECT * FROM measurement_points ORDER BY createdAt ASC, id ASC")
    fun observeAll(): Flow<List<MeasurementPointEntity>>

    @Query("SELECT * FROM measurement_points WHERE floorPlanId = :floorPlanId ORDER BY createdAt ASC, id ASC")
    fun observeByFloorPlan(floorPlanId: Long): Flow<List<MeasurementPointEntity>>

    @Query("UPDATE measurement_points SET locationId = NULL WHERE locationId = :locationId")
    suspend fun clearLocationRef(locationId: Long)

    @Query("DELETE FROM measurement_points WHERE floorPlanId = :floorPlanId")
    suspend fun deleteByFloorPlan(floorPlanId: Long)

    @Query("DELETE FROM measurement_points WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface LocationMeasurementDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(measurement: LocationMeasurementEntity): Long

    @Query("SELECT * FROM location_measurements ORDER BY measurementTimestamp DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 500): Flow<List<LocationMeasurementEntity>>

    @Query(
        "SELECT * FROM location_measurements " +
            "WHERE locationId = :locationId " +
            "ORDER BY measurementTimestamp DESC, id DESC LIMIT :limit"
    )
    fun observeByLocation(locationId: Long, limit: Int = 200): Flow<List<LocationMeasurementEntity>>

    @Query("SELECT * FROM location_measurements ORDER BY measurementTimestamp DESC, id DESC")
    suspend fun getAllSnapshot(): List<LocationMeasurementEntity>

    @Query("UPDATE location_measurements SET locationId = NULL WHERE locationId = :locationId")
    suspend fun detachFromLocation(locationId: Long)

    @Query("DELETE FROM location_measurements WHERE locationId = :locationId")
    suspend fun deleteByLocation(locationId: Long)

    @Query("DELETE FROM location_measurements WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface OptimizationSessionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(session: OptimizationSessionEntity): Long

    @Update
    suspend fun update(session: OptimizationSessionEntity)

    @Query("SELECT * FROM optimization_sessions ORDER BY startedAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<OptimizationSessionEntity>>

    @Query("SELECT * FROM optimization_sessions WHERE status = 'IN_PROGRESS' ORDER BY startedAt DESC, id DESC LIMIT 1")
    suspend fun getLatestActive(): OptimizationSessionEntity?

    @Query("SELECT * FROM optimization_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): OptimizationSessionEntity?

    @Query("DELETE FROM optimization_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM optimization_sessions")
    suspend fun deleteAll()
}

@Dao
interface OptimizationActionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(action: OptimizationActionEntity): Long

    @Query("SELECT * FROM optimization_actions WHERE sessionId = :sessionId ORDER BY stepIndex ASC, startedAt ASC, id ASC")
    fun observeBySession(sessionId: Long): Flow<List<OptimizationActionEntity>>

    @Query("SELECT * FROM optimization_actions WHERE sessionId = :sessionId ORDER BY stepIndex ASC, startedAt ASC, id ASC")
    suspend fun getBySession(sessionId: Long): List<OptimizationActionEntity>

    @Query("DELETE FROM optimization_actions WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: Long)

    @Query("DELETE FROM optimization_actions")
    suspend fun deleteAll()
}

@Dao
interface OptimizationComparisonDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(comparison: OptimizationComparisonEntity): Long

    @Query("SELECT * FROM optimization_comparisons ORDER BY createdAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<OptimizationComparisonEntity>>

    @Query("SELECT * FROM optimization_comparisons WHERE sessionId = :sessionId ORDER BY createdAt DESC, id DESC LIMIT 1")
    suspend fun getBySession(sessionId: Long): OptimizationComparisonEntity?

    @Query("DELETE FROM optimization_comparisons WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: Long)

    @Query("DELETE FROM optimization_comparisons")
    suspend fun deleteAll()
}

@Dao
interface NetworkAlertDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(alert: NetworkAlertEntity): Long

    @Update
    suspend fun update(alert: NetworkAlertEntity)

    @Query("SELECT * FROM network_alerts ORDER BY startedAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<NetworkAlertEntity>>

    @Query("SELECT * FROM network_alerts WHERE status = 'ACTIVE' ORDER BY startedAt DESC, id DESC")
    fun observeActive(): Flow<List<NetworkAlertEntity>>

    @Query("SELECT * FROM network_alerts WHERE category = :category ORDER BY startedAt DESC, id DESC LIMIT :limit")
    fun observeByCategory(category: String, limit: Int = 200): Flow<List<NetworkAlertEntity>>

    @Query("SELECT * FROM network_alerts WHERE alertKey = :alertKey AND status = 'ACTIVE' ORDER BY startedAt DESC LIMIT 1")
    suspend fun getActiveByKey(alertKey: String): NetworkAlertEntity?

    @Query("UPDATE network_alerts SET status = 'RESOLVED', resolvedAt = :resolvedAt WHERE alertKey = :alertKey AND status = 'ACTIVE'")
    suspend fun resolveActiveByKey(alertKey: String, resolvedAt: Long)

    @Query("UPDATE network_alerts SET status = 'RESOLVED', resolvedAt = :resolvedAt WHERE id = :id")
    suspend fun resolveById(id: Long, resolvedAt: Long)

    @Query("DELETE FROM network_alerts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM network_alerts")
    suspend fun deleteAll()
}

@Dao
interface NetworkUsageBucketDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bucket: NetworkUsageBucketEntity): Long

    @Query("SELECT * FROM network_usage_buckets WHERE hourBucketMillis = :hourBucketMillis AND networkType = :networkType LIMIT 1")
    suspend fun getBucket(hourBucketMillis: Long, networkType: String): NetworkUsageBucketEntity?

    @Query(
        "SELECT * FROM network_usage_buckets " +
            "WHERE hourBucketMillis >= :startMillis AND hourBucketMillis <= :endMillis " +
            "ORDER BY hourBucketMillis ASC, networkType ASC"
    )
    fun observeRange(startMillis: Long, endMillis: Long): Flow<List<NetworkUsageBucketEntity>>

    @Query(
        "SELECT * FROM network_usage_buckets " +
            "WHERE hourBucketMillis >= :startMillis AND hourBucketMillis <= :endMillis " +
            "ORDER BY hourBucketMillis ASC, networkType ASC"
    )
    suspend fun getRangeSnapshot(startMillis: Long, endMillis: Long): List<NetworkUsageBucketEntity>

    @Query("SELECT * FROM network_usage_buckets ORDER BY hourBucketMillis DESC LIMIT :limit")
    fun observeRecent(limit: Int = 720): Flow<List<NetworkUsageBucketEntity>>

    @Query("SELECT * FROM network_usage_buckets ORDER BY hourBucketMillis ASC")
    suspend fun getAllSnapshot(): List<NetworkUsageBucketEntity>

    @Query("DELETE FROM network_usage_buckets WHERE hourBucketMillis < :olderThanMillis")
    suspend fun deleteOlderThan(olderThanMillis: Long)

    @Query("DELETE FROM network_usage_buckets")
    suspend fun deleteAll()
}

@Dao
interface NetworkUsageSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: NetworkUsageSessionEntity): Long

    @Update
    suspend fun update(session: NetworkUsageSessionEntity)

    @Query("SELECT * FROM network_usage_sessions ORDER BY startedAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<NetworkUsageSessionEntity>>

    @Query("SELECT * FROM network_usage_sessions WHERE monitoringSessionId = :monitoringSessionId LIMIT 1")
    suspend fun getByMonitoringSession(monitoringSessionId: Long): NetworkUsageSessionEntity?

    @Query("SELECT * FROM network_usage_sessions ORDER BY startedAt DESC, id DESC LIMIT 1")
    suspend fun getLatestSnapshot(): NetworkUsageSessionEntity?

    @Query("DELETE FROM network_usage_sessions")
    suspend fun deleteAll()
}

@Dao
interface NetworkHealthReportDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(report: NetworkHealthReportEntity): Long

    @Query("SELECT * FROM network_health_reports ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<NetworkHealthReportEntity>>

    @Query("SELECT * FROM network_health_reports ORDER BY timestamp DESC, id DESC LIMIT 1")
    suspend fun getLatestSnapshot(): NetworkHealthReportEntity?

    @Query("SELECT * FROM network_health_reports ORDER BY timestamp DESC, id DESC")
    suspend fun getAllSnapshot(): List<NetworkHealthReportEntity>

    @Query("DELETE FROM network_health_reports WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM network_health_reports")
    suspend fun deleteAll()
}

@Dao
interface SavedSignalPlaceDao {
    @Query("SELECT * FROM saved_signal_places ORDER BY updatedAtMillis DESC, name ASC")
    fun observeAll(): Flow<List<SavedSignalPlaceEntity>>

    @Query("SELECT * FROM saved_signal_places WHERE category = :category ORDER BY updatedAtMillis DESC, name ASC")
    fun observeByCategory(category: String): Flow<List<SavedSignalPlaceEntity>>

    @Query("SELECT * FROM saved_signal_places WHERE signalRating >= :minRating ORDER BY signalRating DESC, updatedAtMillis DESC")
    fun observeByMinRating(minRating: Int): Flow<List<SavedSignalPlaceEntity>>

    @Query("SELECT * FROM saved_signal_places WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SavedSignalPlaceEntity?

    @Query("SELECT * FROM saved_signal_places ORDER BY updatedAtMillis DESC, name ASC")
    suspend fun getAllSnapshot(): List<SavedSignalPlaceEntity>

    @Query("SELECT COUNT(*) FROM saved_signal_places")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(place: SavedSignalPlaceEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(places: List<SavedSignalPlaceEntity>)

    @Update
    suspend fun update(place: SavedSignalPlaceEntity)

    @Query(
        "UPDATE saved_signal_places " +
            "SET signalRating = :signalRating, signalQualityLabel = :signalQualityLabel, updatedAtMillis = :updatedAtMillis " +
            "WHERE id = :id"
    )
    suspend fun updateRating(
        id: String,
        signalRating: Int?,
        signalQualityLabel: String,
        updatedAtMillis: Long
    )

    @Query(
        "UPDATE saved_signal_places " +
            "SET signalRating = :signalRating, signalQualityLabel = :signalQualityLabel, " +
            "lastWifiRssiDbm = :wifiRssiDbm, lastCellularDbm = :cellularDbm, " +
            "lastDownloadMbps = :downloadMbps, lastTransport = :transport, " +
            "updatedAtMillis = :updatedAtMillis " +
            "WHERE id = :id"
    )
    suspend fun updateSignalSnapshot(
        id: String,
        signalRating: Int?,
        signalQualityLabel: String,
        wifiRssiDbm: Int?,
        cellularDbm: Int?,
        downloadMbps: Double?,
        transport: String?,
        updatedAtMillis: Long
    )

    @Query("DELETE FROM saved_signal_places WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM saved_signal_places")
    suspend fun deleteAll()
}
