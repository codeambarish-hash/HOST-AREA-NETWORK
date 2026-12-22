package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticEntity
import com.example.data.local.room.LatencyDiagnosticEntity
import com.example.data.telemetry.SignalQuality
import com.example.ui.theme.HanMonoStyles
import java.util.Locale

@Composable
fun DiagnosticSessionHistoryCard(
    sessions: List<DiagnosticSessionEntity>,
    expandedSessionId: Long?,
    expandedDnsRecords: List<DnsDiagnosticEntity>,
    expandedLatencyRecords: List<LatencyDiagnosticEntity>,
    onToggleExpand: (Long) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    HanCard(modifier = modifier.testTag("phase3_diagnostic_history_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text("Diagnostic History (${sessions.size})", style = MaterialTheme.typography.titleMedium)
            }
            if (sessions.isNotEmpty()) {
                TextButton(
                    onClick = onClearAll,
                    modifier = Modifier.testTag("clear_diagnostic_history_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Clear")
                }
            }
        }

        if (sessions.isEmpty()) {
            Text(
                text = "Completed and interrupted diagnostic sessions are stored locally in Room.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            sessions.forEachIndexed { idx, session ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val expanded = expandedSessionId == session.id
                val quality = when (session.overallStatus) {
                    "Healthy" -> SignalQuality.EXCELLENT
                    "Minor Issues" -> SignalQuality.FAIR
                    "Unstable" -> SignalQuality.WEAK
                    "Connection Problem" -> SignalQuality.POOR
                    else -> SignalQuality.UNAVAILABLE
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${session.networkType} • ${formatTimestamp(session.timestamp)}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                            )
                            Text(
                                text = session.summary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPillBadge(label = session.overallStatus, quality = quality)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { onToggleExpand(session.id) }) {
                            Icon(
                                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (expanded) "Collapse session details" else "Expand session details",
                                modifier = Modifier.size(18.dp)
                            )
                            Text(if (expanded) "Hide details" else "Details")
                        }
                        IconButton(onClick = { onDeleteSession(session.id) }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Delete diagnostic session",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (expanded) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                KeyValueMetricRow("Internet", session.internetStatus)
                                session.dnsStatus?.let { KeyValueMetricRow("DNS", it) }
                                session.gatewayStatus?.let { KeyValueMetricRow("Gateway", it) }
                                session.httpsStatus?.let { KeyValueMetricRow("HTTPS", it) }
                                session.averageLatency?.let {
                                    KeyValueMetricRow("Avg Latency", "${String.format(Locale.US, "%.1f", it)} ms")
                                }
                                session.averageJitter?.let {
                                    KeyValueMetricRow("Avg Jitter", "${String.format(Locale.US, "%.1f", it)} ms")
                                }
                                if (expandedDnsRecords.isNotEmpty()) {
                                    Text("DNS Records:", style = MaterialTheme.typography.labelSmall)
                                    expandedDnsRecords.forEach { d ->
                                        Text(
                                            "${d.domain} @ ${d.resolverAddress}: ${if (d.success) "${d.responseTime ?: 0} ms" else "Failed"}",
                                            style = HanMonoStyles.Small,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (expandedLatencyRecords.isNotEmpty()) {
                                    Text("Latency Probes (${expandedLatencyRecords.size}):", style = MaterialTheme.typography.labelSmall)
                                    val okCount = expandedLatencyRecords.count { it.success }
                                    Text(
                                        "$okCount succeeded, ${expandedLatencyRecords.size - okCount} failed (${expandedLatencyRecords.first().probeMethod})",
                                        style = HanMonoStyles.Small,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
