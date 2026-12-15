package com.example.data.telemetry

import com.example.data.local.NetworkTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.SecureRandom
import kotlin.math.ceil

data class SpeedTestSummary(
    val downloadMbps: Double?,
    val uploadMbps: Double?,
    val pingMs: Double?,
    val jitterMs: Double?,
    val packetLossPercent: Double?,
    val durationMs: Long,
    val endpointLabel: String,
    val downloadDurationSeconds: Double = SpeedTestEngine.EXACT_PHASE_SECONDS,
    val uploadDurationSeconds: Double = SpeedTestEngine.EXACT_PHASE_SECONDS,
    val downloadSampleCount: Int = 0,
    val uploadSampleCount: Int = 0
)

private data class TimedDirectionResult(
    val averageMbps: Double?,
    val durationSeconds: Double,
    val validSampleCount: Int,
    val endpointUnavailableReason: String? = null
)

/**
 * Real transfer-based HTTPS speed test engine implementing separate exact 8-second
 * measurement windows for Download and Upload.
 *
 * Each valid sample is computed strictly from real transferred bytes:
 *   Speed (Mbps) = (Transferred Bytes * 8) / (Elapsed Seconds * 1,000,000)
 * Final average speed is the arithmetic mean of valid samples:
 *   Final Average Speed = Sum of Valid Speed Samples / Number of Valid Samples
 *
 * Intermediate Mbps samples are NEVER emitted to the UI during execution; only phase,
 * progress fraction, and countdown remaining seconds are reported.
 */
