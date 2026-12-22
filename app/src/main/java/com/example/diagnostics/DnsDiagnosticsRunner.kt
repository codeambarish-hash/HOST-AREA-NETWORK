package com.example.diagnostics

import android.net.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom

/**
 * Pure/native DNS diagnostics runner using Android Network-bound resolution:
 * - System resolver via Network.getAllByName() (or InetAddress.getAllByName fallback)
 * - Explicit resolver IPs (8.8.8.8, 1.1.1.1, 9.9.9.9, custom IP) via RFC 1035 UDP query
 *   with automatic TCP fallback when the TC (truncated) bit is set.
 * Supports IPv4 (A) and IPv6 (AAAA) records, configurable timeouts & retries, and zero API keys.
 */
class DnsDiagnosticsRunner {

    private val random = SecureRandom()

    suspend fun runQuery(
        domain: String,
        resolverIp: String?,
        resolverLabel: String,
        activeNetwork: Network?,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        retries: Int = DEFAULT_RETRIES
    ): DnsQueryResult = withContext(Dispatchers.IO) {
        val cleanDomain = domain.trim().ifBlank { "dns.google" }
        val maxAttempts = (retries.coerceIn(0, 3)) + 1
        var lastError: String? = null
        var lastTimedOut = false
        var attemptsUsed = 0

        for (attempt in 1..maxAttempts) {
            currentCoroutineContext().ensureActive()
            attemptsUsed = attempt
            val outcome = if (resolverIp.isNullOrBlank()) {
                querySystemResolver(cleanDomain, activeNetwork, timeoutMs)
            } else {
                queryExplicitResolver(cleanDomain, resolverIp.trim(), activeNetwork, timeoutMs)
            }
            if (outcome.success) {
                return@withContext outcome.copy(
                    resolverLabel = resolverLabel,
                    attempts = attemptsUsed
                )
            }
            lastError = outcome.errorMessage
            lastTimedOut = outcome.timedOut
        }

        DnsQueryResult(
            resolverAddress = resolverIp?.trim().takeUnless { it.isNullOrBlank() } ?: "System",
            resolverLabel = resolverLabel,
            domain = cleanDomain,
            success = false,
            responseTimeMs = null,
            resolvedAddresses = emptyList(),
            errorMessage = lastError ?: "DNS resolution failed",
            timedOut = lastTimedOut,
            attempts = attemptsUsed,
            queryMethod = if (resolverIp.isNullOrBlank()) "System DNS" else "DNS UDP/TCP (port 53)",
            timestampMillis = System.currentTimeMillis()
        )
    }

    suspend fun compareResolvers(
        domain: String,
        targets: List<Pair<String, String?>>, // (label, ipOrNullForSystem)
        activeNetwork: Network?,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        retries: Int = 1
    ): List<DnsQueryResult> = withContext(Dispatchers.IO) {
        targets.map { (label, ip) ->
            currentCoroutineContext().ensureActive()
            runQuery(
                domain = domain,
                resolverIp = ip,
                resolverLabel = label,
                activeNetwork = activeNetwork,
                timeoutMs = timeoutMs,
                retries = retries
            )
        }
    }

