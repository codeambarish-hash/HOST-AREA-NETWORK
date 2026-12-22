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

