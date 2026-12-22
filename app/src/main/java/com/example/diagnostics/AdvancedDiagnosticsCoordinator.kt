package com.example.diagnostics

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.example.data.local.NetworkTransport
import com.example.data.telemetry.NetworkSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Coordinates sequential Phase 3 diagnostic tests on Dispatchers.IO:
 * - Binds probes to the active Android Network.
 * - Detects active transport changes mid-session.
 * - Supports clean Coroutine cancellation and reports interrupted sessions honestly.
 */
class AdvancedDiagnosticsCoordinator(
    private val context: Context,
    private val dnsRunner: DnsDiagnosticsRunner = DnsDiagnosticsRunner(),
    private val latencyEngine: LatencyJitterLossEngine = LatencyJitterLossEngine(),
    private val gatewayRunner: GatewayDiagnosticsRunner = GatewayDiagnosticsRunner(),
    private val httpsRunner: HttpsDiagnosticsRunner = HttpsDiagnosticsRunner()
) {
    private val connectivityManager: ConnectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun activeNetwork(): Network? = runCatching { connectivityManager.activeNetwork }.getOrNull()

    suspend fun runDns(config: DiagnosticRunConfig): DnsQueryResult =
        dnsRunner.runQuery(
            domain = config.domain,
            resolverIp = config.effectiveResolverIp,
            resolverLabel = config.effectiveResolverLabel,
            activeNetwork = activeNetwork(),
            timeoutMs = config.timeoutMs,
            retries = config.retryCount
        )

    suspend fun compareDns(domain: String, customIp: String?): List<DnsQueryResult> {
        val targets = mutableListOf<Pair<String, String?>>(
            "System DNS" to null,
            "Google DNS" to "8.8.8.8",
            "Cloudflare" to "1.1.1.1",
            "Quad9" to "9.9.9.9"
        )
        customIp?.trim()?.takeIf { it.isNotEmpty() }?.let { ip ->
            if (targets.none { it.second == ip }) {
                targets.add("Custom" to ip)
            }
        }
        return dnsRunner.compareResolvers(
            domain = domain,
            targets = targets,
            activeNetwork = activeNetwork(),
            timeoutMs = 2500,
            retries = 1
        )
    }

    suspend fun runLatencyJitterLoss(
        config: DiagnosticRunConfig,
        onProgress: (LatencySample, List<LatencySample>) -> Unit = { _, _ -> }
    ): Triple<LatencyAnalysisResult, JitterAnalysisResult, ProbeReliabilityResult> =
        latencyEngine.runLatencySequence(
            destination = config.latencyHost,
            count = config.latencyProbeCount,
            timeoutMs = config.timeoutMs.coerceIn(1000, 4000),
            activeNetwork = activeNetwork(),
            onProgress = onProgress
        )

    suspend fun runGateway(snapshot: NetworkSnapshot): GatewayDiagnosticResult =
        gatewayRunner.runGatewayCheck(
            connectivityManager = connectivityManager,
            activeNetwork = activeNetwork(),
            snapshot = snapshot
        )

    suspend fun runHttps(config: DiagnosticRunConfig): HttpsDiagnosticResult =
        httpsRunner.runHttpsCheck(
            targetUrl = config.httpsUrl,
            activeNetwork = activeNetwork(),
            connectTimeoutMs = config.timeoutMs.coerceIn(1500, 6000),
            readTimeoutMs = config.timeoutMs.coerceIn(1500, 6000)
        )

    suspend fun runFullSession(
        config: DiagnosticRunConfig,
        initialSnapshot: NetworkSnapshot,
        snapshotProvider: () -> NetworkSnapshot,
        onStage: (FullDiagnosticsProgress) -> Unit,
        onPartialUpdate: (
            internet: InternetConnectivityResult?,
            dns: DnsQueryResult?,
            latency: LatencyAnalysisResult?,
            jitter: JitterAnalysisResult?,
            reliability: ProbeReliabilityResult?,
            gateway: GatewayDiagnosticResult?,
            https: HttpsDiagnosticResult?
        ) -> Unit
    ): Pair<NetworkHealthReport, Boolean> = withContext(Dispatchers.IO) {
        val initialTransport: NetworkTransport = initialSnapshot.transport
        var networkChanged = false
        val activeNet = activeNetwork()

        var internetRes: InternetConnectivityResult = InternetConnectivityAnalyzer.analyze(initialSnapshot)
        var dnsRes: DnsQueryResult? = null
        var latencyRes: LatencyAnalysisResult? = null
        var jitterRes: JitterAnalysisResult? = null
        var reliabilityRes: ProbeReliabilityResult? = null
        var gatewayRes: GatewayDiagnosticResult? = null
        var httpsRes: HttpsDiagnosticResult? = null

        fun checkNetworkSwitch() {
            val nowTransport = snapshotProvider().transport
            if (nowTransport != initialTransport) {
                networkChanged = true
            }
        }

        try {
            // 1. Internet Connectivity baseline
            onStage(FullDiagnosticsProgress(true, "Checking connectivity…", 0.1f, "internet"))
            onPartialUpdate(internetRes, null, null, null, null, null, null)

            // 2. DNS
            currentCoroutineContext().ensureActive()
            onStage(FullDiagnosticsProgress(true, "Testing DNS resolution…", 0.28f, "dns"))
            dnsRes = dnsRunner.runQuery(
                domain = config.domain,
                resolverIp = config.effectiveResolverIp,
                resolverLabel = config.effectiveResolverLabel,
                activeNetwork = activeNet,
                timeoutMs = config.timeoutMs,
                retries = config.retryCount
            )
            checkNetworkSwitch()
            internetRes = InternetConnectivityAnalyzer.analyze(snapshotProvider(), dnsRes, httpsRes)
            onPartialUpdate(internetRes, dnsRes, null, null, null, null, null)

            // 3. Gateway
            currentCoroutineContext().ensureActive()
            onStage(FullDiagnosticsProgress(true, "Checking local gateway…", 0.45f, "gateway"))
            gatewayRes = gatewayRunner.runGatewayCheck(connectivityManager, activeNet, snapshotProvider())
            checkNetworkSwitch()
            onPartialUpdate(internetRes, dnsRes, null, null, null, gatewayRes, null)

            // 4. Latency + Jitter + Probe Reliability
            currentCoroutineContext().ensureActive()
            onStage(FullDiagnosticsProgress(true, "Running latency probes…", 0.68f, "latency"))
            val trio = latencyEngine.runLatencySequence(
                destination = config.latencyHost,
                count = config.latencyProbeCount,
                timeoutMs = config.timeoutMs.coerceIn(1000, 4000),
                activeNetwork = activeNet
            )
            latencyRes = trio.first
            jitterRes = trio.second
            reliabilityRes = trio.third
            checkNetworkSwitch()
            onPartialUpdate(internetRes, dnsRes, latencyRes, jitterRes, reliabilityRes, gatewayRes, null)

            // 5. HTTPS TLS check
            currentCoroutineContext().ensureActive()
            onStage(FullDiagnosticsProgress(true, "Verifying HTTPS & TLS…", 0.88f, "https"))
            httpsRes = httpsRunner.runHttpsCheck(
                targetUrl = config.httpsUrl,
                activeNetwork = activeNet,
                connectTimeoutMs = config.timeoutMs.coerceIn(1500, 6000),
                readTimeoutMs = config.timeoutMs.coerceIn(1500, 6000)
            )
            checkNetworkSwitch()
            internetRes = InternetConnectivityAnalyzer.analyze(snapshotProvider(), dnsRes, httpsRes)
            onPartialUpdate(internetRes, dnsRes, latencyRes, jitterRes, reliabilityRes, gatewayRes, httpsRes)

            val report = NetworkHealthReportBuilder.build(
                networkType = internetRes.networkType,
                internetResult = internetRes,
                dnsResult = dnsRes,
                latencyResult = latencyRes,
                jitterResult = jitterRes,
                probeReliabilityResult = reliabilityRes,
                gatewayResult = gatewayRes,
                httpsResult = httpsRes,
                interrupted = false
            )
            onStage(FullDiagnosticsProgress(false, "", 1f, null))
            report to networkChanged
        } catch (ce: CancellationException) {
            throw ce
        }
    }
}