    private suspend fun querySystemResolver(
        domain: String,
        activeNetwork: Network?,
        timeoutMs: Int
    ): DnsQueryResult {
        val startNs = System.nanoTime()
        val result = withTimeoutOrNull(timeoutMs.toLong()) {
            runCatching {
                val addrs = if (activeNetwork != null) {
                    activeNetwork.getAllByName(domain)
                } else {
                    InetAddress.getAllByName(domain)
                }
                addrs.mapNotNull { it.hostAddress }.distinct()
            }
        }
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        if (result == null) {
            return DnsQueryResult(
                resolverAddress = "System",
                resolverLabel = "System DNS",
                domain = domain,
                success = false,
                responseTimeMs = null,
                resolvedAddresses = emptyList(),
                errorMessage = "Lookup timed out after ${timeoutMs} ms",
                timedOut = true,
                queryMethod = "System DNS"
            )
        }
        return result.fold(
            onSuccess = { ips ->
                DnsQueryResult(
                    resolverAddress = "System",
                    resolverLabel = "System DNS",
                    domain = domain,
                    success = ips.isNotEmpty(),
                    responseTimeMs = if (ips.isNotEmpty()) elapsedMs else null,
                    resolvedAddresses = ips,
                    errorMessage = if (ips.isEmpty()) "No A/AAAA records returned" else null,
                    queryMethod = "System DNS"
                )
            },
            onFailure = { ex ->
                DnsQueryResult(
                    resolverAddress = "System",
                    resolverLabel = "System DNS",
                    domain = domain,
                    success = false,
                    responseTimeMs = null,
                    resolvedAddresses = emptyList(),
                    errorMessage = ex.message ?: "Unknown DNS error",
                    queryMethod = "System DNS"
                )
            }
        )
    }

    private fun queryExplicitResolver(
        domain: String,
        resolverIp: String,
        activeNetwork: Network?,
        timeoutMs: Int
    ): DnsQueryResult {
        val resolverAddr = runCatching {
            InetAddress.getByName(resolverIp)
        }.getOrElse {
            return DnsQueryResult(
                resolverAddress = resolverIp,
                resolverLabel = resolverIp,
                domain = domain,
                success = false,
                responseTimeMs = null,
                resolvedAddresses = emptyList(),
                errorMessage = "Invalid resolver address: $resolverIp",
                queryMethod = "DNS UDP/TCP (port 53)"
            )
        }

        val startNs = System.nanoTime()
        val aOutcome = sendDnsQuery(domain, resolverAddr, activeNetwork, QTYPE_A, timeoutMs)
        val aaaaOutcome = if (aOutcome.errorMessage == null && !aOutcome.timedOut) {
            sendDnsQuery(domain, resolverAddr, activeNetwork, QTYPE_AAAA, timeoutMs.coerceAtMost(1500))
        } else null
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

        val mergedIps = (aOutcome.addresses + (aaaaOutcome?.addresses.orEmpty())).distinct()
        return if (mergedIps.isNotEmpty()) {
            val usedTcp = aOutcome.usedTcp || (aaaaOutcome?.usedTcp == true)
            DnsQueryResult(
                resolverAddress = resolverIp,
                resolverLabel = resolverIp,
                domain = domain,
                success = true,
                responseTimeMs = elapsedMs,
                resolvedAddresses = mergedIps,
                queryMethod = if (usedTcp) "DNS TCP (port 53)" else "DNS UDP (port 53)"
            )
        } else {
            val err = aOutcome.errorMessage ?: aaaaOutcome?.errorMessage ?: "No DNS records returned"
            DnsQueryResult(
                resolverAddress = resolverIp,
                resolverLabel = resolverIp,
                domain = domain,
                success = false,
                responseTimeMs = null,
                resolvedAddresses = emptyList(),
                errorMessage = err,
                timedOut = aOutcome.timedOut,
                queryMethod = if (aOutcome.usedTcp) "DNS TCP (port 53)" else "DNS UDP (port 53)"
            )
        }
    }

    private data class RawDnsOutcome(
        val addresses: List<String>,
        val usedTcp: Boolean,
        val timedOut: Boolean,
        val errorMessage: String?
    )