class SpeedTestEngine(
    val endpoint: SpeedTestEndpoint = DEFAULT_ENDPOINT
) {

    companion object {
        const val EXACT_PHASE_SECONDS: Double = 8.0
        const val EXACT_PHASE_NANOS: Long = 8_000_000_000L
        const val SAMPLE_INTERVAL_NANOS: Long = 500_000_000L // 500 ms interval sampling

        /**
         * Cloudflare Edge public HTTPS speed-test endpoint:
         * Test payloads are streamed in-memory only and never tied to user accounts or saved places.
         */
        val DEFAULT_ENDPOINT = SpeedTestEndpoint(
            id = "cloudflare-edge",
            label = "Cloudflare Edge HTTPS (speed.cloudflare.com)",
            downloadUrl = "https://speed.cloudflare.com/__down?bytes=25000000",
            fallbackDownloadUrl = "https://speed.cloudflare.com/__down?bytes=10000000",
            uploadUrl = "https://speed.cloudflare.com/__up",
            fallbackUploadUrl = "https://httpbin.org/post"
        )
    }

    suspend fun runFullTest(
        pingHost: String,
        runPing: Boolean = true,
        runDownload: Boolean = true,
        runUpload: Boolean = true,
        @Suppress("UNUSED_PARAMETER")
        maxDurationSeconds: Long = 16L,
        currentTransportProvider: (() -> NetworkTransport)? = null,
        onProgress: (
            phase: SpeedTestPhase,
            overallProgress: Float,
            phaseProgress: Float,
            remainingSeconds: Int,
            endpointLabel: String
        ) -> Unit
    ): Result<SpeedTestSummary> = withContext(Dispatchers.IO) {
        val testStartNs = System.nanoTime()
        if (!runPing && !runDownload && !runUpload) {
            return@withContext Result.failure(
                HanErrorException(
                    HanError.InvalidData("All speed test phases (ping, download, upload) are disabled.")
                )
            )
        }

        val initialTransport = currentTransportProvider?.invoke()
        if (initialTransport == NetworkTransport.NONE) {
            return@withContext Result.failure(HanErrorException(HanError.NoActiveNetwork))
        }

        fun ensureTransportStable() {
            if (initialTransport != null && currentTransportProvider != null) {
                val now = currentTransportProvider()
                if (now == NetworkTransport.NONE || now != initialTransport) {
                    throw HanErrorException(
                        HanError.TestInterrupted(
                            "Active network changed mid-test (${initialTransport.label} to ${now.label})."
                        )
                    )
                }
            }
        }

        try {
            currentCoroutineContext().ensureActive()
            ensureTransportStable()
            onProgress(SpeedTestPhase.PREPARING, 0.02f, 0f, 0, endpoint.label)

            var finalPingMs: Double? = null
            var finalJitterMs: Double? = null
            var finalPacketLoss: Double? = null

            // Phase 1: Latency (1 warm-up excluded + 6 timed probes)
            if (runPing) {
                onProgress(SpeedTestPhase.PING, 0.04f, 0f, 0, endpoint.label)
                val targetHost = pingHost.trim().ifBlank { "1.1.1.1" }
                measureTcpConnectMs(targetHost, 443, 1500)
                currentCoroutineContext().ensureActive()
                ensureTransportStable()

                val probeCount = 6
                val rtts = mutableListOf<Double>()
                var failures = 0

                for (i in 0 until probeCount) {
                    currentCoroutineContext().ensureActive()
                    ensureTransportStable()
                    val rtt = measureTcpConnectMs(targetHost, 443, 1800)
                        ?: measureTcpConnectMs("8.8.8.8", 443, 1800)
                    if (rtt != null) {
                        rtts.add(rtt)
                    } else {
                        failures++
                    }
                    val frac = (i + 1).toFloat() / probeCount
                    onProgress(
                        SpeedTestPhase.PING,
                        0.04f + 0.08f * frac,
                        frac,
                        0,
                        endpoint.label
                    )
                }

                if (rtts.isEmpty()) {
                    return@withContext Result.failure(
                        HanErrorException(
                            HanError.EndpointUnavailable(
                                endpointLabel = targetHost,
                                detail = "Latency endpoint $targetHost is unavailable (all $probeCount probes failed)."
                            )
                        )
                    )
                }

                finalPingMs = calculateMedian(rtts)
                finalJitterMs = calculateConsecutiveJitter(rtts)
                finalPacketLoss = calculatePacketLossPercent(failures, probeCount)
            }

            // Phase 2: Exact 8-second Download Measurement
            currentCoroutineContext().ensureActive()
            ensureTransportStable()
            val downloadResult = if (runDownload) {
                onProgress(SpeedTestPhase.DOWNLOAD, 0.12f, 0f, 8, endpoint.label)
                measureDownload8Seconds(checkTransport = ::ensureTransportStable) { phaseFraction, remainingSec ->
                    onProgress(
                        SpeedTestPhase.DOWNLOAD,
                        0.12f + 0.43f * phaseFraction,
                        phaseFraction,
                        remainingSec,
                        endpoint.label
                    )
                }
            } else {
                TimedDirectionResult(null, 0.0, 0)
            }

            // Phase 3: Exact 8-second Upload Measurement
            currentCoroutineContext().ensureActive()
            ensureTransportStable()
            val uploadResult = if (runUpload && endpoint.supportsUpload && endpoint.uploadUrl != null) {
                onProgress(SpeedTestPhase.UPLOAD, 0.55f, 0f, 8, endpoint.label)
                measureUpload8Seconds(checkTransport = ::ensureTransportStable) { phaseFraction, remainingSec ->
                    onProgress(
                        SpeedTestPhase.UPLOAD,
                        0.55f + 0.42f * phaseFraction,
                        phaseFraction,
                        remainingSec,
                        endpoint.label
                    )
                }
            } else {
                TimedDirectionResult(null, 0.0, 0)
            }

            // Fail clearly if requested throughput transfers could not reach any test endpoint
            if (runDownload && downloadResult.averageMbps == null && (!runUpload || uploadResult.averageMbps == null)) {
                val reason = downloadResult.endpointUnavailableReason
                    ?: uploadResult.endpointUnavailableReason
                    ?: "Test endpoint ${endpoint.label} is unavailable or did not transfer enough valid bytes."
                val mappedError = if (reason.contains("timed out", ignoreCase = true) ||
                    reason.contains("timeout", ignoreCase = true)
                ) {
                    HanError.ConnectionTooSlow(reason)
                } else {
                    HanError.EndpointUnavailable(
                        endpointLabel = endpoint.label,
                        detail = reason
                    )
                }
                return@withContext Result.failure(HanErrorException(mappedError))
            }

            currentCoroutineContext().ensureActive()
            onProgress(SpeedTestPhase.FINALIZING, 0.98f, 1f, 0, endpoint.label)
            val durationMs = (System.nanoTime() - testStartNs) / 1_000_000L

            onProgress(SpeedTestPhase.COMPLETED, 1.0f, 1f, 0, endpoint.label)
            Result.success(
                SpeedTestSummary(
                    downloadMbps = downloadResult.averageMbps,
                    uploadMbps = uploadResult.averageMbps,
                    pingMs = finalPingMs,
                    jitterMs = finalJitterMs,
                    packetLossPercent = finalPacketLoss,
                    durationMs = durationMs,
                    endpointLabel = endpoint.label,
                    downloadDurationSeconds = downloadResult.durationSeconds,
                    uploadDurationSeconds = uploadResult.durationSeconds,
                    downloadSampleCount = downloadResult.validSampleCount,
                    uploadSampleCount = uploadResult.validSampleCount
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val hanError = t.toHanError("speed test")
            Result.failure(HanErrorException(hanError, cause = t))
        }
    }

    private fun measureTcpConnectMs(host: String, port: Int, timeoutMs: Int): Double? {
        return runCatching {
            Socket().use { socket ->
                val startNs = System.nanoTime()
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                (System.nanoTime() - startNs) / 1_000_000.0
            }
        }.getOrNull()
    }

    /**
     * Runs real HTTPS downloads continuously across an exact 8.0-second window.
     * Collects transferred-byte samples at 500 ms intervals and returns their arithmetic mean.
     */
    private suspend fun measureDownload8Seconds(
        checkTransport: () -> Unit,
        onTick: (phaseFraction: Float, remainingSeconds: Int) -> Unit
    ): TimedDirectionResult {
        val urls = listOf(endpoint.downloadUrl, endpoint.fallbackDownloadUrl)
        val buffer = ByteArray(32 * 1024)
        var lastError: String? = null

        for (urlStr in urls) {
            currentCoroutineContext().ensureActive()
            checkTransport()

            val samples = mutableListOf<Double>()
            var totalBytes = 0L
            var windowStartNs: Long? = null
            var intervalStartNs = 0L
            var intervalBytes = 0L
            var lastTickRemaining = 8
            var anyConnectionSucceeded = false

            while (true) {
                currentCoroutineContext().ensureActive()
                checkTransport()

                val startedAt = windowStartNs
                if (startedAt != null && (System.nanoTime() - startedAt) >= EXACT_PHASE_NANOS) {
                    break
                }

                val remainingMsForSocket = if (startedAt != null) {
                    ((EXACT_PHASE_NANOS - (System.nanoTime() - startedAt)) / 1_000_000L).coerceIn(1500L, 8000L).toInt()
                } else {
                    6000
                }

                val connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = remainingMsForSocket
                    requestMethod = "GET"
                    useCaches = false
                    setRequestProperty("Cache-Control", "no-cache, no-store")
                }

                val streamSucceeded = try {
                    connection.connect()
                    val code = connection.responseCode
                    if (code !in 200..299) {
                        lastError = "Download endpoint returned HTTP $code."
                        false
                    } else {
                        anyConnectionSucceeded = true
                        if (windowStartNs == null) {
                            val now = System.nanoTime()
                            windowStartNs = now
                            intervalStartNs = now
                        }
                        val winStart = windowStartNs!!

                        connection.inputStream.use { input ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                totalBytes += read
                                intervalBytes += read

                                val nowNs = System.nanoTime()
                                val elapsedNs = nowNs - winStart
                                val intervalElapsedNs = nowNs - intervalStartNs

                                if (intervalElapsedNs >= SAMPLE_INTERVAL_NANOS) {
                                    checkTransport()
                                    val intervalSec = intervalElapsedNs / 1_000_000_000.0
                                    calculateThroughputMbps(intervalBytes, intervalSec)?.let { mbps ->
                                        samples.add(mbps)
                                    }
                                    intervalStartNs = nowNs
                                    intervalBytes = 0L

                                    val fraction = (elapsedNs.toDouble() / EXACT_PHASE_NANOS.toDouble())
                                        .toFloat()
                                        .coerceIn(0f, 1f)
                                    val remainingSec = ceil(
                                        ((EXACT_PHASE_NANOS - elapsedNs).coerceAtLeast(0L)) / 1_000_000_000.0
                                    ).toInt().coerceIn(0, 8)
                                    if (remainingSec != lastTickRemaining || fraction < 1f) {
                                        lastTickRemaining = remainingSec
                                        onTick(fraction, remainingSec)
                                    }
                                }

                                if (elapsedNs >= EXACT_PHASE_NANOS) break
                            }
                        }
                        true
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (he: HanErrorException) {
                    throw he
                } catch (t: Throwable) {
                    lastError = t.message ?: "Unable to connect to download test endpoint."
                    false
                } finally {
                    connection.disconnect()
                }

                if (!streamSucceeded && !anyConnectionSucceeded) {
                    // Try fallback endpoint if initial connect failed
                    break
                }
                val startedNow = windowStartNs
                if (startedNow != null && (System.nanoTime() - startedNow) >= EXACT_PHASE_NANOS) {
                    break
                }
                if (!streamSucceeded) {
                    // Mid-window error after some samples were already collected; stop cleanly
                    break
                }
            }

            // Capture any trailing partial interval with meaningful transferred bytes
            val winStart = windowStartNs
            if (winStart != null) {
                val endNs = System.nanoTime()
                val trailingSec = (endNs - intervalStartNs) / 1_000_000_000.0
                if (intervalBytes >= 16 * 1024 && trailingSec >= 0.1) {
                    calculateThroughputMbps(intervalBytes, trailingSec)?.let { samples.add(it) }
                }
                val actualDurationSec = ((endNs - winStart) / 1_000_000_000.0).coerceAtLeast(0.05)
                val meanMbps = calculateArithmeticMeanMbps(samples)
                    ?: if (totalBytes >= 64 * 1024) calculateThroughputMbps(totalBytes, actualDurationSec) else null

                if (meanMbps != null && meanMbps > 0.01) {
                    onTick(1.0f, 0)
                    return TimedDirectionResult(
                        averageMbps = meanMbps,
                        durationSeconds = actualDurationSec.coerceAtMost(EXACT_PHASE_SECONDS + 0.5),
                        validSampleCount = samples.size.coerceAtLeast(1)
                    )
                }
            }
        }

        return TimedDirectionResult(
            averageMbps = null,
            durationSeconds = 0.0,
            validSampleCount = 0,
            endpointUnavailableReason = lastError ?: "Download test endpoint is unavailable."
        )
    }

    /**
     * Runs real HTTPS POST uploads across an exact 8.0-second window.
     * Measures actual confirmed transferred bytes per upload cycle / interval and computes
     * the arithmetic mean of valid Mbps samples.
     */
    private suspend fun measureUpload8Seconds(
        checkTransport: () -> Unit,
        onTick: (phaseFraction: Float, remainingSeconds: Int) -> Unit
    ): TimedDirectionResult {
        val uploadUrls = listOfNotNull(endpoint.uploadUrl, endpoint.fallbackUploadUrl)
        val payloadSize = 512 * 1024 // 512 KB per POST burst so multiple confirmed bursts fill 8 seconds
        val chunk = ByteArray(16 * 1024).also { SecureRandom().nextBytes(it) }
        var lastError: String? = null

        for (urlStr in uploadUrls) {
            currentCoroutineContext().ensureActive()
            checkTransport()

            val samples = mutableListOf<Double>()
            var totalConfirmedBytes = 0L
            var windowStartNs: Long? = null
            var anyRequestSucceeded = false

            while (true) {
                currentCoroutineContext().ensureActive()
                checkTransport()

                val startedAt = windowStartNs
                if (startedAt != null && (System.nanoTime() - startedAt) >= EXACT_PHASE_NANOS) {
                    break
                }

                val remainingMs = if (startedAt != null) {
                    ((EXACT_PHASE_NANOS - (System.nanoTime() - startedAt)) / 1_000_000L).coerceIn(1500L, 8000L).toInt()
                } else {
                    6000
                }

                val connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = remainingMs
                    requestMethod = "POST"
                    doOutput = true
                    useCaches = false
                    setFixedLengthStreamingMode(payloadSize)
                    setRequestProperty("Content-Type", "application/octet-stream")
                    setRequestProperty("Cache-Control", "no-cache, no-store")
                }

                val burstSucceeded = try {
                    val burstStartNs = System.nanoTime()
                    if (windowStartNs == null) {
                        windowStartNs = burstStartNs
                    }
                    val winStart = windowStartNs!!

                    var sent = 0L
                    var burstIntervalStartNs = burstStartNs
                    var burstIntervalBytes = 0L
                    val pendingBurstSamples = mutableListOf<Double>()

                    connection.outputStream.use { out: OutputStream ->
                        while (sent < payloadSize) {
                            currentCoroutineContext().ensureActive()
                            val toWrite = minOf(chunk.size.toLong(), payloadSize - sent).toInt()
                            out.write(chunk, 0, toWrite)
                            sent += toWrite
                            burstIntervalBytes += toWrite

                            val nowNs = System.nanoTime()
                            val elapsedWinNs = nowNs - winStart
                            val intervalNs = nowNs - burstIntervalStartNs
                            if (intervalNs >= SAMPLE_INTERVAL_NANOS) {
                                calculateThroughputMbps(burstIntervalBytes, intervalNs / 1_000_000_000.0)
                                    ?.let { pendingBurstSamples.add(it) }
                                burstIntervalStartNs = nowNs
                                burstIntervalBytes = 0L

                                val frac = (elapsedWinNs.toDouble() / EXACT_PHASE_NANOS.toDouble())
                                    .toFloat().coerceIn(0f, 1f)
                                val remSec = ceil(
                                    ((EXACT_PHASE_NANOS - elapsedWinNs).coerceAtLeast(0L)) / 1_000_000_000.0
                                ).toInt().coerceIn(0, 8)
                                onTick(frac, remSec)
                            }
                        }
                        out.flush()
                    }

                    checkTransport()
                    val code = connection.responseCode
                    val burstEndNs = System.nanoTime()
                    val burstSec = ((burstEndNs - burstStartNs) / 1_000_000_000.0).coerceAtLeast(0.02)

                    if (code in 200..299 && sent == payloadSize.toLong()) {
                        anyRequestSucceeded = true
                        totalConfirmedBytes += sent
                        // Confirm burst speed from end-to-end HTTP 2xx acknowledgement
                        calculateThroughputMbps(sent, burstSec)?.let { samples.add(it) }

                        val elapsedWinNs = burstEndNs - winStart
                        val frac = (elapsedWinNs.toDouble() / EXACT_PHASE_NANOS.toDouble())
                            .toFloat().coerceIn(0f, 1f)
                        val remSec = ceil(
                            ((EXACT_PHASE_NANOS - elapsedWinNs).coerceAtLeast(0L)) / 1_000_000_000.0
                        ).toInt().coerceIn(0, 8)
                        onTick(frac, remSec)
                        true
                    } else {
                        lastError = "Upload endpoint returned HTTP $code."
                        false
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (he: HanErrorException) {
                    throw he
                } catch (t: Throwable) {
                    lastError = t.message ?: "Unable to reach upload test endpoint."
                    false
                } finally {
                    connection.disconnect()
                }

                if (!burstSucceeded && !anyRequestSucceeded) {
                    break
                }
                val startedNow = windowStartNs
                if (startedNow != null && (System.nanoTime() - startedNow) >= EXACT_PHASE_NANOS) {
                    break
                }
                if (!burstSucceeded) {
                    break
                }
            }

            val winStart = windowStartNs
            if (winStart != null && totalConfirmedBytes >= 64 * 1024) {
                val actualDurationSec = ((System.nanoTime() - winStart) / 1_000_000_000.0).coerceAtLeast(0.05)
                val meanMbps = calculateArithmeticMeanMbps(samples)
                    ?: calculateThroughputMbps(totalConfirmedBytes, actualDurationSec)

                if (meanMbps != null && meanMbps > 0.01) {
                    onTick(1.0f, 0)
                    return TimedDirectionResult(
                        averageMbps = meanMbps,
                        durationSeconds = actualDurationSec.coerceAtMost(EXACT_PHASE_SECONDS + 1.0),
                        validSampleCount = samples.size.coerceAtLeast(1)
                    )
                }
            }
        }

        return TimedDirectionResult(
            averageMbps = null,
            durationSeconds = 0.0,
            validSampleCount = 0,
            endpointUnavailableReason = lastError ?: "Upload test endpoint is unavailable."
        )
    }
}
