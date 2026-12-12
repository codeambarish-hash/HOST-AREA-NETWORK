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

data class SpeedTestSummary(
    val downloadMbps: Double?,
    val uploadMbps: Double?,
    val pingMs: Double?,
    val jitterMs: Double?,
    val packetLossPercent: Double?,
    val durationMs: Long,
    val endpointLabel: String
)

class SpeedTestEngine(
    val endpoint: SpeedTestEndpoint = DEFAULT_ENDPOINT
) {

    companion object {
        val DEFAULT_ENDPOINT = SpeedTestEndpoint(
            id = "cloudflare-edge",
            label = "Cloudflare Edge HTTPS",
            downloadUrl = "https://speed.cloudflare.com/__down?bytes=5000000",
            fallbackDownloadUrl = "https://speed.cloudflare.com/__down?bytes=2000000",
            uploadUrl = "https://speed.cloudflare.com/__up",
            fallbackUploadUrl = "https://httpbin.org/post"
        )
    }

    suspend fun runFullTest(
        pingHost: String,
        runPing: Boolean = true,
        runDownload: Boolean = true,
        runUpload: Boolean = true,
        maxDurationSeconds: Long = 10L,
        currentTransportProvider: (() -> NetworkTransport)? = null,
        onProgress: (
            phase: SpeedTestPhase,
            progress: Float,
            liveMbps: Double,
            pingMs: Double?,
            jitterMs: Double?,
            loss: Double?,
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

        val clampedDurationSec = maxDurationSeconds.coerceIn(MonitoringConfig.MIN_ACTIVE_DURATION_SEC, 30L)
        val downloadCapSec = (clampedDurationSec * 0.55).coerceIn(3.5, 16.0)
        val uploadCapSec = (clampedDurationSec * 0.45).coerceIn(3.0, 12.0)

        fun ensureTransportStable() {
            if (initialTransport != null && currentTransportProvider != null) {
                val now = currentTransportProvider()
                if (now == NetworkTransport.NONE || now != initialTransport) {
                    throw HanErrorException(
                        HanError.NoActiveNetwork,
                        "Active network changed mid-test (${initialTransport.label} to ${now.label})."
                    )
                }
            }
        }

        try {
            currentCoroutineContext().ensureActive()
            ensureTransportStable()
            onProgress(SpeedTestPhase.PREPARING, 0.03f, 0.0, null, null, null, endpoint.label)

            var finalPingMs: Double? = null
            var finalJitterMs: Double? = null
            var finalPacketLoss: Double? = null

            // Phase 1: Latency (1 warm-up excluded + 6 timed probes -> median ping, consecutive jitter, packet loss)
            if (runPing) {
                onProgress(SpeedTestPhase.PING, 0.06f, 0.0, null, null, null, endpoint.label)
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
                    val medianNow = calculateMedian(rtts)
                    val jitterNow = calculateConsecutiveJitter(rtts)
                    val lossNow = calculatePacketLossPercent(failures, i + 1)
                    onProgress(
                        SpeedTestPhase.PING,
                        0.06f + 0.19f * ((i + 1).toFloat() / probeCount),
                        0.0,
                        medianNow,
                        jitterNow,
                        lossNow,
                        endpoint.label
                    )
                }

                if (rtts.isEmpty()) {
                    return@withContext Result.failure(
                        HanErrorException(
                            HanError.EndpointUnavailable(
                                endpointLabel = targetHost,
                                detail = "All $probeCount latency probes timed out or failed."
                            )
                        )
                    )
                }

                finalPingMs = calculateMedian(rtts)
                finalJitterMs = calculateConsecutiveJitter(rtts)
                finalPacketLoss = calculatePacketLossPercent(failures, probeCount)
            }

            // Phase 2: Chunked HTTPS Download Throughput (null if skipped or failed — never fake 0)
            currentCoroutineContext().ensureActive()
            ensureTransportStable()
            val downloadMbps = if (runDownload) {
                onProgress(SpeedTestPhase.DOWNLOAD, 0.25f, 0.0, finalPingMs, finalJitterMs, finalPacketLoss, endpoint.label)
                measureDownloadMbps(
                    maxDurationSec = downloadCapSec,
                    checkTransport = ::ensureTransportStable
                ) { stepFraction, currentMbps ->
                    onProgress(
                        SpeedTestPhase.DOWNLOAD,
                        0.25f + 0.43f * stepFraction,
                        currentMbps,
                        finalPingMs,
                        finalJitterMs,
                        finalPacketLoss,
                        endpoint.label
                    )
                }
            } else {
                null
            }

            // Phase 3: Chunked HTTPS Upload Throughput (null if skipped/failed/unsupported — never fake 0)
            currentCoroutineContext().ensureActive()
            ensureTransportStable()
            val uploadMbps = if (runUpload && endpoint.supportsUpload && endpoint.uploadUrl != null) {
                onProgress(SpeedTestPhase.UPLOAD, 0.68f, 0.0, finalPingMs, finalJitterMs, finalPacketLoss, endpoint.label)
                measureUploadMbps(
                    maxDurationSec = uploadCapSec,
                    checkTransport = ::ensureTransportStable
                ) { stepFraction, currentMbps ->
                    onProgress(
                        SpeedTestPhase.UPLOAD,
                        0.68f + 0.27f * stepFraction,
                        currentMbps,
                        finalPingMs,
                        finalJitterMs,
                        finalPacketLoss,
                        endpoint.label
                    )
                }
            } else {
                null
            }

            // If throughput was requested and every requested transfer phase failed, report failure cleanly.
            val throughputRequested = runDownload || runUpload
            val noThroughputMeasured = downloadMbps == null && uploadMbps == null
            if (throughputRequested && noThroughputMeasured && (!runPing || finalPingMs == null)) {
                return@withContext Result.failure(
                    HanErrorException(
                        HanError.EndpointUnavailable(
                            endpointLabel = endpoint.label,
                            detail = "Could not complete any requested HTTPS transfer phase."
                        )
                    )
                )
            }
            if (runDownload && downloadMbps == null && (!runUpload || uploadMbps == null)) {
                return@withContext Result.failure(
                    HanErrorException(
                        HanError.EndpointUnavailable(
                            endpointLabel = endpoint.label,
                            detail = "HTTPS download transfer did not complete with enough valid data."
                        )
                    )
                )
            }

            currentCoroutineContext().ensureActive()
            onProgress(SpeedTestPhase.FINALIZING, 0.97f, downloadMbps ?: uploadMbps ?: 0.0, finalPingMs, finalJitterMs, finalPacketLoss, endpoint.label)
            val durationMs = (System.nanoTime() - testStartNs) / 1_000_000L

            onProgress(SpeedTestPhase.COMPLETED, 1.0f, downloadMbps ?: uploadMbps ?: 0.0, finalPingMs, finalJitterMs, finalPacketLoss, endpoint.label)
            Result.success(
                SpeedTestSummary(
                    downloadMbps = downloadMbps,
                    uploadMbps = uploadMbps,
                    pingMs = finalPingMs,
                    jitterMs = finalJitterMs,
                    packetLossPercent = finalPacketLoss,
                    durationMs = durationMs,
                    endpointLabel = endpoint.label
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

    private suspend fun measureDownloadMbps(
        maxDurationSec: Double,
        checkTransport: () -> Unit,
        onSample: (Float, Double) -> Unit
    ): Double? {
        val urls = listOf(
            endpoint.downloadUrl,
            endpoint.fallbackDownloadUrl
        )
        for (urlStr in urls) {
            currentCoroutineContext().ensureActive()
            checkTransport()
            val connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 8000
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache, no-store")
            }
            val result = try {
                connection.connect()
                if (connection.responseCode !in 200..299) {
                    error("HTTP ${connection.responseCode}")
                }
                val expectedBytes = connection.contentLengthLong.takeIf { it > 0 } ?: 2_000_000L
                val buffer = ByteArray(32 * 1024)
                var totalBytes = 0L
                val startNs = System.nanoTime()
                var lastEmitNs = startNs
                connection.inputStream.use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        totalBytes += read
                        val nowNs = System.nanoTime()
                        val elapsedSec = ((nowNs - startNs) / 1_000_000_000.0).coerceAtLeast(0.01)
                        if ((nowNs - lastEmitNs) > 100_000_000L) {
                            checkTransport()
                            val mbps = calculateThroughputMbps(totalBytes, elapsedSec) ?: 0.0
                            val frac = (totalBytes.toFloat() / expectedBytes.toFloat()).coerceIn(0.05f, 0.98f)
                            onSample(frac, mbps)
                            lastEmitNs = nowNs
                        }
                        if (elapsedSec >= maxDurationSec) break
                    }
                }
                val totalSec = (System.nanoTime() - startNs) / 1_000_000_000.0
                // Require non-trivial duration and at least 64 KB so tiny responses do not distort throughput
                if (totalBytes < 64 * 1024 || totalSec < 0.05) null else {
                    val finalMbps = calculateThroughputMbps(totalBytes, totalSec)
                    if (finalMbps != null) onSample(1.0f, finalMbps)
                    finalMbps
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (he: HanErrorException) {
                throw he
            } catch (_: Throwable) {
                null
            } finally {
                connection.disconnect()
            }
            if (result != null && result > 0.01) return result
        }
        return null
    }

    private suspend fun measureUploadMbps(
        maxDurationSec: Double,
        checkTransport: () -> Unit,
        onSample: (Float, Double) -> Unit
    ): Double? {
        val uploadUrls = listOfNotNull(endpoint.uploadUrl, endpoint.fallbackUploadUrl)
        val payloadSize = 512 * 1024
        val chunk = ByteArray(16 * 1024).also { SecureRandom().nextBytes(it) }

        for (urlStr in uploadUrls) {
            currentCoroutineContext().ensureActive()
            checkTransport()
            val connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 8000
                requestMethod = "POST"
                doOutput = true
                useCaches = false
                setFixedLengthStreamingMode(payloadSize)
                setRequestProperty("Content-Type", "application/octet-stream")
                setRequestProperty("Cache-Control", "no-cache, no-store")
            }
            val result = try {
                val startNs = System.nanoTime()
                var sent = 0L
                connection.outputStream.use { out: OutputStream ->
                    while (sent < payloadSize) {
                        currentCoroutineContext().ensureActive()
                        val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.01)
                        if (elapsedSec >= maxDurationSec) break
                        val toWrite = minOf(chunk.size.toLong(), payloadSize - sent).toInt()
                        out.write(chunk, 0, toWrite)
                        sent += toWrite
                        val mbps = calculateThroughputMbps(sent, elapsedSec) ?: 0.0
                        onSample((sent.toFloat() / payloadSize).coerceIn(0.05f, 0.95f), mbps)
                    }
                    out.flush()
                }
                checkTransport()
                val responseCode = connection.responseCode
                val totalSec = (System.nanoTime() - startNs) / 1_000_000_000.0
                if (responseCode !in 200..299 || sent < 64 * 1024 || totalSec < 0.05) null else {
                    val finalMbps = calculateThroughputMbps(sent, totalSec)
                    if (finalMbps != null) onSample(1.0f, finalMbps)
                    finalMbps
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (he: HanErrorException) {
                throw he
            } catch (_: Throwable) {
                null
            } finally {
                connection.disconnect()
            }
            if (result != null && result > 0.01) return result
        }
        // Spec Section 9.1 & 26.8: If upload fails or is unsupported, return null (Unavailable), never 0
        return null
    }
}