    private fun sendDnsQuery(
        domain: String,
        resolverAddr: InetAddress,
        activeNetwork: Network?,
        qType: Int,
        timeoutMs: Int
    ): RawDnsOutcome {
        val txId = random.nextInt(0xFFFF)
        val query = buildDnsQueryPacket(domain, txId, qType)
            ?: return RawDnsOutcome(emptyList(), false, false, "Invalid domain name")

        // Try UDP first
        val udpResult = runCatching {
            DatagramSocket().use { socket ->
                activeNetwork?.bindSocket(socket)
                socket.soTimeout = timeoutMs
                val req = DatagramPacket(query, query.size, resolverAddr, DNS_PORT)
                socket.send(req)
                val buf = ByteArray(1500)
                val resp = DatagramPacket(buf, buf.size)
                socket.receive(resp)
                val data = buf.copyOf(resp.length)
                parseDnsResponsePacket(data, txId)
            }
        }

        val parsedUdp = udpResult.getOrNull()
        val udpError = udpResult.exceptionOrNull()
        if (parsedUdp != null && !parsedUdp.truncated) {
            return if (parsedUdp.rcode == 0) {
                RawDnsOutcome(parsedUdp.addresses, usedTcp = false, timedOut = false, errorMessage = null)
            } else {
                RawDnsOutcome(emptyList(), usedTcp = false, timedOut = false, errorMessage = rcodeLabel(parsedUdp.rcode))
            }
        }

        // Fall back to TCP when truncated (TC=1)
        if (parsedUdp?.truncated == true) {
            val tcpResult = runCatching {
                Socket().use { socket ->
                    activeNetwork?.bindSocket(socket)
                    socket.connect(InetSocketAddress(resolverAddr, DNS_PORT), timeoutMs)
                    socket.soTimeout = timeoutMs
                    val out = DataOutputStream(socket.getOutputStream())
                    out.writeShort(query.size)
                    out.write(query)
                    out.flush()
                    val inp = DataInputStream(socket.getInputStream())
                    val length = inp.readUnsignedShort()
                    val respBytes = ByteArray(length)
                    inp.readFully(respBytes)
                    parseDnsResponsePacket(respBytes, txId)
                }
            }
            val parsedTcp = tcpResult.getOrNull()
            if (parsedTcp != null) {
                return if (parsedTcp.rcode == 0) {
                    RawDnsOutcome(parsedTcp.addresses, usedTcp = true, timedOut = false, errorMessage = null)
                } else {
                    RawDnsOutcome(emptyList(), usedTcp = true, timedOut = false, errorMessage = rcodeLabel(parsedTcp.rcode))
                }
            }
            return RawDnsOutcome(
                emptyList(),
                usedTcp = true,
                timedOut = tcpResult.exceptionOrNull() is SocketTimeoutException,
                errorMessage = tcpResult.exceptionOrNull()?.message ?: "DNS TCP query failed"
            )
        }

        return RawDnsOutcome(
            emptyList(),
            usedTcp = false,
            timedOut = udpError is SocketTimeoutException,
            errorMessage = if (udpError is SocketTimeoutException) {
                "DNS lookup timed out after ${timeoutMs} ms"
            } else {
                udpError?.message ?: "DNS UDP query failed"
            }
        )
    }

    data class ParsedDnsPacket(
        val rcode: Int,
        val truncated: Boolean,
        val addresses: List<String>
    )

