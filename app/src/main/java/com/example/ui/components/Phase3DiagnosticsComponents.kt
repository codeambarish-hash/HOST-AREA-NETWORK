package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Https
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.telemetry.SignalQuality
import com.example.diagnostics.DiagnosticHealthClassification
import com.example.diagnostics.DiagnosticRunConfig
import com.example.diagnostics.DnsComparisonState
import com.example.diagnostics.DnsResolverPreset
import com.example.diagnostics.FindingSeverity
import com.example.diagnostics.FullDiagnosticsProgress
import com.example.diagnostics.GatewayDiagnosticResult
import com.example.diagnostics.HttpsDiagnosticResult
import com.example.diagnostics.InternetConnectivityResult
import com.example.diagnostics.InternetDiagnosticState
import com.example.diagnostics.JitterAnalysisResult
import com.example.diagnostics.LatencyAnalysisResult
import com.example.diagnostics.NetworkHealthReport
import com.example.diagnostics.ProbeReliabilityResult
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import java.util.Locale

private fun fmtMs(value: Double?): String =
    value?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "—"

@Composable
fun OverallHealthControlCard(
    progress: FullDiagnosticsProgress,
    report: NetworkHealthReport?,
    networkChangedWarning: String?,
    onRunFull: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = HanThemeExtras.semanticColors
    val badgeQuality = when (report?.classification) {
        DiagnosticHealthClassification.HEALTHY -> SignalQuality.EXCELLENT
        DiagnosticHealthClassification.MINOR_ISSUES -> SignalQuality.FAIR
        DiagnosticHealthClassification.UNSTABLE -> SignalQuality.WEAK
        DiagnosticHealthClassification.CONNECTION_PROBLEM -> SignalQuality.POOR
        DiagnosticHealthClassification.INCOMPLETE_TEST, null -> SignalQuality.UNAVAILABLE
    }

    HanCard(modifier = modifier.testTag("phase3_health_control_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    Icons.Filled.HealthAndSafety,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text("Network Health Diagnostics", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = report?.let {
                            "${it.networkType} • ${formatTimestamp(it.timestampMillis)}"
                        } ?: "API-key-free • native Android probes",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (report != null) {
                StatusPillBadge(label = report.classification.label, quality = badgeQuality)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onRunFull,
                enabled = !progress.isRunning,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("run_full_diagnostics_button")
            ) {
                if (progress.isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSecondary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Testing…")
                } else {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Run Full Diagnostics")
                }
            }

            if (progress.isRunning) {
                OutlinedButton(
                    onClick = onCancel,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("cancel_diagnostics_button")
                ) {
                    Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Cancel")
                }
            }
        }

        AnimatedVisibility(visible = progress.isRunning) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = { progress.fraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
                Text(
                    text = progress.stageLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!networkChangedWarning.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = semantic.warning.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = networkChangedWarning,
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.warning,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (report != null) {
            if (report.findings.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Detected Observations", style = MaterialTheme.typography.labelLarge)
                report.findings.forEach { finding ->
                    val dot = when (finding.severity) {
                        FindingSeverity.CRITICAL -> semantic.error
                        FindingSeverity.WARNING -> semantic.warning
                        FindingSeverity.INFO -> MaterialTheme.colorScheme.secondary
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dot)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = finding.observedResult,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = finding.possibleExplanation,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            if (report.suggestedNextSteps.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Suggested Next Steps", style = MaterialTheme.typography.labelMedium)
                        report.suggestedNextSteps.forEach { step ->
                            Text(
                                text = "• $step",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InternetStatusDiagnosticCard(
    result: InternetConnectivityResult,
    modifier: Modifier = Modifier
) {
    val quality = when (result.state) {
        InternetDiagnosticState.INTERNET_AVAILABLE,
        InternetDiagnosticState.NETWORK_RESTORED -> SignalQuality.EXCELLENT
        InternetDiagnosticState.WIFI_CONNECTED,
        InternetDiagnosticState.MOBILE_CONNECTED -> SignalQuality.FAIR
        InternetDiagnosticState.CONNECTED_WITHOUT_INTERNET,
        InternetDiagnosticState.NETWORK_TEMPORARILY_UNAVAILABLE,
        InternetDiagnosticState.CONNECTION_TIMEOUT -> SignalQuality.WEAK
        InternetDiagnosticState.NO_ACTIVE_NETWORK,
        InternetDiagnosticState.DNS_RESOLUTION_FAILURE,
        InternetDiagnosticState.HTTPS_CONNECTION_FAILURE -> SignalQuality.POOR
    }

    HanCard(modifier = modifier.testTag("phase3_internet_status_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.NetworkCheck, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text("Internet Connectivity", style = MaterialTheme.typography.titleMedium)
            }
            StatusPillBadge(label = result.state.label, quality = quality)
        }
        Text(
            text = result.statusLine,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
        )
        Text(
            text = result.explanation,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HanMetricTile(modifier = Modifier.weight(1f)) {
                Text("Network", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(result.networkType, style = HanMonoStyles.Small)
            }
            HanMetricTile(modifier = Modifier.weight(1f)) {
                Text("Validated", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (result.isValidated) "Yes" else "No", style = HanMonoStyles.Small)
            }
            HanMetricTile(modifier = Modifier.weight(1f)) {
                Text("VPN", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (result.isVpnActive) "Active" else "Off", style = HanMonoStyles.Small)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DnsDiagnosticCard(
    config: DiagnosticRunConfig,
    dnsState: DnsComparisonState,
    isBusy: Boolean,
    onConfigChange: (DiagnosticRunConfig) -> Unit,
    onRunDns: () -> Unit,
    onCompareResolvers: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = HanThemeExtras.semanticColors
    HanCard(modifier = modifier.testTag("phase3_dns_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text("DNS Diagnostics", style = MaterialTheme.typography.titleMedium)
            }
            dnsState.activeResult?.let { res ->
                StatusPillBadge(
                    label = if (res.success) "Resolved" else if (res.timedOut) "Timeout" else "Failed",
                    quality = if (res.success) SignalQuality.EXCELLENT else SignalQuality.POOR
                )
            }
        }

        OutlinedTextField(
            value = config.domain,
            onValueChange = { onConfigChange(config.copy(domain = it)) },
            label = { Text("Domain to resolve") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dns_host_input")
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DnsResolverPreset.entries.forEach { preset ->
                FilterChip(
                    selected = config.dnsResolverPreset == preset,
                    onClick = { onConfigChange(config.copy(dnsResolverPreset = preset)) },
                    label = {
                        Text(
                            text = preset.ipAddress?.let { "${preset.label} ($it)" } ?: preset.label,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
            }
        }

        if (config.dnsResolverPreset == DnsResolverPreset.CUSTOM) {
            OutlinedTextField(
                value = config.customDnsResolverIp,
                onValueChange = { onConfigChange(config.copy(customDnsResolverIp = it)) },
                label = { Text("Custom Resolver IP (e.g. 8.8.4.4)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onRunDns,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("run_dns_button")
            ) {
                Text("Run DNS Test")
            }
            OutlinedButton(
                onClick = onCompareResolvers,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("compare_dns_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Compare")
            }
        }

        dnsState.activeResult?.let { res ->
            HanMetricTile(modifier = Modifier.fillMaxWidth()) {
                KeyValueMetricRow("DNS Server", "${res.resolverLabel} (${res.resolverAddress})")
                KeyValueMetricRow("Domain", res.domain)
                KeyValueMetricRow("Method", "${res.queryMethod} • ${res.attempts} attempt(s)")
                KeyValueMetricRow("Response Time", res.responseTimeMs?.let { "$it ms" } ?: "—")
                if (res.resolvedAddresses.isNotEmpty()) {
                    Text(
                        text = res.resolvedAddresses.joinToString("\n"),
                        style = HanMonoStyles.Small,
                        color = semantic.success,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                res.errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.error,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }

        if (dnsState.comparisonResults.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Resolver Comparison", style = MaterialTheme.typography.labelLarge)
            dnsState.comparisonResults.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${item.resolverLabel} (${item.resolverAddress})",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (item.success) "${item.responseTimeMs ?: 0} ms" else if (item.timedOut) "Timeout" else "Failed",
                        style = HanMonoStyles.Small,
                        color = if (item.success) semantic.success else semantic.error
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LatencyDiagnosticCard(
    config: DiagnosticRunConfig,
    result: LatencyAnalysisResult?,
    isBusy: Boolean,
    onConfigChange: (DiagnosticRunConfig) -> Unit,
    onRunLatency: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = HanThemeExtras.semanticColors
    HanCard(modifier = modifier.testTag("phase3_latency_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.NetworkPing, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text("Latency & Round-Trip", style = MaterialTheme.typography.titleMedium)
            }
            result?.let {
                StatusPillBadge(label = it.method.label, quality = SignalQuality.UNAVAILABLE)
            }
        }

        OutlinedTextField(
            value = config.latencyHost,
            onValueChange = { onConfigChange(config.copy(latencyHost = it)) },
            label = { Text("Destination host or IP") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ping_host_input")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(4, 6, 10).forEach { count ->
                    FilterChip(
                        selected = config.latencyProbeCount == count,
                        onClick = { onConfigChange(config.copy(latencyProbeCount = count)) },
                        label = { Text("$count probes", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Button(
                onClick = onRunLatency,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("run_ping_button")
            ) {
                Text("Run Probes")
            }
        }

        if (result != null) {
            if (result.errorMessage != null) {
                Text(result.errorMessage, style = MaterialTheme.typography.bodySmall, color = semantic.error)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Min", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(fmtMs(result.minMs), style = HanMonoStyles.Small)
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Avg", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(fmtMs(result.avgMs), style = HanMonoStyles.Small)
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Max", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(fmtMs(result.maxMs), style = HanMonoStyles.Small)
                }
            }
            Text(
                text = "Method: ${result.method.label} • Attempts: ${result.totalAttempts} (OK: ${result.successCount}, Failed: ${result.failedCount})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (result.samples.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    result.samples.forEach { sample ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "#${sample.seq} ${sample.method.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                sample.latencyMs?.let { fmtMs(it) } ?: "Timeout",
                                style = HanMonoStyles.Small,
                                color = if (sample.succeeded) semantic.success else semantic.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun JitterDiagnosticCard(
    jitter: JitterAnalysisResult?,
    modifier: Modifier = Modifier
) {
    val barColor = MaterialTheme.colorScheme.secondary
    HanCard(modifier = modifier.testTag("phase3_jitter_card")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Waves, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Text("Jitter Analyzer", style = MaterialTheme.typography.titleMedium)
        }
        if (jitter == null || jitter.isInsufficientData) {
            Text(
                text = jitter?.let {
                    "Insufficient data (${it.validSampleCount} valid sample). Need at least 2 successful latency probes to compute jitter."
                } ?: "Run latency probes to measure consecutive round-trip variation.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Average", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(fmtMs(jitter.averageJitterMs), style = HanMonoStyles.Small)
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Min Δ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(fmtMs(jitter.minVariationMs), style = HanMonoStyles.Small)
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Max Δ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(fmtMs(jitter.maxVariationMs), style = HanMonoStyles.Small)
                }
            }
            if (jitter.consecutiveDifferences.isNotEmpty()) {
                val maxVal = (jitter.consecutiveDifferences.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .semantics { contentDescription = "Jitter variation bar chart" }
                ) {
                    val count = jitter.consecutiveDifferences.size
                    val gap = 8f
                    val barW = ((size.width - gap * (count + 1)) / count).coerceAtLeast(4f)
                    val maxH = (size.height - 16f).coerceAtLeast(1f)
                    jitter.consecutiveDifferences.forEachIndexed { idx, value ->
                        val h = ((value / maxVal).toFloat() * maxH).coerceAtLeast(4f)
                        val x = gap + idx * (barW + gap)
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(x, size.height - 8f - h),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                }
            }
            Text(
                text = jitter.methodNote,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ProbeReliabilityCard(
    reliability: ProbeReliabilityResult?,
    modifier: Modifier = Modifier
) {
    val semantic = HanThemeExtras.semanticColors
    HanCard(modifier = modifier.testTag("phase3_reliability_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text(reliability?.label ?: "Probe Reliability", style = MaterialTheme.typography.titleMedium)
            }
            reliability?.failureRatePercent?.let { rate ->
                Text(
                    text = "${String.format(Locale.US, "%.1f", rate)}%",
                    style = HanMonoStyles.Medium,
                    color = if (rate == 0.0) semantic.success else if (rate <= 15.0) semantic.warning else semantic.error
                )
            }
        }
        if (reliability == null || reliability.isInsufficientData) {
            Text(
                text = reliability?.note ?: "Run latency probes to evaluate probe reliability.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Sent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${reliability.sentProbes}", style = HanMonoStyles.Small)
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Succeeded", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${reliability.successfulProbes}", style = HanMonoStyles.Small, color = semantic.success)
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Failed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${reliability.failedProbes}", style = HanMonoStyles.Small, color = if (reliability.failedProbes > 0) semantic.error else Color.Unspecified)
                }
            }
            Text(
                text = reliability.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun GatewayDiagnosticCard(
    result: GatewayDiagnosticResult?,
    isBusy: Boolean,
    onRunGateway: () -> Unit,
    modifier: Modifier = Modifier
) {
    HanCard(modifier = modifier.testTag("phase3_gateway_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Router, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text("Gateway Reachability", style = MaterialTheme.typography.titleMedium)
            }
            OutlinedButton(
                onClick = onRunGateway,
                enabled = !isBusy,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("run_gateway_button")
            ) {
                Text("Test Gateway")
            }
        }
        if (result != null) {
            KeyValueMetricRow("Status", result.statusLabel)
            KeyValueMetricRow("Gateway", result.gatewayAddress ?: "Unavailable")
            KeyValueMetricRow("Interface", result.interfaceName ?: "Unavailable")
            KeyValueMetricRow("Response Time", result.responseTimeMs?.let { "${fmtMs(it)} (${result.probeMethod.label})" } ?: "—")
            Text(
                text = result.explanation,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                text = "Checks whether the active local default gateway responds to reachability probes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun HttpsDiagnosticCard(
    config: DiagnosticRunConfig,
    result: HttpsDiagnosticResult?,
    isBusy: Boolean,
    onConfigChange: (DiagnosticRunConfig) -> Unit,
    onRunHttps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = HanThemeExtras.semanticColors
    HanCard(modifier = modifier.testTag("phase3_https_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Https, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text("HTTPS & TLS Connectivity", style = MaterialTheme.typography.titleMedium)
            }
            if (result != null) {
                StatusPillBadge(
                    label = if (result.connected) "HTTP ${result.httpStatusCode ?: "OK"}" else "Failed",
                    quality = if (result.connected) SignalQuality.EXCELLENT else SignalQuality.POOR
                )
            }
        }
        OutlinedTextField(
            value = config.httpsUrl,
            onValueChange = { onConfigChange(config.copy(httpsUrl = it)) },
            label = { Text("HTTPS target URL") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = onRunHttps,
            enabled = !isBusy,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("run_https_button")
        ) {
            Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Run HTTPS Check")
        }
        if (result != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("TCP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(fmtMs(result.connectTimeMs), style = HanMonoStyles.Small)
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("TLS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(fmtMs(result.tlsHandshakeMs), style = HanMonoStyles.Small)
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(fmtMs(result.totalDurationMs), style = HanMonoStyles.Small)
                }
            }
            result.tlsProtocol?.let { proto ->
                KeyValueMetricRow("TLS Protocol", proto)
            }
            result.errorMessage?.let { err ->
                Text(err, style = MaterialTheme.typography.bodySmall, color = semantic.error)
            }
            Text(
                text = "Standard TLS certificate verification enforced. Redirects limited to HTTPS.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
