package com.example.data.local.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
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