    companion object {
        const val DNS_PORT = 53
        const val QTYPE_A = 1
        const val QTYPE_AAAA = 28
        const val QCLASS_IN = 1
        const val DEFAULT_TIMEOUT_MS = 2500
        const val DEFAULT_RETRIES = 1

        fun rcodeLabel(rcode: Int): String = when (rcode) {
            0 -> "No error"
            1 -> "Format error (FORMERR)"
            2 -> "Server failure (SERVFAIL)"
            3 -> "Domain not found (NXDOMAIN)"
            4 -> "Not implemented (NOTIMP)"
            5 -> "Query refused (REFUSED)"
            else -> "DNS error (RCODE $rcode)"
        }

        /**
         * Encodes a standard RFC 1035 recursive DNS query packet for A (IPv4) or AAAA (IPv6).
         */
        fun buildDnsQueryPacket(domain: String, transactionId: Int, qType: Int): ByteArray? {
            val trimmed = domain.trim().trimEnd('.')
            if (trimmed.isEmpty() || trimmed.length > 253) return null
            val labels = trimmed.split('.')
            if (labels.any { it.isEmpty() || it.length > 63 }) return null

            val baos = ByteArrayOutputStream(64)
            // Header: ID (2), Flags RD=1 (2), QDCOUNT=1 (2), ANCOUNT=0 (2), NSCOUNT=0 (2), ARCOUNT=0 (2)
            baos.write((transactionId ushr 8) and 0xFF)
            baos.write(transactionId and 0xFF)
            baos.write(0x01)
            baos.write(0x00)
            baos.write(0x00)
            baos.write(0x01)
            repeat(6) { baos.write(0x00) }

            for (label in labels) {
                val bytes = label.toByteArray(Charsets.US_ASCII)
                baos.write(bytes.size)
                baos.write(bytes)
            }
            baos.write(0x00) // root terminator

            // QTYPE
            baos.write((qType ushr 8) and 0xFF)
            baos.write(qType and 0xFF)
            // QCLASS = IN
            baos.write((QCLASS_IN ushr 8) and 0xFF)
            baos.write(QCLASS_IN and 0xFF)

            return baos.toByteArray()
        }

        /**
         * Safely parses an RFC 1035 DNS response packet extracting A (IPv4) & AAAA (IPv6) records.
         * Guards against malformed lengths and compression pointer loops.
         */
        fun parseDnsResponsePacket(data: ByteArray, expectedTxId: Int): ParsedDnsPacket? {
            if (data.size < 12) return null
            val txId = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
            if (txId != (expectedTxId and 0xFFFF)) return null

            val flags = ((data[2].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF)
            val truncated = (flags and 0x0200) != 0
            val rcode = flags and 0x000F

            val qdCount = readU16(data, 4)
            val anCount = readU16(data, 6)

            var offset = 12
            // Skip Question section
            repeat(qdCount) {
                offset = skipDnsName(data, offset) ?: return null
                if (offset + 4 > data.size) return null
                offset += 4
            }

            val addresses = mutableListOf<String>()
            repeat(anCount) {
                offset = skipDnsName(data, offset) ?: return ParsedDnsPacket(rcode, truncated, addresses)
                if (offset + 10 > data.size) return ParsedDnsPacket(rcode, truncated, addresses)
                val type = readU16(data, offset)
                val rdLength = readU16(data, offset + 8)
                offset += 10
                if (offset + rdLength > data.size) return ParsedDnsPacket(rcode, truncated, addresses)
                if (type == QTYPE_A && rdLength == 4) {
                    val bytes = data.copyOfRange(offset, offset + 4)
                    runCatching { (InetAddress.getByAddress(bytes) as Inet4Address).hostAddress }
                        .getOrNull()?.let { addresses.add(it) }
                } else if (type == QTYPE_AAAA && rdLength == 16) {
                    val bytes = data.copyOfRange(offset, offset + 16)
                    runCatching { (InetAddress.getByAddress(bytes) as Inet6Address).hostAddress }
                        .getOrNull()?.let { addresses.add(it) }
                }
                offset += rdLength
            }
            return ParsedDnsPacket(rcode = rcode, truncated = truncated, addresses = addresses.distinct())
        }

        private fun readU16(data: ByteArray, offset: Int): Int =
            ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

        private fun skipDnsName(data: ByteArray, startOffset: Int): Int? {
            var offset = startOffset
            var steps = 0
            while (offset < data.size && steps < 128) {
                val len = data[offset].toInt() and 0xFF
                if (len == 0) return offset + 1
                if ((len and 0xC0) == 0xC0) {
                    if (offset + 1 >= data.size) return null
                    return offset + 2
                }
                if (len > 63 || offset + 1 + len > data.size) return null
                offset += 1 + len
                steps++
            }
            return null
        }
    }
}
