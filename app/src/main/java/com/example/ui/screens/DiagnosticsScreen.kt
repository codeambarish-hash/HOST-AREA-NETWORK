package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticEntity
import com.example.data.local.room.LatencyDiagnosticEntity
import com.example.data.telemetry.NetworkSnapshot
import com.example.diagnostics.DiagnosticRunConfig
import com.example.diagnostics.InternetConnectivityAnalyzer
import com.example.diagnostics.Phase3DiagnosticsUiState
import com.example.ui.components.DiagnosticSessionHistoryCard
import com.example.ui.components.DnsDiagnosticCard
import com.example.ui.components.GatewayDiagnosticCard
import com.example.ui.components.HanCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.HttpsDiagnosticCard
import com.example.ui.components.InternetStatusDiagnosticCard
import com.example.ui.components.JitterDiagnosticCard
import com.example.ui.components.KeyValueMetricRow
import com.example.ui.components.LatencyDiagnosticCard
import com.example.ui.components.OverallHealthControlCard
import com.example.ui.components.ProbeReliabilityCard

@Composable
fun DiagnosticsScreen(
    snapshot: NetworkSnapshot,
    phase3State: Phase3DiagnosticsUiState,
    diagnosticSessions: List<DiagnosticSessionEntity>,
    expandedSessionId: Long?,
    expandedDnsRecords: List<DnsDiagnosticEntity>,
    expandedLatencyRecords: List<LatencyDiagnosticEntity>,
    onConfigChange: (DiagnosticRunConfig) -> Unit,
    onRunFullDiagnostics: () -> Unit,
    onCancelDiagnostics: () -> Unit,
    onRunDnsTest: () -> Unit,
    onCompareDnsResolvers: () -> Unit,
    onRunLatencyTest: () -> Unit,
    onRunGatewayTest: () -> Unit,
    onRunHttpsTest: () -> Unit,
    onToggleExpandSession: (Long) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onClearDiagnosticHistory: () -> Unit,
    onOpenIntelligence: () -> Unit = {},
    onOpenOptimization: () -> Unit = {},
    onOpenHealthAssistant: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val unavailable = stringResource(R.string.unavailable_on_device)
    val isBusy = phase3State.progress.isRunning || phase3State.runningSingleTestKey != null
    val liveInternetResult = remember(
        snapshot.isOnline,
        snapshot.isValidated,
        snapshot.transport,
        snapshot.isVpnActive,
        phase3State.internetResult,
        phase3State.dnsState.activeResult,
        phase3State.httpsResult
    ) {
        phase3State.internetResult ?: InternetConnectivityAnalyzer.analyze(
            snapshot = snapshot,
            dnsResult = phase3State.dnsState.activeResult,
            httpsResult = phase3State.httpsResult
        )
    }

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
            // Shortcut to Phase 4 Local Network Intelligence
            item {
                HanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Insights,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Quality score, trends, anomalies & predictions",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = onOpenIntelligence,
                            modifier = Modifier.testTag("diagnostics_open_intelligence")
                        ) {
                            Text("Insights", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenOptimization,
                            modifier = Modifier.testTag("diagnostics_open_optimization")
                        ) {
                            Text("Optimize", maxLines = 1)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onOpenHealthAssistant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("diagnostics_open_health_assistant")
                    ) {
                        Text("Health Assistant & One-Tap Diagnose")
                    }
                }
            }

            // H & Controls: Overall Network Health Diagnostic Report + Run/Cancel Full Diagnostics
            item {
                OverallHealthControlCard(
                    progress = phase3State.progress,
                    report = phase3State.healthReport,
                    networkChangedWarning = phase3State.networkChangedWarning,
                    onRunFull = onRunFullDiagnostics,
                    onCancel = onCancelDiagnostics
                )
            }

            // A: Internet Connectivity
            item {
                InternetStatusDiagnosticCard(result = liveInternetResult)
            }

            // B: DNS Diagnostics
            item {
                DnsDiagnosticCard(
                    config = phase3State.config,
                    dnsState = phase3State.dnsState,
                    isBusy = isBusy,
                    onConfigChange = onConfigChange,
                    onRunDns = onRunDnsTest,
                    onCompareResolvers = onCompareDnsResolvers
                )
            }

            // C: Latency & Round-Trip
            item {
                LatencyDiagnosticCard(
                    config = phase3State.config,
                    result = phase3State.latencyResult,
                    isBusy = isBusy,
                    onConfigChange = onConfigChange,
                    onRunLatency = onRunLatencyTest
                )
            }

            // D: Jitter Analyzer
            item {
                JitterDiagnosticCard(jitter = phase3State.jitterResult)
            }

            // E: Packet Loss / Probe Reliability
            item {
                ProbeReliabilityCard(reliability = phase3State.probeReliabilityResult)
            }

            // F: Gateway Reachability
            item {
                GatewayDiagnosticCard(
                    result = phase3State.gatewayResult,
                    isBusy = isBusy,
                    onRunGateway = onRunGatewayTest
                )
            }

            // G: HTTPS & TLS Connectivity
            item {
                HttpsDiagnosticCard(
                    config = phase3State.config,
                    result = phase3State.httpsResult,
                    isBusy = isBusy,
                    onConfigChange = onConfigChange,
                    onRunHttps = onRunHttpsTest
                )
            }

            // Interface & Routing Inspector (preserved from existing app)
            item {
                HanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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

            // Diagnostic Session History (Room v4)
            item {
                DiagnosticSessionHistoryCard(
                    sessions = diagnosticSessions,
                    expandedSessionId = expandedSessionId,
                    expandedDnsRecords = expandedDnsRecords,
                    expandedLatencyRecords = expandedLatencyRecords,
                    onToggleExpand = onToggleExpandSession,
                    onDeleteSession = onDeleteSession,
                    onClearAll = onClearDiagnosticHistory
                )
            }

            item {
                HanCompanyFooter()
            }
        }
    }
}
