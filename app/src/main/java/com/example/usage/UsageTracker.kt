package com.example.usage

import android.net.TrafficStats
import android.os.Process
import android.os.SystemClock

/**
 * Snapshot of monotonic byte counters from Android TrafficStats.
 */
data class RawUsageCounters(
    val totalRxBytes: Long,
    val totalTxBytes: Long,
    val mobileRxBytes: Long,
    val mobileTxBytes: Long,
    val hanRxBytes: Long,
    val hanTxBytes: Long,
    val elapsedRealtimeMs: Long,
    val timestampMillis: Long
)

/**
 * Computed delta slice attributed to Wi-Fi, Mobile, or Other networks.
 * Handles device restarts and counter resets safely without negative or duplicated traffic.
 */
data class UsageDeltaResult(
    val networkType: String,
    val rxBytes: Long,
    val txBytes: Long,
    val hanRxBytes: Long,
    val hanTxBytes: Long,
    val isApproximate: Boolean
) {
    val totalBytes: Long get() = rxBytes + txBytes
}

data class UsageSamplingOutcome(
    val isSupported: Boolean,
    val wasCounterReset: Boolean,
    val isFirstBaseline: Boolean,
    val deltas: List<UsageDeltaResult>,
    val nextBaseline: RawUsageCounters
)

/**
 * Pure, testable delta calculator for Android TrafficStats counters.
 *
 * Guarantees:
 * - Never emits negative deltas or invents data when counters are unsupported (< 0).
 * - Detects device reboot (elapsedRealtime went backwards or counters decreased) and resets baseline cleanly.
 * - Splits mobile vs non-mobile (Wi-Fi/Other) without double-counting:
 *   mobileDelta = currMobile - prevMobile
 *   otherDelta  = max(0, totalDelta - mobileDelta)
 */
object UsageDeltaCalculator {

    fun computeDeltas(
        previous: RawUsageCounters?,
        current: RawUsageCounters,
        activeNetworkType: String
    ): UsageSamplingOutcome {
        val totalSupported = current.totalRxBytes >= 0L && current.totalTxBytes >= 0L
        if (!totalSupported) {
            return UsageSamplingOutcome(
                isSupported = false,
                wasCounterReset = false,
                isFirstBaseline = previous == null,
                deltas = emptyList(),
                nextBaseline = current
            )
        }

        if (previous == null || previous.totalRxBytes < 0L || previous.totalTxBytes < 0L) {
            return UsageSamplingOutcome(
                isSupported = true,
                wasCounterReset = false,
                isFirstBaseline = true,
                deltas = emptyList(),
                nextBaseline = current
            )
        }

        val rebootDetected = current.elapsedRealtimeMs < previous.elapsedRealtimeMs
        val totalRxDelta = current.totalRxBytes - previous.totalRxBytes
        val totalTxDelta = current.totalTxBytes - previous.totalTxBytes
        if (rebootDetected || totalRxDelta < 0L || totalTxDelta < 0L) {
            return UsageSamplingOutcome(
                isSupported = true,
                wasCounterReset = true,
                isFirstBaseline = false,
                deltas = emptyList(),
                nextBaseline = current
            )
        }

        val hanRxDelta = if (current.hanRxBytes >= 0L && previous.hanRxBytes >= 0L) {
            (current.hanRxBytes - previous.hanRxBytes).coerceAtLeast(0L)
        } else {
            0L
        }
        val hanTxDelta = if (current.hanTxBytes >= 0L && previous.hanTxBytes >= 0L) {
            (current.hanTxBytes - previous.hanTxBytes).coerceAtLeast(0L)
        } else {
            0L
        }

        val mobileSupported = current.mobileRxBytes >= 0L &&
            current.mobileTxBytes >= 0L &&
            previous.mobileRxBytes >= 0L &&
            previous.mobileTxBytes >= 0L

        val deltas = mutableListOf<UsageDeltaResult>()

        if (mobileSupported) {
            val mobRxDelta = (current.mobileRxBytes - previous.mobileRxBytes).coerceIn(0L, totalRxDelta)
            val mobTxDelta = (current.mobileTxBytes - previous.mobileTxBytes).coerceIn(0L, totalTxDelta)
            val nonMobRxDelta = (totalRxDelta - mobRxDelta).coerceAtLeast(0L)
            val nonMobTxDelta = (totalTxDelta - mobTxDelta).coerceAtLeast(0L)

            val nonMobileType = if (activeNetworkType == UsageNetworkTypes.WIFI) {
                UsageNetworkTypes.WIFI
            } else {
                UsageNetworkTypes.OTHER
            }

            // Attribute HAN's own delta to the primary active network to avoid double-counting
            val hanOnMobile = activeNetworkType == UsageNetworkTypes.MOBILE

            if (mobRxDelta > 0L || mobTxDelta > 0L || (hanOnMobile && (hanRxDelta > 0L || hanTxDelta > 0L))) {
                deltas.add(
                    UsageDeltaResult(
                        networkType = UsageNetworkTypes.MOBILE,
                        rxBytes = mobRxDelta,
                        txBytes = mobTxDelta,
                        hanRxBytes = if (hanOnMobile) hanRxDelta else 0L,
                        hanTxBytes = if (hanOnMobile) hanTxDelta else 0L,
                        isApproximate = false
                    )
                )
            }
            if (nonMobRxDelta > 0L || nonMobTxDelta > 0L || (!hanOnMobile && (hanRxDelta > 0L || hanTxDelta > 0L))) {
                deltas.add(
                    UsageDeltaResult(
                        networkType = nonMobileType,
                        rxBytes = nonMobRxDelta,
                        txBytes = nonMobTxDelta,
                        hanRxBytes = if (!hanOnMobile) hanRxDelta else 0L,
                        hanTxBytes = if (!hanOnMobile) hanTxDelta else 0L,
                        // Non-mobile TrafficStats subtraction may include tethered/Ethernet traffic
                        isApproximate = true
                    )
                )
            }
        } else if (totalRxDelta > 0L || totalTxDelta > 0L || hanRxDelta > 0L || hanTxDelta > 0L) {
            deltas.add(
                UsageDeltaResult(
                    networkType = activeNetworkType,
                    rxBytes = totalRxDelta,
                    txBytes = totalTxDelta,
                    hanRxBytes = hanRxDelta,
                    hanTxBytes = hanTxDelta,
                    isApproximate = true
                )
            )
        }

        return UsageSamplingOutcome(
            isSupported = true,
            wasCounterReset = false,
            isFirstBaseline = false,
            deltas = deltas,
            nextBaseline = current
        )
    }

    fun readAndroidCounters(): RawUsageCounters {
        val uid = Process.myUid()
        val u = TrafficStats.UNSUPPORTED.toLong()
        return RawUsageCounters(
            totalRxBytes = runCatching { TrafficStats.getTotalRxBytes() }.getOrDefault(u),
            totalTxBytes = runCatching { TrafficStats.getTotalTxBytes() }.getOrDefault(u),
            mobileRxBytes = runCatching { TrafficStats.getMobileRxBytes() }.getOrDefault(u),
            mobileTxBytes = runCatching { TrafficStats.getMobileTxBytes() }.getOrDefault(u),
            hanRxBytes = runCatching { TrafficStats.getUidRxBytes(uid) }.getOrDefault(u),
            hanTxBytes = runCatching { TrafficStats.getUidTxBytes(uid) }.getOrDefault(u),
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            timestampMillis = System.currentTimeMillis()
        )
    }
}
