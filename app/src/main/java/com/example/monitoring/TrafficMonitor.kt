package com.example.monitoring

import android.net.TrafficStats
import android.os.Process
import android.os.SystemClock
import com.example.data.local.room.NetworkTrafficSnapshotEntity

/**
 * Raw monotonic byte-counter sample read from Android TrafficStats.
 */
data class RawTrafficCounters(
    val deviceRxBytes: Long,
    val deviceTxBytes: Long,
    val appRxBytes: Long,
    val appTxBytes: Long,
    val elapsedRealtimeMs: Long,
    val timestampMillis: Long
)

/**
 * Pure TrafficStats byte-counter difference engine.
 *
 * Formula:
 *   Download B/s = (Current RX Bytes - Previous RX Bytes) / Elapsed Seconds
 *   Upload B/s   = (Current TX Bytes - Previous TX Bytes) / Elapsed Seconds
 *
 * Handles:
 * - Unsupported counters (`TrafficStats.UNSUPPORTED` / `< 0`) -> null + isSupported = false.
 * - First baseline sample -> null (never fabricates 0).
 * - Device reboot / counter reset (`delta < 0` or `elapsed < 0`) -> null and resets baseline.
 * - Strictly separates device-wide counters from HAN's own UID counters.
 */
class TrafficMonitor(
    private val counterProvider: () -> RawTrafficCounters = ::readAndroidTrafficCounters,
    private val snapshotIntervalMs: Long = DEFAULT_DB_SNAPSHOT_INTERVAL_MS
) {
    private var previous: RawTrafficCounters? = null

    // Accumulator for periodic aggregated Room snapshots (never saves every 1s tick)
    private var aggWindowStartMillis: Long = 0L
    private var aggDownloadSum: Double = 0.0
    private var aggUploadSum: Double = 0.0
    private var aggAppDownloadSum: Double = 0.0
    private var aggAppUploadSum: Double = 0.0
    private var aggSampleCount: Int = 0
    private var aggAppSampleCount: Int = 0
    private var aggLastNetworkType: String = "None"

    fun reset() {
        previous = null
        resetAccumulator()
    }

    /**
     * Reads real TrafficStats counters and computes bytes/sec relative to the previous sample.
     * Returns a [LiveTrafficPoint] plus an optional aggregated [NetworkTrafficSnapshotEntity]
     * whenever the persistence window ([snapshotIntervalMs], default 30s) completes.
     */
    fun sample(
        networkTypeLabel: String,
        isConnected: Boolean,
        sessionId: Long?
    ): Pair<LiveTrafficPoint, NetworkTrafficSnapshotEntity?> {
        val current = counterProvider()
        val prev = previous
        previous = current

        val deviceSupported = current.deviceRxBytes >= 0L && current.deviceTxBytes >= 0L
        val appSupported = current.appRxBytes >= 0L && current.appTxBytes >= 0L

        var devDl: Long? = null
        var devUl: Long? = null
        var appDl: Long? = null
        var appUl: Long? = null

        if (prev != null) {
            val elapsedMs = current.elapsedRealtimeMs - prev.elapsedRealtimeMs
            if (elapsedMs >= MIN_ELAPSED_MS) {
                val elapsedSec = elapsedMs / 1000.0
                if (deviceSupported && prev.deviceRxBytes >= 0L && prev.deviceTxBytes >= 0L) {
                    val dRx = current.deviceRxBytes - prev.deviceRxBytes
                    val dTx = current.deviceTxBytes - prev.deviceTxBytes
                    if (dRx >= 0L && dTx >= 0L) {
                        devDl = (dRx.toDouble() / elapsedSec).toLong().coerceAtLeast(0L)
                        devUl = (dTx.toDouble() / elapsedSec).toLong().coerceAtLeast(0L)
                    }
                }
                if (appSupported && prev.appRxBytes >= 0L && prev.appTxBytes >= 0L) {
                    val aRx = current.appRxBytes - prev.appRxBytes
                    val aTx = current.appTxBytes - prev.appTxBytes
                    if (aRx >= 0L && aTx >= 0L) {
                        appDl = (aRx.toDouble() / elapsedSec).toLong().coerceAtLeast(0L)
                        appUl = (aTx.toDouble() / elapsedSec).toLong().coerceAtLeast(0L)
                    }
                }
            }
        }

        // If device has no active network interface, surface honest 0 B/s only when counters are supported
        // and no counter delta occurred (prevents stale carry-over).
        if (!isConnected && deviceSupported && devDl == null && prev != null) {
            devDl = 0L
            devUl = 0L
        }

        val point = LiveTrafficPoint(
            timestampMillis = current.timestampMillis,
            elapsedRealtimeMs = current.elapsedRealtimeMs,
            downloadBytesPerSec = devDl,
            uploadBytesPerSec = devUl,
            appDownloadBytesPerSec = appDl,
            appUploadBytesPerSec = appUl,
            isSupported = deviceSupported,
            networkTypeLabel = networkTypeLabel
        )

        val persistedSnapshot = accumulateAndMaybeFlush(point, sessionId)
        return point to persistedSnapshot
    }

    /**
     * Flushes any pending aggregated traffic samples (e.g., when stopping a monitoring session).
     */
    fun flushAggregatedSnapshot(sessionId: Long?, nowMillis: Long = System.currentTimeMillis()): NetworkTrafficSnapshotEntity? {
        if (aggSampleCount <= 0) return null
        val entity = NetworkTrafficSnapshotEntity(
            id = 0L,
            timestamp = nowMillis,
            downloadBytesPerSecond = (aggDownloadSum / aggSampleCount).toLong().coerceAtLeast(0L),
            uploadBytesPerSecond = (aggUploadSum / aggSampleCount).toLong().coerceAtLeast(0L),
            appDownloadBytesPerSecond = if (aggAppSampleCount > 0) (aggAppDownloadSum / aggAppSampleCount).toLong().coerceAtLeast(0L) else null,
            appUploadBytesPerSecond = if (aggAppSampleCount > 0) (aggAppUploadSum / aggAppSampleCount).toLong().coerceAtLeast(0L) else null,
            networkType = aggLastNetworkType,
            sessionId = sessionId
        )
        resetAccumulator()
        return entity
    }

    private fun accumulateAndMaybeFlush(
        point: LiveTrafficPoint,
        sessionId: Long?
    ): NetworkTrafficSnapshotEntity? {
        val dl = point.downloadBytesPerSec
        val ul = point.uploadBytesPerSec
        if (dl != null && ul != null) {
            if (aggWindowStartMillis == 0L) {
                aggWindowStartMillis = point.timestampMillis
            }
            aggDownloadSum += dl.toDouble()
            aggUploadSum += ul.toDouble()
            aggSampleCount++
            aggLastNetworkType = point.networkTypeLabel
            if (point.appDownloadBytesPerSec != null && point.appUploadBytesPerSec != null) {
                aggAppDownloadSum += point.appDownloadBytesPerSec.toDouble()
                aggAppUploadSum += point.appUploadBytesPerSec.toDouble()
                aggAppSampleCount++
            }
        }
        return if (aggSampleCount > 0 && (point.timestampMillis - aggWindowStartMillis) >= snapshotIntervalMs) {
            flushAggregatedSnapshot(sessionId, point.timestampMillis)
        } else {
            null
        }
    }

    private fun resetAccumulator() {
        aggWindowStartMillis = 0L
        aggDownloadSum = 0.0
        aggUploadSum = 0.0
        aggAppDownloadSum = 0.0
        aggAppUploadSum = 0.0
        aggSampleCount = 0
        aggAppSampleCount = 0
        aggLastNetworkType = "None"
    }

    companion object {
        const val MIN_ELAPSED_MS = 250L
        const val DEFAULT_DB_SNAPSHOT_INTERVAL_MS = 30_000L

        fun readAndroidTrafficCounters(): RawTrafficCounters {
            val uid = Process.myUid()
            val rx = runCatching { TrafficStats.getTotalRxBytes() }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
            val tx = runCatching { TrafficStats.getTotalTxBytes() }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
            val appRx = runCatching { TrafficStats.getUidRxBytes(uid) }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
            val appTx = runCatching { TrafficStats.getUidTxBytes(uid) }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
            return RawTrafficCounters(
                deviceRxBytes = rx,
                deviceTxBytes = tx,
                appRxBytes = appRx,
                appTxBytes = appTx,
                elapsedRealtimeMs = SystemClock.elapsedRealtime(),
                timestampMillis = System.currentTimeMillis()
            )
        }
    }
}
