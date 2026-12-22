package com.example.diagnostics

/**
 * All 10 internet connectivity diagnostic states required by HAN 2.0 Phase 3.
 * Never treats a Wi-Fi or cellular radio link alone as proof of working internet.
 */
enum class InternetDiagnosticState(val label: String) {
    NO_ACTIVE_NETWORK("No Active Network"),
    WIFI_CONNECTED("Wi-Fi Connected"),
    MOBILE_CONNECTED("Mobile Connected"),
    CONNECTED_WITHOUT_INTERNET("Connected Without Internet"),
    INTERNET_AVAILABLE("Internet Available"),
    DNS_RESOLUTION_FAILURE("DNS Resolution Failure"),
    HTTPS_CONNECTION_FAILURE("HTTPS Connection Failure"),
    NETWORK_TEMPORARILY_UNAVAILABLE("Network Temporarily Unavailable"),
    CONNECTION_TIMEOUT("Connection Timeout"),
    NETWORK_RESTORED("Network Restored")
}

data class InternetConnectivityResult(
    val state: InternetDiagnosticState,
    val networkType: String,
    val isConnected: Boolean,
    val hasInternetCapability: Boolean,
    val isValidated: Boolean,
    val isVpnActive: Boolean,
    val statusLine: String,
    val explanation: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

enum class DnsResolverPreset(val label: String, val ipAddress: String?) {
    SYSTEM("System DNS", null),
    GOOGLE("Google DNS", "8.8.8.8"),
    CLOUDFLARE("Cloudflare", "1.1.1.1"),
    QUAD9("Quad9", "9.9.9.9"),
    CUSTOM("Custom", null)
}

data class DnsQueryResult(
    val resolverAddress: String,
    val resolverLabel: String,
    val domain: String,
    val success: Boolean,
    val responseTimeMs: Long?,
    val resolvedAddresses: List<String>,
    val errorMessage: String? = null,
    val timedOut: Boolean = false,
    val attempts: Int = 1,
    val queryMethod: String = "System DNS",
    val timestampMillis: Long = System.currentTimeMillis()
)

data class DnsComparisonState(
    val isRunning: Boolean = false,
    val domain: String = "dns.google",
    val selectedPreset: DnsResolverPreset = DnsResolverPreset.SYSTEM,
    val customResolverIp: String = "",
    val activeResult: DnsQueryResult? = null,
    val comparisonResults: List<DnsQueryResult> = emptyList()
)

enum class ProbeMethod(val label: String, val reliabilityLabel: String, val isIcmp: Boolean) {
    ICMP("ICMP Ping", "Packet loss", true),
    TCP_443("TCP Connect (443)", "Probe failure rate", false),
    TCP_80("TCP Connect (80)", "Probe failure rate", false),
    TCP_53("TCP Connect (53)", "Probe failure rate", false),
    HTTPS("HTTPS Probe", "Probe failure rate", false),
    NONE("Unavailable", "Probe failure rate", false)
}

data class LatencySample(
    val seq: Int,
    val destination: String,
    val method: ProbeMethod,
    val latencyMs: Double?,
    val succeeded: Boolean,
    val errorMessage: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class LatencyAnalysisResult(
    val destination: String,
    val method: ProbeMethod,
    val samples: List<LatencySample>,
    val totalAttempts: Int,
    val successCount: Int,
    val failedCount: Int,
    val minMs: Double?,
    val maxMs: Double?,
    val avgMs: Double?,
    val medianMs: Double?,
    val latestMs: Double?,
    val errorMessage: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class JitterAnalysisResult(
    val averageJitterMs: Double?,
    val minVariationMs: Double?,
    val maxVariationMs: Double?,
    val consecutiveDifferences: List<Double>,
    val validSampleCount: Int,
    val isInsufficientData: Boolean,
    val methodNote: String = "Mean absolute difference |RTTₙ - RTTₙ₋₁| between consecutive successful probes."
)

data class ProbeReliabilityResult(
    val probeMethod: ProbeMethod,
    val label: String,
    val sentProbes: Int,
    val successfulProbes: Int,
    val failedProbes: Int,
    val failureRatePercent: Double?,
    val isInsufficientData: Boolean,
    val note: String
)

data class GatewayDiagnosticResult(
    val interfaceName: String?,
    val localIpv4: String?,
    val localIpv6: String?,
    val gatewayAddress: String?,
    val isReachable: Boolean?,
    val responseTimeMs: Double?,
    val probeMethod: ProbeMethod,
    val statusLabel: String,
    val explanation: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class HttpsDiagnosticResult(
    val url: String,
    val connected: Boolean,
    val httpStatusCode: Int?,
    val connectTimeMs: Double?,
    val tlsHandshakeMs: Double?,
    val totalDurationMs: Double?,
    val tlsProtocol: String?,
    val cipherSuite: String?,
    val redirectCount: Int = 0,
    val timedOut: Boolean = false,
    val errorMessage: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

enum class DiagnosticHealthClassification(val label: String) {
    HEALTHY("Healthy"),
    MINOR_ISSUES("Minor Issues"),
    UNSTABLE("Unstable"),
    CONNECTION_PROBLEM("Connection Problem"),
    INCOMPLETE_TEST("Incomplete Test")
}

enum class FindingSeverity {
    INFO, WARNING, CRITICAL
}

data class DiagnosticIssueFinding(
    val observedResult: String,
    val possibleExplanation: String,
    val severity: FindingSeverity
)

data class NetworkHealthReport(
    val timestampMillis: Long,
    val networkType: String,
    val internetResult: InternetConnectivityResult,
    val dnsResult: DnsQueryResult?,
    val latencyResult: LatencyAnalysisResult?,
    val jitterResult: JitterAnalysisResult?,
    val probeReliabilityResult: ProbeReliabilityResult?,
    val gatewayResult: GatewayDiagnosticResult?,
    val httpsResult: HttpsDiagnosticResult?,
    val classification: DiagnosticHealthClassification,
    val findings: List<DiagnosticIssueFinding>,
    val suggestedNextSteps: List<String>,
    val interrupted: Boolean = false,
    val summary: String = ""
)

data class DiagnosticRunConfig(
    val domain: String = "dns.google",
    val dnsResolverPreset: DnsResolverPreset = DnsResolverPreset.SYSTEM,
    val customDnsResolverIp: String = "",
    val latencyHost: String = "1.1.1.1",
    val latencyProbeCount: Int = 6,
    val timeoutMs: Int = 2500,
    val retryCount: Int = 1,
    val httpsUrl: String = "https://www.google.com/generate_204"
) {
    val effectiveResolverIp: String?
        get() = when (dnsResolverPreset) {
            DnsResolverPreset.SYSTEM -> null
            DnsResolverPreset.CUSTOM -> customDnsResolverIp.trim().takeIf { it.isNotEmpty() }
            else -> dnsResolverPreset.ipAddress
        }

    val effectiveResolverLabel: String
        get() = when (dnsResolverPreset) {
            DnsResolverPreset.SYSTEM -> "System DNS"
            DnsResolverPreset.CUSTOM -> customDnsResolverIp.trim().ifEmpty { "Custom DNS" }
            else -> "${dnsResolverPreset.label} (${dnsResolverPreset.ipAddress})"
        }
}

data class FullDiagnosticsProgress(
    val isRunning: Boolean = false,
    val stageLabel: String = "",
    val fraction: Float = 0f,
    val activeTestKey: String? = null
)

data class Phase3DiagnosticsUiState(
    val config: DiagnosticRunConfig = DiagnosticRunConfig(),
    val progress: FullDiagnosticsProgress = FullDiagnosticsProgress(),
    val internetResult: InternetConnectivityResult? = null,
    val dnsState: DnsComparisonState = DnsComparisonState(),
    val latencyResult: LatencyAnalysisResult? = null,
    val jitterResult: JitterAnalysisResult? = null,
    val probeReliabilityResult: ProbeReliabilityResult? = null,
    val gatewayResult: GatewayDiagnosticResult? = null,
    val httpsResult: HttpsDiagnosticResult? = null,
    val healthReport: NetworkHealthReport? = null,
    val runningSingleTestKey: String? = null,
    val networkChangedWarning: String? = null,
    val lastSavedSessionId: Long? = null
)
