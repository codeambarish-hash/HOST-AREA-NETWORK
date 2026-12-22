package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.room.NetworkAnomalyEntity
import com.example.data.local.room.NetworkInsightEntity
import com.example.data.local.room.NetworkRecommendationEntity
import com.example.intelligence.AnomalySensitivity
import com.example.intelligence.ComparisonMode
import com.example.intelligence.IntelligenceSettings
import com.example.intelligence.MetricPrediction
import com.example.intelligence.NetworkComparisonResult
import com.example.intelligence.NetworkQualityReport
import com.example.intelligence.PredictionReport
import com.example.intelligence.QualityClassification
import com.example.intelligence.TrendAnalysisResult
import com.example.intelligence.TrendMetric
import com.example.intelligence.TrendPeriod
import com.example.ui.theme.HanThemeExtras
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun fmtTimestamp(ms: Long?): String {
    if (ms == null) return "Not analyzed yet"
    return SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(ms))
}

@Composable
fun QualityOverviewCard(
    report: NetworkQualityReport?,
    isAnalyzing: Boolean,
    lastAnalyzedMillis: Long?,
    onReanalyze: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val semantic = HanThemeExtras.semanticColors

    HanCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            QualityScoreGauge(
                score = report?.score,
                classification = report?.classification ?: QualityClassification.INSUFFICIENT_DATA
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Network Quality",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val badgeColor = when (report?.classification) {
                    QualityClassification.EXCELLENT -> semantic.success
                    QualityClassification.GOOD -> MaterialTheme.colorScheme.secondary
                    QualityClassification.FAIR -> semantic.warning
                    QualityClassification.POOR, QualityClassification.UNSTABLE -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.outline
                }
                Surface(
                    color = badgeColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = report?.classification?.label ?: "Insufficient Data",
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = report?.dataSufficiencyLabel ?: "Run analysis to evaluate local history",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Updated: ${fmtTimestamp(lastAnalyzedMillis)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (isAnalyzing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        report?.instabilityNote?.let { note ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        report?.scoreChangeExplanation?.let { deltaNote ->
            Text(
                text = deltaNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.testTag("quality_breakdown_toggle")
            ) {
                Text(if (expanded) "Hide formula breakdown" else "How score is calculated")
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            OutlinedButton(
                onClick = onReanalyze,
                enabled = !isAnalyzing,
                modifier = Modifier.testTag("intelligence_reanalyze_button")
            ) {
                Text("Analyze")
            }
        }

        AnimatedVisibility(visible = expanded && report != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                report?.dimensions?.forEach { dim ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${dim.label} (${if (dim.available) "${dim.effectiveWeightPercent}% eff." else "missing"})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = dim.score?.let { "${it.toInt()}/100" } ?: "—",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (dim.available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )
                        }
                        Text(
                            text = "${dim.measuredValueLabel} • ${dim.formulaSummary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = "Missing metrics are excluded and remaining weights are re-normalized — never treated as 100.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun PerformanceTrendsCard(
    trendResult: TrendAnalysisResult?,
    selectedPeriod: TrendPeriod,
    selectedMetric: TrendMetric,
    onSelectPeriod: (TrendPeriod) -> Unit,
    onSelectMetric: (TrendMetric) -> Unit
) {
    HanCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Filled.Timeline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Performance Trends", style = MaterialTheme.typography.titleMedium)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TrendPeriod.entries.forEach { period ->
                FilterChip(
                    selected = selectedPeriod == period,
                    onClick = { onSelectPeriod(period) },
                    label = { Text(period.label) },
                    modifier = Modifier.testTag("trend_period_${period.name.lowercase()}")
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TrendMetric.entries.forEach { metric ->
                FilterChip(
                    selected = selectedMetric == metric,
                    onClick = { onSelectMetric(metric) },
                    label = { Text(metric.label) },
                    modifier = Modifier.testTag("trend_metric_${metric.name.lowercase()}")
                )
            }
        }

        TrendSeriesBarChart(
            buckets = trendResult?.buckets.orEmpty(),
            metric = selectedMetric
        )

        trendResult?.insights?.take(3)?.forEach { insight ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(insight.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(insight.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun DetectedPatternsCard(
    insights: List<NetworkInsightEntity>,
    onDismiss: (Long) -> Unit
) {
    val active = insights.filter { !it.dismissed }
    var expandedId by remember { mutableStateOf<Long?>(null) }

    HanCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Insights, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text("Detected Patterns", style = MaterialTheme.typography.titleMedium)
            }
            Text("${active.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (active.isEmpty()) {
            Text(
                text = "No recurring patterns detected yet. At least 3–5 observations are required before HAN reports a pattern.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            active.take(6).forEach { item ->
                val isOpen = expandedId == item.id
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedId = if (isOpen) null else item.id }
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onDismiss(item.id) },
                                modifier = Modifier.testTag("dismiss_insight_${item.id}")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Dismiss insight", modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(
                            text = item.evidence,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        AnimatedVisibility(visible = isOpen) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = "Correlation note: based on ${item.sampleCount} local sample(s); does not prove a single cause.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AnomaliesCard(
    anomalies: List<NetworkAnomalyEntity>,
    enabled: Boolean,
    onDismiss: (Long) -> Unit
) {
    val active = anomalies.filter { !it.dismissed }
    val semantic = HanThemeExtras.semanticColors

    HanCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = semantic.warning)
                Text("Anomalies", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                if (enabled) "${active.size}" else "Paused",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        when {
            !enabled -> Text(
                text = "Anomaly detection is disabled in Intelligence Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            active.isEmpty() -> Text(
                text = "No unusual deviations detected against your recent baseline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> active.take(6).forEach { a ->
                val sevColor = when (a.severity) {
                    "HIGH" -> MaterialTheme.colorScheme.error
                    "MEDIUM" -> semantic.warning
                    else -> MaterialTheme.colorScheme.secondary
                }
                Surface(
                    color = sevColor.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(a.metricType, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                                Text(a.severity, style = MaterialTheme.typography.labelSmall, color = sevColor, fontWeight = FontWeight.SemiBold)
                            }
                            Text(a.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Detected ${fmtTimestamp(a.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        }
                        IconButton(
                            onClick = { onDismiss(a.id) },
                            modifier = Modifier.testTag("dismiss_anomaly_${a.id}")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Dismiss anomaly", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PredictionsCard(
    predictionReport: PredictionReport?,
    enabled: Boolean
) {
    HanCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Filled.TrendingUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Local Trend Estimates", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            text = "Predictions are statistical estimates from local history, never guaranteed future performance.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (!enabled) {
            Text(
                text = "Predictions are disabled in Intelligence Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else if (predictionReport == null) {
            Text(
                text = "Not enough historical data.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            PredictionMetricRow(predictionReport.download)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PredictionMetricRow(predictionReport.upload)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PredictionMetricRow(predictionReport.latency)
            predictionReport.instabilityWindowNote?.let { note ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(10.dp))
                }
            }
        }
    }
}

@Composable
private fun PredictionMetricRow(pred: MetricPrediction) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(pred.metricLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = if (pred.sufficientData) pred.trendDirection else "Insufficient",
                style = MaterialTheme.typography.labelSmall,
                color = if (pred.sufficientData) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
            )
        }
        Text(
            text = pred.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (pred.sufficientData) {
            Text(
                text = "${pred.confidence?.label ?: "Low"} • ${pred.historicalPeriodLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
fun RecommendationsCard(
    recommendations: List<NetworkRecommendationEntity>,
    enabled: Boolean,
    onDismiss: (Long) -> Unit
) {
    val active = recommendations.filter { !it.dismissed }

    HanCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Smart Recommendations", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                if (enabled) "${active.size}" else "Paused",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        when {
            !enabled -> Text(
                text = "Recommendations are disabled in Intelligence Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            active.isEmpty() -> Text(
                text = "No action suggestions right now. Recommendations appear only when local measurements show an issue.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> active.take(6).forEach { rec ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(rec.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                            Text(rec.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Evidence: ${rec.evidence}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                        IconButton(
                            onClick = { onDismiss(rec.id) },
                            modifier = Modifier.testTag("dismiss_rec_${rec.id}")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Dismiss recommendation", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NetworkComparisonsCard(
    comparison: NetworkComparisonResult?,
    selectedMode: ComparisonMode,
    onSelectMode: (ComparisonMode) -> Unit
) {
    HanCard {
        Text("Network Comparisons", style = MaterialTheme.typography.titleMedium)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ComparisonMode.entries.forEach { mode ->
                FilterChip(
                    selected = selectedMode == mode,
                    onClick = { onSelectMode(mode) },
                    label = { Text(mode.label) },
                    modifier = Modifier.testTag("compare_mode_${mode.name.lowercase()}")
                )
            }
        }

        if (comparison == null) {
            Text("Run analysis to compare saved records.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${comparison.labelA} (n=${comparison.sampleCountA}) vs ${comparison.labelB} (n=${comparison.sampleCountB})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = comparison.timeRangeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (comparison.isIncomplete) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = comparison.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            } else {
                Text(comparison.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                comparison.rows.forEach { row ->
                    ComparisonMetricBarRow(
                        row = row,
                        labelA = comparison.labelA,
                        labelB = comparison.labelB
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IntelligenceSettingsSheet(
    settings: IntelligenceSettings,
    onUpdateSettings: (IntelligenceSettings) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }
    val periodOptions = listOf(1, 7, 30, 90)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Intelligence Settings", style = MaterialTheme.typography.titleLarge)
            Text(
                "All analysis runs locally on-device with zero API keys or cloud uploads.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SettingsToggleRow("Enable local analysis", settings.enabled) {
                onUpdateSettings(settings.copy(enabled = it))
            }
            SettingsToggleRow("Anomaly detection", settings.anomalyDetectionEnabled) {
                onUpdateSettings(settings.copy(anomalyDetectionEnabled = it))
            }
            SettingsToggleRow("Trend-based predictions", settings.predictionsEnabled) {
                onUpdateSettings(settings.copy(predictionsEnabled = it))
            }
            SettingsToggleRow("Smart recommendations", settings.recommendationsEnabled) {
                onUpdateSettings(settings.copy(recommendationsEnabled = it))
            }

            Text("Analysis period", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                periodOptions.forEach { days ->
                    FilterChip(
                        selected = settings.analysisPeriodDays == days,
                        onClick = { onUpdateSettings(settings.copy(analysisPeriodDays = days)) },
                        label = { Text("${days}d") }
                    )
                }
            }

            Text("Anomaly sensitivity", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnomalySensitivity.entries.forEach { sens ->
                    FilterChip(
                        selected = settings.anomalySensitivity == sens,
                        onClick = { onUpdateSettings(settings.copy(anomalySensitivity = sens)) },
                        label = { Text(sens.label) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
                onClick = { confirmClear = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("clear_intelligence_history_button")
            ) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(8.dp))
                Text("Clear intelligence history")
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear intelligence history?") },
            text = { Text("Removes generated insights, anomalies, and recommendations. Speed tests and diagnostics remain untouched.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClearHistory()
                    }
                ) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
