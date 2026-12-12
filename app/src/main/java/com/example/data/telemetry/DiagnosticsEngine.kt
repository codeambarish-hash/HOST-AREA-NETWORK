package com.example.data.telemetry

import com.example.data.local.StabilityLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale

class DiagnosticsEngine {

    /**
     * Spec Section 10: Run 9 independent diagnostic checks so one failure never hides other checks.
     */
    suspend fun runFullDiagnosticsSuite(
        snapshot: NetworkSnapshot,
        pingHost: String,
        dnsHostname: String = "dns.google"
    ): DiagnosticsSuiteState = withContext(Dispatchers.IO) {
        val checks = mutableListOf<DiagnosticCheckItem>()

        // 1. Transport Check
        checks.add(
            if (snapshot.isOnline || snapshot.wifiConnected || snapshot.cellularAvailable) {
                DiagnosticCheckItem(
                    code = "TRANSPORT",
                    title = "Active Transport",
                    status = DiagnosticCheckStatus.PASS,
                    measuredValue = snapshot.activeTransport,
                    explanation = "Active transport detected via Android ConnectivityManager."
                )
            } else {
                DiagnosticCheckItem(
                    code = "TRANSPORT",
                    title = "Active Transport",
                    status = DiagnosticCheckStatus.FAIL,
                    measuredValue = "Offline",
                    explanation = "No active network transport is connected.",
                    recommendation = "Enable Wi-Fi or mobile data and run diagnostics again."
                )
            }
        )

        // 2. Internet Capability Check
        checks.add(
            if (snapshot.isOnline) {
                DiagnosticCheckItem(
                    code = "CAPABILITY",
                    title = "Internet Capability",
                    status = DiagnosticCheckStatus.PASS,
                    measuredValue = "Available",
                    explanation = "Active network declares NET_CAPABILITY_INTERNET."
                )
            } else {
                DiagnosticCheckItem(
                    code = "CAPABILITY",
                    title = "Internet Capability",
                    status = DiagnosticCheckStatus.FAIL,
                    measuredValue = "Unavailable",
                    explanation = "Current network does not report internet routing capability.",
                    recommendation = "Switch to an internet-enabled Wi-Fi or cellular connection."
                )
            }
        )

        // 3. Validated Internet Check
        checks.add(
            when {
                snapshot.isValidated -> DiagnosticCheckItem(
                    code = "VALIDATED",
                    title = "Validated Internet",
                    status = DiagnosticCheckStatus.PASS,
                    measuredValue = "Verified",
                    explanation = "Android verified upstream internet connectivity."
                )
                snapshot.isOnline -> DiagnosticCheckItem(
                    code = "VALIDATED",
                    title = "Validated Internet",
                    status = DiagnosticCheckStatus.WARNING,
                    measuredValue = "Unverified",
                    explanation = "The device is connected to a network, but internet access could not be confirmed.",
                    recommendation = "Check for a captive portal sign-in page or router WAN outage."
                )
                else -> DiagnosticCheckItem(
                    code = "VALIDATED",
                    title = "Validated Internet",
                    status = DiagnosticCheckStatus.FAIL,
                    measuredValue = "Offline",
                    explanation = "No internet validation possible while offline."
                )
            }
        )

        // 4. DNS Resolution Check
        val dnsResult = runDnsLookup(dnsHostname)
        checks.add(
            if (dnsResult.resolvedAddresses.isNotEmpty()) {
                DiagnosticCheckItem(
                    code = "DNS",
                    title = "DNS Resolution ($dnsHostname)",
                    status = DiagnosticCheckStatus.PASS,
                    measuredValue = "${dnsResult.resolutionTimeMs ?: 0} ms • ${dnsResult.resolvedAddresses.first()}",
                    explanation = "Resolved ${dnsResult.resolvedAddresses.size} address(es) using system DNS."
                )
            } else {
                DiagnosticCheckItem(
                    code = "DNS",
                    title = "DNS Resolution ($dnsHostname)",
                    status = DiagnosticCheckStatus.FAIL,
                    measuredValue = "Failed",
                    explanation = "DNS resolution failed. Check the network configuration or try another network.",
                    recommendation = "Verify router DNS servers or try switching to cellular data."
                )
            }
        )

        // 5. Gateway Check (only when gateway address is safely exposed)
        val gw = snapshot.gatewayAddress
        if (gw != null) {
            val gwRtt = runCatching {
                val startNs = System.nanoTime()
                val ok = InetAddress.getByName(gw).isReachable(1200)
                if (ok) (System.nanoTime() - startNs) / 1_000_000.0 else null
            }.getOrNull()
            checks.add(
                if (gwRtt != null) {
                    DiagnosticCheckItem(
                        code = "GATEWAY",
                        title = "Gateway Reachability",
                        status = DiagnosticCheckStatus.PASS,
                        measuredValue = "$gw (${String.format(Locale.US, "%.1f", gwRtt)} ms)",
                        explanation = "Local network gateway responded to reachability probe."
                    )
                } else {
                    DiagnosticCheckItem(
                        code = "GATEWAY",
                        title = "Gateway Reachability",
                        status = DiagnosticCheckStatus.WARNING,
                        measuredValue = gw,
                        explanation = "Gateway is configured but did not respond to ICMP echo (many routers block ICMP).",
                        recommendation = "If internet works normally, ICMP filtering on the router is expected."
                    )
                }
            )
        } else {
            checks.add(
                DiagnosticCheckItem(
                    code = "GATEWAY",
                    title = "Gateway Reachability",
                    status = DiagnosticCheckStatus.UNAVAILABLE,
                    measuredValue = "Unavailable",
                    explanation = "Gateway address is not exposed for the active network interface."
                )
            )
        }

        // 6. Latency Probe Check (failed ping alone does not prove offline!)
        val pingState = runPingSequence(pingHost, count = 5) { _, _ -> }
        val medianPing = pingState.medianMs
        val pingQuality = classifyPingMs(medianPing)
        checks.add(
            when {
                medianPing == null -> DiagnosticCheckItem(
                    code = "LATENCY",
                    title = "Application Latency (${pingState.host})",
                    status = DiagnosticCheckStatus.WARNING,
                    measuredValue = "No response",
                    explanation = "Latency probes to ${pingState.host} timed out. A failed probe alone does not prove the entire network is offline.",
                    recommendation = "Try another ping host in Settings or test from a closer spot."
                )
                pingQuality == SignalQuality.GOOD -> DiagnosticCheckItem(
                    code = "LATENCY",
                    title = "Application Latency (${pingState.host})",
                    status = DiagnosticCheckStatus.PASS,
                    measuredValue = "${String.format(Locale.US, "%.1f", medianPing)} ms median",
                    explanation = "Response time is under 50 ms."
                )
                pingQuality == SignalQuality.FAIR -> DiagnosticCheckItem(
                    code = "LATENCY",
                    title = "Application Latency (${pingState.host})",
                    status = DiagnosticCheckStatus.WARNING,
                    measuredValue = "${String.format(Locale.US, "%.1f", medianPing)} ms median",
                    explanation = "Response time is moderate (50–100 ms).",
                    recommendation = "Move closer to the access point or reduce concurrent downloads."
                )
                else -> DiagnosticCheckItem(
                    code = "LATENCY",
                    title = "Application Latency (${pingState.host})",
                    status = DiagnosticCheckStatus.FAIL,
                    measuredValue = "${String.format(Locale.US, "%.1f", medianPing)} ms median",
                    explanation = "Response time is high (> 100 ms).",
                    recommendation = "Test again on another network or closer to the access point."
                )
            }
        )

        // 7. Wi-Fi Signal Check
        val wifiQ = classifyWifiRssi(snapshot.wifiRssiDbm)
        checks.add(
            when {
                !snapshot.wifiConnected -> DiagnosticCheckItem(
                    code = "WIFI",
                    title = "Wi-Fi Signal",
                    status = DiagnosticCheckStatus.UNAVAILABLE,
                    measuredValue = "Not connected",
                    explanation = "Wi-Fi is not the active transport."
                )
                snapshot.wifiRssiDbm == null -> DiagnosticCheckItem(
                    code = "WIFI",
                    title = "Wi-Fi Signal",
                    status = DiagnosticCheckStatus.UNAVAILABLE,
                    measuredValue = "Unavailable",
                    explanation = snapshot.wifiExplanation ?: "Wi-Fi RSSI was not exposed by the platform.",
                    recommendation = "Allow Location permission in Wi-Fi Analyzer if needed."
                )
                wifiQ == SignalQuality.EXCELLENT || wifiQ == SignalQuality.GOOD -> DiagnosticCheckItem(
                    code = "WIFI",
                    title = "Wi-Fi Signal",
                    status = DiagnosticCheckStatus.PASS,
                    measuredValue = "${snapshot.wifiRssiDbm} dBm (${wifiQ.label})",
                    explanation = "Strong Wi-Fi signal strength recorded from Android Wi-Fi API."
                )
                wifiQ == SignalQuality.FAIR -> DiagnosticCheckItem(
                    code = "WIFI",
                    title = "Wi-Fi Signal",
                    status = DiagnosticCheckStatus.WARNING,
                    measuredValue = "${snapshot.wifiRssiDbm} dBm (${wifiQ.label})",
                    explanation = "Moderate Wi-Fi signal; throughput may vary with walls or interference.",
                    recommendation = "Move closer to the router or switch to 5 GHz if nearby."
                )
                else -> DiagnosticCheckItem(
                    code = "WIFI",
                    title = "Wi-Fi Signal",
                    status = DiagnosticCheckStatus.FAIL,
                    measuredValue = "${snapshot.wifiRssiDbm} dBm (${wifiQ.label})",
                    explanation = "Weak Wi-Fi signal detected.",
                    recommendation = "Move closer to the router or reduce physical obstacles."
                )
            }
        )

        // 8. Cellular Signal Check
        val cellQ = snapshot.cellularQuality
        checks.add(
            when (snapshot.cellularState) {
                CellularRadioState.NO_SIM,
                CellularRadioState.NO_TELEPHONY_HARDWARE,
                CellularRadioState.AIRPLANE_MODE,
                CellularRadioState.UNAVAILABLE -> DiagnosticCheckItem(
                    code = "CELLULAR",
                    title = "Cellular Radio",
                    status = DiagnosticCheckStatus.UNAVAILABLE,
                    measuredValue = snapshot.cellularState.label,
                    explanation = snapshot.cellularState.explanation
                )
                CellularRadioState.PERMISSION_DENIED -> DiagnosticCheckItem(
                    code = "CELLULAR",
                    title = "Cellular Radio",
                    status = DiagnosticCheckStatus.WARNING,
                    measuredValue = "Permission required",
                    explanation = snapshot.cellularState.explanation,
                    recommendation = "Grant Phone permission on the Mobile Signal screen."
                )
                else -> {
                    val primaryDbm = snapshot.primaryCellularDbm
                    val valueStr = buildString {
                        snapshot.cellularType?.let { append("$it • ") }
                        if (primaryDbm != null) append("$primaryDbm dBm (${snapshot.primaryCellularMetricLabel})")
                        else append(snapshot.cellularState.label)
                    }
                    DiagnosticCheckItem(
                        code = "CELLULAR",
                        title = "Cellular Radio",
                        status = when (cellQ) {
                            SignalQuality.EXCELLENT, SignalQuality.GOOD -> DiagnosticCheckStatus.PASS
                            SignalQuality.FAIR -> DiagnosticCheckStatus.WARNING
                            SignalQuality.WEAK, SignalQuality.POOR -> DiagnosticCheckStatus.FAIL
                            SignalQuality.UNAVAILABLE -> DiagnosticCheckStatus.UNAVAILABLE
                        },
                        measuredValue = valueStr,
                        explanation = "Observed via Android TelephonyManager.",
                        recommendation = if (cellQ == SignalQuality.WEAK || cellQ == SignalQuality.POOR) {
                            "Move near a window or outdoors for stronger cellular reception."
                        } else null
                    )
                }
            }
        )

        // 9. Stability Check
        val stability = classifyStability(pingState.jitterMs, pingState.packetLossPercent)
        checks.add(
            when (stability) {
                StabilityLevel.STABLE -> DiagnosticCheckItem(
                    code = "STABILITY",
                    title = "Connection Stability",
                    status = DiagnosticCheckStatus.PASS,
                    measuredValue = "${stability.label} • Jitter ${String.format(Locale.US, "%.1f", pingState.jitterMs ?: 0.0)} ms • Loss ${String.format(Locale.US, "%.0f", pingState.packetLossPercent ?: 0.0)}%",
                    explanation = "Low jitter (< 20 ms) and minimal probe loss across repeated checks."
                )
                StabilityLevel.VARIABLE -> DiagnosticCheckItem(
                    code = "STABILITY",
                    title = "Connection Stability",
                    status = DiagnosticCheckStatus.WARNING,
                    measuredValue = "${stability.label} • Jitter ${String.format(Locale.US, "%.1f", pingState.jitterMs ?: 0.0)} ms • Loss ${String.format(Locale.US, "%.0f", pingState.packetLossPercent ?: 0.0)}%",
                    explanation = "Moderate latency fluctuation observed between consecutive probes.",
                    recommendation = "Check for local Wi-Fi interference or congested network traffic."
                )
                StabilityLevel.UNSTABLE -> DiagnosticCheckItem(
                    code = "STABILITY",
                    title = "Connection Stability",
                    status = DiagnosticCheckStatus.FAIL,
                    measuredValue = "${stability.label} • Loss ${String.format(Locale.US, "%.0f", pingState.packetLossPercent ?: 0.0)}%",
                    explanation = "High jitter or packet loss detected across probes.",
                    recommendation = "Switch access points, move closer to the router, or compare saved places."
                )
                StabilityLevel.UNKNOWN -> DiagnosticCheckItem(
                    code = "STABILITY",
                    title = "Connection Stability",
                    status = DiagnosticCheckStatus.UNAVAILABLE,
                    measuredValue = "Unavailable",
                    explanation = "Not enough successful latency probes to classify stability."
                )
            }
        )

        DiagnosticsSuiteState(
            isRunning = false,
            checks = checks,
            stability = stability,
            lastRunMillis = System.currentTimeMillis()
        )
    }

