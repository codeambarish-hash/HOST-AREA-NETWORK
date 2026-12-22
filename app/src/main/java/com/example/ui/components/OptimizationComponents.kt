package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.optimization.DetectedNetworkProblem
import com.example.optimization.OptimizationComparisonResult
import com.example.optimization.OptimizationOutcome
import com.example.optimization.OptimizationPriority
import com.example.optimization.SafeActionType
import com.example.optimization.SmartOptimizationRecommendation
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras

@Composable
fun priorityColor(priority: OptimizationPriority): Color {
    val semantic = HanThemeExtras.semanticColors
    return when (priority) {
        OptimizationPriority.CRITICAL, OptimizationPriority.HIGH -> semantic.error
        OptimizationPriority.MEDIUM -> semantic.warning
        OptimizationPriority.LOW -> MaterialTheme.colorScheme.primary
        OptimizationPriority.INFORMATIONAL -> MaterialTheme.colorScheme.outline
    }
}

@Composable
fun outcomeColor(outcome: OptimizationOutcome): Color {
    val semantic = HanThemeExtras.semanticColors
    return when (outcome) {
        OptimizationOutcome.IMPROVED -> semantic.success
        OptimizationOutcome.DECREASED -> semantic.error
        OptimizationOutcome.NO_SIGNIFICANT_CHANGE -> MaterialTheme.colorScheme.primary
        OptimizationOutcome.INCONCLUSIVE -> semantic.warning
    }
}

@Composable
fun PriorityPill(priority: OptimizationPriority, modifier: Modifier = Modifier) {
    val c = priorityColor(priority)
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = c.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, c.copy(alpha = 0.45f))
    ) {
        Text(
            text = priority.label,
            style = MaterialTheme.typography.labelSmall,
            color = c,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun OutcomePill(outcome: OptimizationOutcome, modifier: Modifier = Modifier) {
    val c = outcomeColor(outcome)
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = c.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, c.copy(alpha = 0.45f))
    ) {
        Text(
            text = outcome.label,
            style = MaterialTheme.typography.labelSmall,
            color = c,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun DetectedProblemCard(
    problem: DetectedNetworkProblem,
    modifier: Modifier = Modifier
) {
    HanCard(
        modifier = modifier,
        borderColor = priorityColor(problem.severity).copy(alpha = 0.45f)
    ) {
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
                    imageVector = Icons.Filled.Warning,
                    contentDescription = problem.severity.label,
                    tint = priorityColor(problem.severity),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = problem.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            PriorityPill(priority = problem.severity)
        }

        Text(
            text = "${problem.affectedMetric} • ${problem.sampleCount} sample(s) • ${formatTimestamp(problem.detectedAtMillis)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Observed: ${problem.observedEvidence}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (problem.possibleCauses.isNotEmpty()) {
            Text(
                text = "Possible cause: ${problem.possibleCauses.first()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SmartRecommendationCard(
    recommendation: SmartOptimizationRecommendation,
    onStartWorkflow: () -> Unit,
    onLaunchSafeAction: (SafeActionType) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    HanCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = recommendation.problemTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Risk: ${recommendation.riskLevel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PriorityPill(priority = recommendation.priority)
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("p6_dismiss_rec_${recommendation.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss recommendation",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Text(
            text = recommendation.suggestedAction,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Purpose: ${recommendation.expectedPurpose}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Verify: ${recommendation.verificationProcedure}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onStartWorkflow,
                modifier = Modifier
                    .weight(1f)
                    .testTag("p6_start_guide_${recommendation.id}")
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Guided Fix", maxLines = 1)
            }
            recommendation.safeAction?.let { action ->
                OutlinedButton(
                    onClick = { onLaunchSafeAction(action) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("p6_safe_action_${recommendation.id}")
                ) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Settings", maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun BeforeAfterComparisonCard(
    comparison: OptimizationComparisonResult,
    modifier: Modifier = Modifier
) {
    val semantic = HanThemeExtras.semanticColors
    HanCard(
        modifier = modifier,
        borderColor = outcomeColor(comparison.outcome).copy(alpha = 0.5f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Before & After Verification",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutcomePill(outcome = comparison.outcome)
        }

        if (comparison.networkChanged) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = semantic.warningContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Network changed (${comparison.baselineNetworkType} → ${comparison.afterNetworkType}). Results cannot be attributed solely to this action.",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.onWarningContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        Text(
            text = comparison.summary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (comparison.deltas.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            comparison.deltas.forEach { row ->
                val deltaTint = when (row.improved) {
                    true -> semantic.success
                    false -> semantic.error
                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = row.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${row.beforeFormatted} → ${row.afterFormatted}",
                            style = HanMonoStyles.Small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = row.deltaLabel,
                        style = HanMonoStyles.Medium,
                        color = deltaTint
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyOptimizationHealthyCard(
    onRunAnalysis: () -> Unit,
    onStartGeneralGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    HanCard(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = HanThemeExtras.semanticColors.success,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "No Major Problems Detected",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Current live checks and recent diagnostics show no actionable issues.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onRunAnalysis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("p6_reanalyze_button")
            ) {
                Text("Recheck Now")
            }
            TextButton(
                onClick = onStartGeneralGuide,
                modifier = Modifier
                    .weight(1f)
                    .testTag("p6_start_general_guide_button")
            ) {
                Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Check Guide")
            }
        }
    }
}
