package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.telemetry.DiagnosticsSuiteState
import com.example.data.telemetry.DnsDiagnosticsState
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.PingDiagnosticsState
import com.example.ui.components.DiagnosticStatusBadge
import com.example.ui.components.HanCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.HanMetricTile
import com.example.ui.components.KeyValueMetricRow
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    snapshot: NetworkSnapshot,
    suiteState: DiagnosticsSuiteState,
    pingState: PingDiagnosticsState,
    dnsState: DnsDiagnosticsState,
    defaultPingHost: String,
    onRunDiagnosticsSuite: () -> Unit,
    onSaveDiagnosticsResult: () -> Unit,
    onRunPing: (String) -> Unit,
    onRunDnsLookup: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var pingHostInput by rememberSaveable(defaultPingHost) { mutableStateOf(defaultPingHost) }
    var dnsHostInput by rememberSaveable { mutableStateOf("dns.google") }
    val unavailable = stringResource(R.string.unavailable_on_device)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. 9-Check Independent Diagnostics Checklist (Spec Section 10)
            item {
                HanCard(modifier = Modifier.testTag("diagnostics_suite_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Troubleshoot, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Column {
                                Text("Network Diagnostics Checklist", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = suiteState.lastRunMillis?.let { "Last run ${formatTimestamp(it)} • Stability: ${suiteState.stability.label}" }
                                        ?: "9 independent checks (one failure never hides others)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onRunDiagnosticsSuite,
                            enabled = !suiteState.isRunning,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("run_diagnostics_suite_button")
                        ) {
                            if (suiteState.isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSecondary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Running…")
                            } else {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (suiteState.checks.isEmpty()) "Run Diagnostics" else "Run Again")
                            }
                        }
                        OutlinedButton(
                            onClick = onSaveDiagnosticsResult,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_diagnostics_result_button")
                        ) {
                            Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Result")
                        }
                    }

                    if (suiteState.checks.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            suiteState.checks.forEach { check ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = check.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            DiagnosticStatusBadge(status = check.status)
                                        }
                                        Text(
                                            text = check.measuredValue,
                                            style = HanMonoStyles.Small,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                        Text(
                                            text = check.explanation,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        check.recommendation?.let { rec ->
                                            Text(
                                                text = "Tip: $rec",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Live Ping Probe
            item {
                HanCard(modifier = Modifier.testTag("diagnostics_ping_card")) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.NetworkPing, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text("Latency & Ping Probe", style = MaterialTheme.typography.titleMedium)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = pingHostInput,
                            onValueChange = { pingHostInput = it },
                            label = { Text("Host or IP") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ping_host_input")
                        )
                        Button(
                            onClick = { onRunPing(pingHostInput) },
                            enabled = !pingState.isRunning,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("run_ping_button")
                        ) {
                            if (pingState.isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSecondary
                                )
                            } else {
                                Text("Ping")
                            }
                        }
                    }

                    if (pingState.errorMessage != null) {
                        Text(
                            text = pingState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (pingState.medianMs != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HanMetricTile(modifier = Modifier.weight(1f)) {
                                Text("Median", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${String.format(Locale.US, "%.1f", pingState.medianMs)} ms", style = HanMonoStyles.Medium)
                            }
                            HanMetricTile(modifier = Modifier.weight(1f)) {
                                Text("Jitter", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    pingState.jitterMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "—",
                                    style = HanMonoStyles.Medium
                                )
                            }
                            HanMetricTile(modifier = Modifier.weight(1f)) {
                                Text("Loss", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "${String.format(Locale.US, "%.0f", pingState.packetLossPercent ?: 0.0)}%",
                                    style = HanMonoStyles.Medium,
                                    color = if ((pingState.packetLossPercent ?: 0.0) == 0.0) {
                                        HanThemeExtras.semanticColors.success
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    }
                                )
                            }
                        }
                    }

                    if (pingState.samples.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            pingState.samples.forEach { sample ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Probe #${sample.seq} → ${sample.host}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = sample.rttMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "Timeout",
                                        style = HanMonoStyles.Small,
                                        color = if (sample.succeeded) HanThemeExtras.semanticColors.success else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. DNS Lookup Tool
            item {
                HanCard(modifier = Modifier.testTag("diagnostics_dns_card")) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text("DNS Resolution Lookup", style = MaterialTheme.typography.titleMedium)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = dnsHostInput,
                            onValueChange = { dnsHostInput = it },
                            label = { Text("Domain") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dns_host_input")
                        )
                        Button(
                            onClick = { onRunDnsLookup(dnsHostInput) },
                            enabled = !dnsState.isRunning,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("run_dns_button")
                        ) {
                            if (dnsState.isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSecondary
                                )
                            } else {
                                Text("Lookup")
                            }
                        }
                    }

                    if (dnsState.errorMessage != null) {
                        Text(
                            text = dnsState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (dnsState.resolvedAddresses.isNotEmpty()) {
                        HanMetricTile(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Resolved Records (${dnsState.resolvedAddresses.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                dnsState.resolutionTimeMs?.let {
                                    Text(
                                        text = "$it ms",
                                        style = HanMonoStyles.Small,
                                        color = HanThemeExtras.semanticColors.success
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            dnsState.resolvedAddresses.forEach { addr ->
                                Text(text = addr, style = HanMonoStyles.Medium)
                            }
                        }
                    }
                }
            }

            // 4. Interface & Routing Inspector
            item {
                HanCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Lan, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text("Interface & Routing Properties", style = MaterialTheme.typography.titleMedium)
                    }
                    KeyValueMetricRow("Active Transport", snapshot.activeTransport)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    KeyValueMetricRow("Interface", snapshot.interfaceName ?: unavailable)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    KeyValueMetricRow("IPv4 Address", snapshot.localIpv4 ?: unavailable)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    KeyValueMetricRow("IPv6 Address", snapshot.localIpv6 ?: unavailable)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    KeyValueMetricRow("Gateway", snapshot.gatewayAddress ?: unavailable)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    KeyValueMetricRow(
                        "DNS Servers",
                        snapshot.dnsServers.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: unavailable
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    KeyValueMetricRow(
                        "Internet Validated",
                        if (snapshot.isValidated) "Verified" else if (snapshot.isOnline) "Unverified" else "Offline"
                    )
                }
            }

            item {
                HanCompanyFooter()
            }
        }
    }
}