    suspend fun runPingSequence(
        host: String,
        count: Int = 6,
        onSample: (PingProbeSample, List<PingProbeSample>) -> Unit
    ): PingDiagnosticsState = withContext(Dispatchers.IO) {
        val cleanHost = host.trim().ifBlank { "1.1.1.1" }
        val samples = mutableListOf<PingProbeSample>()
        for (seq in 1..count) {
            currentCoroutineContext().ensureActive()
            val rtt = probeHost(cleanHost)
            val sample = PingProbeSample(
                seq = seq,
                host = cleanHost,
                rttMs = rtt,
                succeeded = rtt != null
            )
            samples.add(sample)
            onSample(sample, samples.toList())
            if (seq < count) delay(200L)
        }
        val valid = samples.mapNotNull { it.rttMs }
        val loss = calculatePacketLossPercent(count - valid.size, count)
        val jitter = calculateConsecutiveJitter(valid)

        PingDiagnosticsState(
            host = cleanHost,
            isRunning = false,
            samples = samples,
            minMs = valid.minOrNull(),
            medianMs = calculateMedian(valid),
            avgMs = if (valid.isNotEmpty()) valid.average() else null,
            maxMs = valid.maxOrNull(),
            jitterMs = jitter,
            packetLossPercent = loss,
            errorMessage = if (valid.isEmpty()) "Host did not respond on TCP 443/80/53 or ICMP." else null
        )
    }

