package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.room.NetworkHealthReportEntity
import com.example.health.ContextualRecommendation
import com.example.health.DetectedHealthIssue
import com.example.health.HealthDimensionScore
import com.example.health.HealthIssueSeverity
import com.example.health.HealthReportComparison
import com.example.health.HealthStatus
import com.example.health.OneTapDiagnosisProgress
import com.example.health.OneTapDiagnosisStep
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HealthScoreRing(
    score: Int,
    status: HealthStatus,
    modifier: Modifier = Modifier
) {
    val animatedFraction by animateFloatAsState(
        targetValue = (score.coerceIn(0, 100) / 100f),
        animationSpec = tween(durationMillis = 700),
        label = "health_score_arc"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeColor = when (status) {
        HealthStatus.EXCELLENT, HealthStatus.GOOD -> MaterialTheme.colorScheme.primary
        HealthStatus.FAIR -> MaterialTheme.colorScheme.tertiary
        HealthStatus.POOR, HealthStatus.NO_CONNECTION -> MaterialTheme.colorScheme.error
    }

    Box(
        modifier = modifier.size(144.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(132.dp)) {
            val stroke = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = trackColor,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                style = stroke
            )
            drawArc(
                color = activeColor,
                startAngle = 140f,
                sweepAngle = 260f * animatedFraction,
                useCenter = false,
                style = stroke
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$score",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = status.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = activeColor
            )
        }
    }
}

@Composable
fun HealthDimensionRow(dimension: HealthDimensionScore) {
    val barColor = when {
        !dimension.isAvailable || dimension.score == null -> MaterialTheme.colorScheme.outlineVariant
        dimension.score >= 75 -> MaterialTheme.colorScheme.primary
        dimension.score >= 50 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dimension.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = dimension.measuredValue,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = dimension.score?.let { "$it" } ?: "—",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (dimension.isAvailable) barColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LinearProgressIndicator(
            progress = { ((dimension.score ?: 0).coerceIn(0, 100)) / 100f },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        Text(
            text = dimension.note,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun OneTapProgressCard(progress: OneTapDiagnosisProgress) {
    HanCard(modifier = Modifier.testTag("health_progress_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.HealthAndSafety,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "7-Step Network Diagnosis",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = progress.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { progress.progressFraction.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
        )
        Spacer(Modifier.height(10.dp))
        OneTapDiagnosisStep.entries.forEach { step ->
            val done = step in progress.completedSteps
            val active = progress.currentStep == step
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = when {
                        done -> MaterialTheme.colorScheme.primary
                        active -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                )
                Text(
                    text = "${step.order}. ${step.label}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (done || active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun TroubleshootingIssueCard(
    issue: DetectedHealthIssue,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val badgeColor = when (issue.severity) {
        HealthIssueSeverity.CRITICAL, HealthIssueSeverity.HIGH -> MaterialTheme.colorScheme.errorContainer
        HealthIssueSeverity.MEDIUM -> MaterialTheme.colorScheme.tertiaryContainer
        HealthIssueSeverity.LOW, HealthIssueSeverity.INFO -> MaterialTheme.colorScheme.secondaryContainer
    }
    val badgeContent = when (issue.severity) {
        HealthIssueSeverity.CRITICAL, HealthIssueSeverity.HIGH -> MaterialTheme.colorScheme.onErrorContainer
        HealthIssueSeverity.MEDIUM -> MaterialTheme.colorScheme.onTertiaryContainer
        HealthIssueSeverity.LOW, HealthIssueSeverity.INFO -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    HanCard(modifier = Modifier.testTag("troubleshoot_issue_${issue.id}")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = badgeContent
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = issue.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeColor
                ) {
                    Text(
                        text = issue.severity.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeContent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            IconButton(
                onClick = onToggleExpand,
                modifier = Modifier.testTag("toggle_issue_${issue.id}")
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse steps" else "Expand steps"
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        KeyValueMetricRow("Condition", issue.detectedCondition)
        KeyValueMetricRow("Possible cause", issue.possibleCause)
        KeyValueMetricRow("Recommended", issue.recommendedSolution)
        KeyValueMetricRow("Result", issue.diagnosticResult)

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalDivider()
                Text(
                    text = "Step-by-Step Troubleshooting",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                issue.steps.forEach { step ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Step ${step.number}: ${step.title}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = step.instruction,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Check: ${step.verificationHint}",
                                style = MaterialTheme.typography.labelSmall,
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
fun ContextualRecommendationCard(rec: ContextualRecommendation) {
    HanCard(modifier = Modifier.testTag("recommendation_${rec.id}")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Lightbulb,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 2.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = rec.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = rec.actionSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Evidence: ${rec.evidence}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun ReportComparisonCard(comparison: HealthReportComparison) {
    val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    HanCard(modifier = Modifier.testTag("health_report_comparison_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.CompareArrows,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Report Comparison",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = comparison.summary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        KeyValueMetricRow(
            "Older (${fmt.format(Date(comparison.older.timestamp))})",
            "${comparison.older.healthScore}/100 • ${comparison.older.statusLabel}"
        )
        KeyValueMetricRow(
            "Newer (${fmt.format(Date(comparison.newer.timestamp))})",
            "${comparison.newer.healthScore}/100 • ${comparison.newer.statusLabel}"
        )
        KeyValueMetricRow(
            "Score Delta",
            "${if (comparison.scoreDelta >= 0) "+" else ""}${comparison.scoreDelta} pts"
        )
        comparison.latencyDeltaMs?.let {
            KeyValueMetricRow(
                "Latency Delta",
                "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.0f", it)} ms"
            )
        }
        comparison.signalDeltaDbm?.let {
            KeyValueMetricRow(
                "Signal Delta",
                "${if (it >= 0) "+" else ""}$it dBm"
            )
        }
        comparison.stabilityDeltaPercent?.let {
            KeyValueMetricRow(
                "Stability Delta",
                "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.0f", it)}%"
            )
        }
    }
}

@Composable
fun SavedHealthReportCard(
    report: NetworkHealthReportEntity,
    isSelectedForCompare: Boolean,
    onToggleCompare: () -> Unit,
    onDelete: () -> Unit
) {
    val fmt = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault())
    val status = HealthStatus.fromLabel(report.statusLabel)
    val scoreColor = when (status) {
        HealthStatus.EXCELLENT, HealthStatus.GOOD -> MaterialTheme.colorScheme.primary
        HealthStatus.FAIR -> MaterialTheme.colorScheme.tertiary
        HealthStatus.POOR, HealthStatus.NO_CONNECTION -> MaterialTheme.colorScheme.error
    }

    HanCard(modifier = Modifier.testTag("saved_health_report_${report.id}")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${report.healthScore}/100 • ${report.statusLabel}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = scoreColor
                )
                Text(
                    text = "${report.networkType} • ${fmt.format(Date(report.timestamp))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(
                onClick = onToggleCompare,
                modifier = Modifier.testTag("compare_report_${report.id}")
            ) {
                Text(if (isSelectedForCompare) "Selected" else "Compare")
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_report_${report.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Delete report",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = report.summaryText.ifBlank { "No summary recorded." },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (report.issueCount > 0 || report.latencyMs != null || report.stabilityPercent != null) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Issues: ${report.issueCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                report.latencyMs?.let {
                    Text(
                        text = "Latency: ${String.format(Locale.US, "%.0f", it)} ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                report.stabilityPercent?.let {
                    Text(
                        text = "Stability: ${String.format(Locale.US, "%.0f", it)}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (report.issuesSummary.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Detected: ${report.issuesSummary}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
