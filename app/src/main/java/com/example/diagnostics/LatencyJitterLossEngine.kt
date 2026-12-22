package com.example.diagnostics

import android.net.Network
import com.example.data.telemetry.calculateMedian
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs

/**
 * Real round-trip Latency, Jitter, and Probe Reliability / Packet-Loss engine.
 * - Never labels TCP connect timing as ICMP ping.
 * - Never invents a fake 0 jitter when fewer than 2 valid samples exist.
 * - Never labels TCP/HTTPS probe failure rate as universal network packet loss.
 */
class LatencyJitterLossEngine {

    suspend fun runLatencySequence(
        destination: String,
        count: Int = 6,
        timeoutMs: Int = 1800,
        activeNetwork: Network? = null,
        onProgress: (LatencySample, List<LatencySample>) -> Unit = { _, _ -> }
    ): Triple<LatencyAnalysisResult, JitterAnalysisResult, ProbeReliabilityResult> =
        withContext(Dispatchers.IO) {
            val cleanHost = destination.trim().ifBlank { "1.1.1.1" }
            val probeCount = count.coerceIn(2, 20)
            val resolvedAddr = runCatching {
                if (activeNetwork != null) activeNetwork.getByName(cleanHost) else InetAddress.getByName(cleanHost)
            }.getOrNull()

            val samples = mutableListOf<LatencySample>()
            var dominantMethod = ProbeMethod.NONE

            for (seq in 1..probeCount) {
                currentCoroutineContext().ensureActive()
                val probe = if (resolvedAddr != null) {
                    probeSingle(resolvedAddr, activeNetwork, timeoutMs)
                } else {
                    SingleProbeOutcome(ProbeMethod.NONE, null, "Hostname could not be resolved")
                }
                if (dominantMethod == ProbeMethod.NONE && probe.method != ProbeMethod.NONE) {
                    dominantMethod = probe.method
                }
                val sample = LatencySample(
                    seq = seq,
                    destination = cleanHost,
                    method = probe.method,
                    latencyMs = probe.rttMs,
                    succeeded = probe.rttMs != null,
                    errorMessage = probe.errorMessage
                )
                samples.add(sample)
                onProgress(sample, samples.toList())
                if (seq < probeCount) delay(200L)
            }

            val latency = buildLatencyResult(cleanHost, dominantMethod, samples)
            val jitter = buildJitterResult(samples)
            val reliability = buildProbeReliabilityResult(dominantMethod, samples)
            Triple(latency, jitter, reliability)
        }

    private data class SingleProbeOutcome(
        val method: ProbeMethod,
        val rttMs: Double?,
        val errorMessage: String? = null
    )

    private fun probeSingle(
        address: InetAddress,
        activeNetwork: Network?,
        timeoutMs: Int
    ): SingleProbeOutcome {
        val tcpPorts = listOf(443 to ProbeMethod.TCP_443, 80 to ProbeMethod.TCP_80, 53 to ProbeMethod.TCP_53)
        for ((port, method) in tcpPorts) {
            val rtt = runCatching {
                Socket().use { socket ->
                    activeNetwork?.bindSocket(socket)
                    val startNs = System.nanoTime()
                    socket.connect(InetSocketAddress(address, port), timeoutMs)
                    (System.nanoTime() - startNs) / 1_000_000.0
                }
            }.getOrNull()
            if (rtt != null) {
                return SingleProbeOutcome(method = method, rttMs = rtt)
            }
        }
        // Fallback: Java isReachable (ICMP if permitted by OS/device, else TCP echo port 7)
        val icmpRtt = runCatching {
            val startNs = System.nanoTime()
            val ok = address.isReachable(timeoutMs)
            if (ok) (System.nanoTime() - startNs) / 1_000_000.0 else null
        }.getOrNull()
        return if (icmpRtt != null) {
            SingleProbeOutcome(method = ProbeMethod.ICMP, rttMs = icmpRtt)
        } else {
            SingleProbeOutcome(
                method = ProbeMethod.TCP_443,
                rttMs = null,
                errorMessage = "Timed out on TCP 443/80/53 and ICMP"
            )
        }
    }

    companion object {
        fun buildLatencyResult(
            destination: String,
            fallbackMethod: ProbeMethod,
            samples: List<LatencySample>
        ): LatencyAnalysisResult {
            val valid = samples.mapNotNull { it.latencyMs }.filter { it.isFinite() && it >= 0.0 }
            val method = samples.firstOrNull { it.succeeded }?.method ?: fallbackMethod
            val failed = samples.count { !it.succeeded }
            return LatencyAnalysisResult(
                destination = destination,
                method = method,
                samples = samples,
                totalAttempts = samples.size,
                successCount = valid.size,
                failedCount = failed,
                minMs = valid.minOrNull(),
                maxMs = valid.maxOrNull(),
                avgMs = if (valid.isNotEmpty()) valid.average() else null,
                medianMs = calculateMedian(valid),
                latestMs = samples.lastOrNull { it.succeeded }?.latencyMs,
                errorMessage = if (valid.isEmpty()) {
                    "No response received from $destination across ${samples.size} probe(s)."
                } else null
            )
        }

        /**
         * Calculates jitter strictly as |Current RTT - Previous RTT| across successive valid samples.
         * Returns isInsufficientData = true and null average when fewer than 2 valid samples exist.
         */
        fun buildJitterResult(samples: List<LatencySample>): JitterAnalysisResult {
            val valid = samples.mapNotNull { it.latencyMs }.filter { it.isFinite() && it >= 0.0 }
            if (valid.size < 2) {
                return JitterAnalysisResult(
                    averageJitterMs = null,
                    minVariationMs = null,
                    maxVariationMs = null,
                    consecutiveDifferences = emptyList(),
                    validSampleCount = valid.size,
                    isInsufficientData = true
                )
            }
            val diffs = ArrayList<Double>(valid.size - 1)
            for (i in 1 until valid.size) {
                diffs.add(abs(valid[i] - valid[i - 1]))
            }
            return JitterAnalysisResult(
                averageJitterMs = diffs.average(),
                minVariationMs = diffs.minOrNull(),
                maxVariationMs = diffs.maxOrNull(),
                consecutiveDifferences = diffs,
                validSampleCount = valid.size,
                isInsufficientData = false
            )
        }

        /**
         * Calculates (Failed Probes / Total Probes) * 100.
         * Strictly labels TCP/HTTPS probes as "Probe failure rate" (never universal packet loss).
         */
        fun buildProbeReliabilityResult(
            method: ProbeMethod,
            samples: List<LatencySample>
        ): ProbeReliabilityResult {
            val total = samples.size
            val succeeded = samples.count { it.succeeded }
            val failed = total - succeeded
            val insufficient = total < 2
            val rate = if (insufficient) null else (failed.toDouble() / total.toDouble()) * 100.0
            val label = if (method.isIcmp) "Packet loss" else "Probe failure rate"
            val note = when {
                insufficient -> "Insufficient samples to calculate reliability (need at least 2 probes)."
                method.isIcmp -> "ICMP echo loss estimate. Some routers and servers filter ICMP packets."
                else -> "Measured via ${method.label}. A failed probe indicates destination/port timeout, not necessarily universal network packet loss."
            }
            return ProbeReliabilityResult(
                probeMethod = method,
                label = label,
                sentProbes = total,
                successfulProbes = succeeded,
                failedProbes = failed,
                failureRatePercent = rate,
                isInsufficientData = insufficient,
                note = note
            )
        }
    }
}
