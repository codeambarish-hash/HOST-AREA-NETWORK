package com.example.widget

import android.content.Context
import android.net.TrafficStats
import android.os.SystemClock

data class TrafficSample(
    val rxBytes: Long,
    val txBytes: Long,
    val elapsedRealtimeMs: Long
)

data class TrafficRateResult(
    val downloadMbps: Double?,
    val uploadMbps: Double?,
    val isSupported: Boolean
) {
    val isAvailable: Boolean
        get() = isSupported && (downloadMbps != null || uploadMbps != null)
}

/**
 * Computes genuine device network traffic rates strictly from Android TrafficStats
 * byte-counter differences over elapsed monotonic time.
 *
 * Formula:
 *   Mbps = (Difference in bytes * 8) / (Elapsed seconds * 1,000,000)
 *
 * Never invents values: returns null on first baseline read, device counter reset,
 * or when TrafficStats returns UNSUPPORTED.
 */
object TrafficRateCalculator {

    fun calculate(previous: TrafficSample?, current: TrafficSample): TrafficRateResult {
        if (current.rxBytes < 0L || current.txBytes < 0L) {
            return TrafficRateResult(downloadMbps = null, uploadMbps = null, isSupported = false)
        }
        if (previous == null || previous.rxBytes < 0L || previous.txBytes < 0L) {
            return TrafficRateResult(downloadMbps = null, uploadMbps = null, isSupported = true)
        }
        val elapsedMs = current.elapsedRealtimeMs - previous.elapsedRealtimeMs
        if (elapsedMs < 250L) {
            return TrafficRateResult(downloadMbps = null, uploadMbps = null, isSupported = true)
        }
        val deltaRx = current.rxBytes - previous.rxBytes
        val deltaTx = current.txBytes - previous.txBytes
        if (deltaRx < 0L || deltaTx < 0L) {
            // Counter reset or reboot
            return TrafficRateResult(downloadMbps = null, uploadMbps = null, isSupported = true)
        }
        val elapsedSeconds = elapsedMs / 1000.0
        val downMbps = (deltaRx.toDouble() * 8.0) / (elapsedSeconds * 1_000_000.0)
        val upMbps = (deltaTx.toDouble() * 8.0) / (elapsedSeconds * 1_000_000.0)
        return TrafficRateResult(
            downloadMbps = downMbps.coerceAtLeast(0.0),
            uploadMbps = upMbps.coerceAtLeast(0.0),
            isSupported = true
        )
    }
}

class TrafficRateTracker(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Reads current TrafficStats counters and computes Mbps relative to the last persisted sample.
     * When [resetIfOffline] is true and the device is disconnected, clears active displayed rate.
     */
    fun sampleNow(isConnected: Boolean): TrafficRateResult {
        val rx = runCatching { TrafficStats.getTotalRxBytes() }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
        val tx = runCatching { TrafficStats.getTotalTxBytes() }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
        val nowElapsed = SystemClock.elapsedRealtime()

        if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) {
            return TrafficRateResult(downloadMbps = null, uploadMbps = null, isSupported = false)
        }

        val current = TrafficSample(rxBytes = rx, txBytes = tx, elapsedRealtimeMs = nowElapsed)
        val prevRx = prefs.getLong(KEY_RX_BYTES, -1L)
        val prevTx = prefs.getLong(KEY_TX_BYTES, -1L)
        val prevElapsed = prefs.getLong(KEY_ELAPSED_MS, -1L)
        val previous = if (prevRx >= 0L && prevTx >= 0L && prevElapsed >= 0L) {
            TrafficSample(prevRx, prevTx, prevElapsed)
        } else {
            null
        }

        val result = if (!isConnected) {
            TrafficRateResult(downloadMbps = 0.0, uploadMbps = 0.0, isSupported = true)
        } else {
            TrafficRateCalculator.calculate(previous, current)
        }

        // Only advance the baseline when enough time has elapsed (or first sample / reset / offline)
        val shouldPersistBaseline = previous == null ||
            nowElapsed < previous.elapsedRealtimeMs ||
            (nowElapsed - previous.elapsedRealtimeMs) >= 1_000L ||
            rx < previous.rxBytes ||
            tx < previous.txBytes

        if (shouldPersistBaseline) {
            prefs.edit()
                .putLong(KEY_RX_BYTES, rx)
                .putLong(KEY_TX_BYTES, tx)
                .putLong(KEY_ELAPSED_MS, nowElapsed)
                .apply()
        }

        return result
    }

    /**
     * When user explicitly taps Refresh and no previous sample existed (or elapsed < 250ms),
     * we can take a quick 400ms delta window inside a coroutine to produce a real reading.
     */
    fun captureBaseline(): TrafficSample? {
        val rx = runCatching { TrafficStats.getTotalRxBytes() }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
        val tx = runCatching { TrafficStats.getTotalTxBytes() }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
        if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) {
            return null
        }
        return TrafficSample(rx, tx, SystemClock.elapsedRealtime())
    }

    fun saveBaseline(sample: TrafficSample) {
        prefs.edit()
            .putLong(KEY_RX_BYTES, sample.rxBytes)
            .putLong(KEY_TX_BYTES, sample.txBytes)
            .putLong(KEY_ELAPSED_MS, sample.elapsedRealtimeMs)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "han_widget_traffic_prefs"
        private const val KEY_RX_BYTES = "last_rx_bytes"
        private const val KEY_TX_BYTES = "last_tx_bytes"
        private const val KEY_ELAPSED_MS = "last_elapsed_ms"
    }
}
