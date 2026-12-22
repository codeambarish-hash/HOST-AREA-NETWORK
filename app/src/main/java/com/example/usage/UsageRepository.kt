package com.example.usage

import android.content.Context
import com.example.data.local.NetworkTransport
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.NetworkUsageBucketEntity
import com.example.data.local.room.NetworkUsageSessionEntity
import com.example.data.telemetry.AndroidNetworkMonitor
import kotlinx.coroutines.flow.Flow

/**
 * Coordinates Phase 8 local Room persistence, TrafficStats delta sampling,
 * optional NetworkStatsManager syncing, and monitoring-session consumption tracking.
 */
class UsageRepository(private val context: Context) {

    private val appContext = context.applicationContext
    private val db = HanDatabase.getInstance(appContext)
    private val bucketDao = db.networkUsageBucketDao()
    private val sessionDao = db.networkUsageSessionDao()
    val limitRepo = UsageLimitRepository(appContext)
    val networkStatsProvider = NetworkStatsProvider(appContext)

    fun observeAllBuckets(limit: Int = 1_440): Flow<List<NetworkUsageBucketEntity>> =
        bucketDao.observeRecent(limit)

    fun observeRecentSessions(limit: Int = 50): Flow<List<NetworkUsageSessionEntity>> =
        sessionDao.observeRecent(limit)

    suspend fun getAllBucketsSnapshot(): List<NetworkUsageBucketEntity> =
        bucketDao.getAllSnapshot()

    suspend fun getLatestSession(): NetworkUsageSessionEntity? =
        sessionDao.getLatestSnapshot()

    /**
     * Reads real TrafficStats counters, computes safe deltas since the last persisted baseline,
     * upserts into hourly Room buckets, and updates the active monitoring session (if any).
     */
    suspend fun sampleAndRecord(
        activeTransport: NetworkTransport? = null,
        monitoringSessionId: Long? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): UsageSamplingOutcome {
        val resolvedTransport = activeTransport ?: runCatching {
            AndroidNetworkMonitor(appContext).captureSnapshot().transport
        }.getOrDefault(NetworkTransport.NONE)

        val networkType = when (resolvedTransport) {
            NetworkTransport.WIFI -> UsageNetworkTypes.WIFI
            NetworkTransport.CELLULAR -> UsageNetworkTypes.MOBILE
            else -> UsageNetworkTypes.OTHER
        }

        val current = UsageDeltaCalculator.readAndroidCounters()
        val previous = limitRepo.readPersistedBaseline()
        val outcome = UsageDeltaCalculator.computeDeltas(previous, current, networkType)
        limitRepo.savePersistedBaseline(outcome.nextBaseline)
        limitRepo.lastSyncedMillis = nowMillis

        if (outcome.isSupported && outcome.deltas.isNotEmpty()) {
            val hourStart = UsageAnalyticsEngine.floorToHour(nowMillis)
            for (delta in outcome.deltas) {
                val existing = bucketDao.getBucket(hourStart, delta.networkType)
                val updated = if (existing != null) {
                    existing.copy(
                        rxBytes = existing.rxBytes + delta.rxBytes,
                        txBytes = existing.txBytes + delta.txBytes,
                        totalBytes = existing.totalBytes + delta.rxBytes + delta.txBytes,
                        hanRxBytes = existing.hanRxBytes + delta.hanRxBytes,
                        hanTxBytes = existing.hanTxBytes + delta.hanTxBytes,
                        isApproximate = existing.isApproximate || delta.isApproximate,
                        updatedAt = nowMillis
                    )
                } else {
                    NetworkUsageBucketEntity(
                        hourBucketMillis = hourStart,
                        networkType = delta.networkType,
                        rxBytes = delta.rxBytes,
                        txBytes = delta.txBytes,
                        totalBytes = delta.rxBytes + delta.txBytes,
                        hanRxBytes = delta.hanRxBytes,
                        hanTxBytes = delta.hanTxBytes,
                        source = UsageSourceTypes.TRAFFIC_STATS_DELTA,
                        isApproximate = delta.isApproximate,
                        updatedAt = nowMillis
                    )
                }
                bucketDao.upsert(updated)
            }

            if (monitoringSessionId != null) {
                val sumRx = outcome.deltas.sumOf { it.rxBytes }
                val sumTx = outcome.deltas.sumOf { it.txBytes }
                val sumHanRx = outcome.deltas.sumOf { it.hanRxBytes }
                val sumHanTx = outcome.deltas.sumOf { it.hanTxBytes }
                val anyApprox = outcome.deltas.any { it.isApproximate }
                val existingSession = sessionDao.getByMonitoringSession(monitoringSessionId)
                if (existingSession != null) {
                    val mergedType = if (existingSession.networkType == networkType) {
                        networkType
                    } else {
                        "MIXED"
                    }
                    sessionDao.update(
                        existingSession.copy(
                            endedAt = nowMillis,
                            networkType = mergedType,
                            rxBytes = existingSession.rxBytes + sumRx,
                            txBytes = existingSession.txBytes + sumTx,
                            hanRxBytes = existingSession.hanRxBytes + sumHanRx,
                            hanTxBytes = existingSession.hanTxBytes + sumHanTx,
                            isApproximate = existingSession.isApproximate || anyApprox
                        )
                    )
                } else {
                    sessionDao.insert(
                        NetworkUsageSessionEntity(
                            monitoringSessionId = monitoringSessionId,
                            startedAt = nowMillis,
                            endedAt = nowMillis,
                            networkType = networkType,
                            rxBytes = sumRx,
                            txBytes = sumTx,
                            hanRxBytes = sumHanRx,
                            hanTxBytes = sumHanTx,
                            isApproximate = anyApprox
                        )
                    )
                }
            }
        }

        // Keep retention bounded (180 days of hourly buckets)
        bucketDao.deleteOlderThan(nowMillis - 180L * UsageAnalyticsEngine.DAY_MS)
        return outcome
    }

    /**
     * When Usage Access permission is granted, returns exact OS totals from NetworkStatsManager;
     * otherwise falls back cleanly to local Room TrafficStats delta buckets.
     */
    fun queryExactTotalsIfPermitted(startMillis: Long, endMillis: Long): Pair<UsageTotals?, UsageTotals?> {
        if (!networkStatsProvider.hasUsageAccessPermission()) return null to null
        val wifi = networkStatsProvider.queryDeviceTotals(UsageNetworkTypes.WIFI, startMillis, endMillis)
        val mobile = networkStatsProvider.queryDeviceTotals(UsageNetworkTypes.MOBILE, startMillis, endMillis)
        return wifi to mobile
    }

    suspend fun clearAllUsageHistory() {
        bucketDao.deleteAll()
        sessionDao.deleteAll()
        limitRepo.clearBaseline()
    }
}
