package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.telemetry.NetworkSnapshot
import com.example.health.HealthStatus
import com.example.health.Phase9HealthUiState
import com.example.ui.components.ContextualRecommendationCard
import com.example.ui.components.HanCard
import com.example.ui.components.HealthDimensionRow
import com.example.ui.components.HealthScoreRing
import com.example.ui.components.KeyValueMetricRow
import com.example.ui.components.OneTapProgressCard
import com.example.ui.components.ReportComparisonCard
import com.example.ui.components.SavedHealthReportCard
import com.example.ui.components.TroubleshootingIssueCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthAssistantScreen(
    snapshot: NetworkSnapshot,
    state: Phase9HealthUiState,
    onRunDiagnosis: () -> Unit,
    onToggleCompareReport: (Long) -> Unit,
    onDeleteReport: (Long) -> Unit,
    onClearAllReports: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var expandedIssueId by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val tabs = listOf("Health", "Troubleshoot", "Stability", "Reports")

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Diagnostic Reports?") },
            text = { Text("This deletes all saved Phase 9 health diagnostic reports from this device. Earlier monitoring records remain safe.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAllReports()
                    },
                    modifier = Modifier.testTag("confirm_clear_health_reports")
                ) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(title, maxLines = 1) },
                    modifier = Modifier.testTag("health_tab_${title.lowercase(Locale.US)}")
                )
            }
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 960.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        // Hero Health Score Card + Prominent One-Tap Diagnose Network Button
                        item {
                            val scoreResult = state.scoreResult
                            val score = scoreResult?.overallScore ?: if (snapshot.isOnline) 0 else 0
                            val status = scoreResult?.status ?: HealthStatus.NO_CONNECTION
                            val timeFmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())

                            HanCard(modifier = Modifier.testTag("health_score_hero_card")) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Network Health Score",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    HealthScoreRing(score = score, status = status)
                                    Text(
                                        text = scoreResult?.summary
                                            ?: "Tap Diagnose Network to evaluate connectivity, DNS, latency, signal, and stability locally.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    state.lastDiagnosedMillis?.let {
                                        Text(
                                            text = "Last diagnosed: ${timeFmt.format(Date(it))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Button(
                                        onClick = onRunDiagnosis,
                                        enabled = !state.progress.isRunning,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("diagnose_network_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = null
                                        )
                                        Text(
                                            text = if (state.progress.isRunning) "Diagnosing…" else "Diagnose Network",
                                            modifier = Modifier.padding(start = 6.dp)
                                        )
                                    }
                                    if (state.issues.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = { selectedTab = 1 },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("health_view_issues_button")
                                        ) {
                                            Icon(Icons.Filled.Build, contentDescription = null)
                                            Text(
                                                text = "Open Troubleshoot (${state.issues.size} issue${if (state.issues.size == 1) "" else "s"})",
                                                modifier = Modifier.padding(start = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (state.progress.isRunning || state.progress.completedSteps.isNotEmpty()) {
                            item {
                                OneTapProgressCard(progress = state.progress)
                            }
                        }

                        state.scoreResult?.let { sr ->
                            item {
                                HanCard(modifier = Modifier.testTag("health_dimensions_card")) {
                                    Text(
                                        text = "Dimension Breakdown",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "100% local & API-key-free. Unavailable metrics are excluded rather than marked failed.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    sr.dimensions.forEachIndexed { idx, dim ->
                                        HealthDimensionRow(dim)
                                        if (idx < sr.dimensions.lastIndex) {
                                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                        }
                                    }
                                }
                            }
                        }

                        if (state.recommendations.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Smart Recommendations",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            items(state.recommendations, key = { it.id }) { rec ->
                                ContextualRecommendationCard(rec)
                            }
                        }
                    }

                    1 -> {
                        // Troubleshoot Tab
                        if (state.issues.isEmpty()) {
                            item {
                                HanCard(modifier = Modifier.testTag("troubleshoot_empty_card")) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "No Active Problems Detected",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Run Diagnose Network to verify live internet, DNS, signal, latency, and stability.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = onRunDiagnosis,
                                            enabled = !state.progress.isRunning,
                                            modifier = Modifier.testTag("troubleshoot_run_diagnosis")
                                        ) {
                                            Text(if (state.progress.isRunning) "Diagnosing…" else "Diagnose Network")
                                        }
                                    }
                                }
                            }
                        } else {
                            items(state.issues, key = { it.id }) { issue ->
                                TroubleshootingIssueCard(
                                    issue = issue,
                                    expanded = expandedIssueId == issue.id,
                                    onToggleExpand = {
                                        expandedIssueId = if (expandedIssueId == issue.id) null else issue.id
                                    }
                                )
                            }
                        }

                        if (state.recommendations.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Contextual Next Steps",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            items(state.recommendations, key = { "tr_${it.id}" }) { rec ->
                                ContextualRecommendationCard(rec)
                            }
                        }
                    }

                    2 -> {
                        // Stability Tab
                        val st = state.stabilityReport
                        item {
                            HanCard(modifier = Modifier.testTag("stability_summary_card")) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ShowChart,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Stability Analysis (${st.windowLabel})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = st.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(10.dp))
                                KeyValueMetricRow(
                                    "Connection Stability",
                                    st.stabilityPercent?.let { "${String.format(Locale.US, "%.0f", it)}%" } ?: "Unavailable"
                                )
                                KeyValueMetricRow("Interruptions", "${st.interruptionCount}")
                                KeyValueMetricRow("Recoveries", "${st.recoveryCount}")
                                KeyValueMetricRow("Events Analyzed", "${st.eventCount}")
                                KeyValueMetricRow(
                                    "Historical Comparison",
                                    st.historicalDeltaPercent?.let {
                                        "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.0f", it)}% vs previous 24h"
                                    } ?: "Need older history"
                                )
                            }
                        }

                        item {
                            HanCard(modifier = Modifier.testTag("stability_consistency_card")) {
                                Text(
                                    text = "Latency & Signal Consistency",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(8.dp))
                                KeyValueMetricRow(
                                    "Mean Latency",
                                    st.meanLatencyMs?.let { "${String.format(Locale.US, "%.0f", it)} ms" } ?: "Unavailable"
                                )
                                KeyValueMetricRow(
                                    "Latency Variation (StdDev)",
                                    st.latencyStdDevMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "Need 2+ samples"
                                )
                                KeyValueMetricRow("Latency Consistency", st.latencyConsistencyLabel)
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                KeyValueMetricRow(
                                    "Signal Range (dBm)",
                                    if (st.signalMinDbm != null && st.signalMaxDbm != null) {
                                        "${st.signalMinDbm} to ${st.signalMaxDbm} dBm"
                                    } else {
                                        "Unavailable"
                                    }
                                )
                                KeyValueMetricRow(
                                    "Signal Fluctuation Spread",
                                    st.signalSpreadDbm?.let { "$it dB" } ?: "Unavailable"
                                )
                                KeyValueMetricRow("Signal Behavior", st.signalFluctuationLabel)
                                KeyValueMetricRow("Samples Evaluated", "${st.sampleCount}")
                            }
                        }
                    }

                    3 -> {
                        // Reports History Tab
                        item {
                            HanCard(modifier = Modifier.testTag("reports_header_card")) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Diagnostic Report History",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Select any 2 reports to compare side-by-side.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (state.reports.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = { showClearConfirm = true },
                                            modifier = Modifier.testTag("clear_health_reports_button")
                                        ) {
                                            Icon(Icons.Filled.DeleteSweep, contentDescription = null)
                                            Text("Clear", modifier = Modifier.padding(start = 4.dp))
                                        }
                                    }
                                }
                            }
                        }

                        state.comparison?.let { comp ->
                            item {
                                ReportComparisonCard(comparison = comp)
                            }
                        }

                        if (state.reports.isEmpty()) {
                            item {
                                HanCard(modifier = Modifier.testTag("reports_empty_card")) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.HealthAndSafety,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "No Saved Reports Yet",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Run Diagnose Network to save your first local health report.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            items(state.reports, key = { it.id }) { report ->
                                SavedHealthReportCard(
                                    report = report,
                                    isSelectedForCompare = report.id in state.selectedCompareIds,
                                    onToggleCompare = { onToggleCompareReport(report.id) },
                                    onDelete = { onDeleteReport(report.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