    suspend fun runDnsLookup(hostname: String): DnsDiagnosticsState = withContext(Dispatchers.IO) {
        val clean = hostname.trim().ifBlank { "dns.google" }
        val startNs = System.nanoTime()
        runCatching {
            val addresses = InetAddress.getAllByName(clean)
                .mapNotNull { it.hostAddress }
                .distinct()
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            DnsDiagnosticsState(
                hostname = clean,
                isRunning = false,
                resolvedAddresses = addresses,
                resolutionTimeMs = elapsedMs,
                errorMessage = if (addresses.isEmpty()) "No DNS records returned." else null
            )
        }.getOrElse { ex ->
            DnsDiagnosticsState(
                hostname = clean,
                isRunning = false,
                resolvedAddresses = emptyList(),
                resolutionTimeMs = null,
                errorMessage = ex.message ?: "DNS resolution failed."
            )
        }
    }

    private fun probeHost(host: String): Double? {
        for (port in listOf(443, 80, 53)) {
            val ms = runCatching {
                Socket().use { socket ->
                    val startNs = System.nanoTime()
                    socket.connect(InetSocketAddress(host, port), 1600)
                    (System.nanoTime() - startNs) / 1_000_000.0
                }
            }.getOrNull()
            if (ms != null) return ms
        }
        return runCatching {
            val startNs = System.nanoTime()
            val reachable = InetAddress.getByName(host).isReachable(1600)
            if (reachable) (System.nanoTime() - startNs) / 1_000_000.0 else null
        }.getOrNull()
    }
}
