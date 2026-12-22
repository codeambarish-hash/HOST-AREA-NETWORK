package com.example.diagnostics

import android.net.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Real HTTPS connectivity diagnostic runner:
 * - Strictly preserves default TLS certificate & hostname verification (never trusts all certs).
 * - Measures TCP connect time, TLS handshake duration, negotiated protocol/cipher,
 *   safe HTTPS-only redirect handling (max 3 hops), HTTP response status, and total duration.
 * - Closes every socket/connection cleanly in finally/use blocks.
 */
class HttpsDiagnosticsRunner {

    suspend fun runHttpsCheck(
        targetUrl: String,
        activeNetwork: Network?,
        connectTimeoutMs: Int = 3500,
        readTimeoutMs: Int = 3500
    ): HttpsDiagnosticResult = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeHttpsUrl(targetUrl)
            ?: return@withContext HttpsDiagnosticResult(
                url = targetUrl,
                connected = false,
                httpStatusCode = null,
                connectTimeMs = null,
                tlsHandshakeMs = null,
                totalDurationMs = null,
                tlsProtocol = null,
                cipherSuite = null,
                errorMessage = "Only valid https:// URLs are permitted."
            )

        val parsed = runCatching { URL(normalizedUrl) }.getOrElse {
            return@withContext HttpsDiagnosticResult(
                url = normalizedUrl,
                connected = false,
                httpStatusCode = null,
                connectTimeMs = null,
                tlsHandshakeMs = null,
                totalDurationMs = null,
                tlsProtocol = null,
                cipherSuite = null,
                errorMessage = "Invalid URL format."
            )
        }

        val host = parsed.host
        val port = if (parsed.port > 0) parsed.port else 443

        // Step 1: Measure real TCP connect + verified TLS handshake timing
        var tcpConnectMs: Double? = null
        var tlsHandshakeMs: Double? = null
        var tlsProtocol: String? = null
        var cipherSuite: String? = null
        var tlsError: String? = null
        var tlsTimedOut = false

        runCatching {
            val rawSocket = Socket()
            try {
                activeNetwork?.bindSocket(rawSocket)
                val tcpStart = System.nanoTime()
                rawSocket.connect(InetSocketAddress(host, port), connectTimeoutMs)
                tcpConnectMs = (System.nanoTime() - tcpStart) / 1_000_000.0
                rawSocket.soTimeout = readTimeoutMs

                val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val sslSocket = sslFactory.createSocket(rawSocket, host, port, true) as SSLSocket
                sslSocket.use { secure ->
                    val tlsStart = System.nanoTime()
                    secure.startHandshake()
                    val session = secure.session
                    val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
                    if (!verifier.verify(host, session)) {
                        throw SSLException("TLS hostname verification failed for $host")
                    }
                    tlsHandshakeMs = (System.nanoTime() - tlsStart) / 1_000_000.0
                    tlsProtocol = session.protocol
                    cipherSuite = session.cipherSuite
                }
            } finally {
                runCatching { rawSocket.close() }
            }
        }.onFailure { ex ->
            tlsTimedOut = ex is SocketTimeoutException
            tlsError = when (ex) {
                is SSLException -> "TLS verification failed: ${ex.message ?: "untrusted certificate"}"
                is SocketTimeoutException -> "TLS connection timed out after ${connectTimeoutMs} ms"
                else -> ex.message ?: "HTTPS handshake failed"
            }
        }

        if (tlsError != null) {
            return@withContext HttpsDiagnosticResult(
                url = normalizedUrl,
                connected = false,
                httpStatusCode = null,
                connectTimeMs = tcpConnectMs,
                tlsHandshakeMs = tlsHandshakeMs,
                totalDurationMs = null,
                tlsProtocol = tlsProtocol,
                cipherSuite = cipherSuite,
                timedOut = tlsTimedOut,
                errorMessage = tlsError
            )
        }

        // Step 2: Real HTTPS request with manual HTTPS-only redirects (max 3 hops)
        val totalStart = System.nanoTime()
        var currentUrl = normalizedUrl
        var redirects = 0
        var lastStatusCode: Int? = null
        var requestError: String? = null
        var reqTimedOut = false

        try {
            while (redirects <= MAX_REDIRECTS) {
                val urlObj = URL(currentUrl)
                if (!urlObj.protocol.equals("https", ignoreCase = true)) {
                    requestError = "Redirect downgraded away from HTTPS (blocked for safety)."
                    break
                }
                val conn = (if (activeNetwork != null) {
                    activeNetwork.openConnection(urlObj)
                } else {
                    urlObj.openConnection()
                }) as HttpsURLConnection

                try {
                    conn.requestMethod = "GET"
                    conn.instanceFollowRedirects = false
                    conn.connectTimeout = connectTimeoutMs
                    conn.readTimeout = readTimeoutMs
                    conn.useCaches = false
                    conn.setRequestProperty("Accept", "*/*")
                    conn.setRequestProperty("Connection", "close")

                    val code = conn.responseCode
                    lastStatusCode = code
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        val location = conn.getHeaderField("Location")
                        if (!location.isNullOrBlank() && redirects < MAX_REDIRECTS) {
                            val nextUrl = URL(urlObj, location).toString()
                            if (!nextUrl.startsWith("https://", ignoreCase = true)) {
                                requestError = "Redirect to non-HTTPS target blocked."
                                break
                            }
                            currentUrl = nextUrl
                            redirects++
                            continue
                        }
                    }
                    // Safely drain/close stream without downloading large bodies
                    val stream = runCatching {
                        if (code >= 400) conn.errorStream else conn.inputStream
                    }.getOrNull()
                    stream?.use { it.read(ByteArray(256)) }
                    break
                } finally {
                    conn.disconnect()
                }
            }
        } catch (ex: SocketTimeoutException) {
            reqTimedOut = true
            requestError = "HTTPS request timed out after ${readTimeoutMs} ms"
        } catch (ex: SSLException) {
            requestError = "TLS certificate error: ${ex.message ?: "verification failed"}"
        } catch (ex: Exception) {
            requestError = ex.message ?: "HTTPS request failed"
        }

        val totalMs = (System.nanoTime() - totalStart) / 1_000_000.0
        val ok = lastStatusCode != null && requestError == null

        HttpsDiagnosticResult(
            url = normalizedUrl,
            connected = ok,
            httpStatusCode = lastStatusCode,
            connectTimeMs = tcpConnectMs,
            tlsHandshakeMs = tlsHandshakeMs,
            totalDurationMs = if (ok || lastStatusCode != null) totalMs else null,
            tlsProtocol = tlsProtocol,
            cipherSuite = cipherSuite,
            redirectCount = redirects,
            timedOut = reqTimedOut,
            errorMessage = requestError
        )
    }

    companion object {
        private const val MAX_REDIRECTS = 3

        fun normalizeHttpsUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val candidate = if (trimmed.startsWith("https://", ignoreCase = true)) {
                trimmed
            } else if (trimmed.startsWith("http://", ignoreCase = true)) {
                return null // Never silently downgrade or accept plaintext HTTP
            } else {
                "https://$trimmed"
            }
            return runCatching {
                val u = URL(candidate)
                if (u.protocol.equals("https", ignoreCase = true) && u.host.isNotBlank()) candidate else null
            }.getOrNull()
        }
    }
}
