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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.room.OptimizationSessionEntity
import com.example.optimization.OptimizationOutcome
import com.example.optimization.Phase6OptimizationUiState
import com.example.optimization.SafeActionType
import com.example.optimization.SmartOptimizationRecommendation
import com.example.optimization.TroubleshootingWorkflowType
import com.example.optimization.WorkflowStepKind
import com.example.ui.components.BeforeAfterComparisonCard
import com.example.ui.components.DetectedProblemCard
import com.example.ui.components.EmptyOptimizationHealthyCard
import com.example.ui.components.HanCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.OutcomePill
import com.example.ui.components.SmartRecommendationCard
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.HanThemeExtras

/**
 * Phase 6 Smart Network Optimization & Automated Troubleshooting Dashboard.
 * Three clean Material 3 tabs: Overview, Guided Fix, History.
 */
@Composable
fun OptimizationScreen(
    state: Phase6OptimizationUiState,
    onRefreshAnalysis: () -> Unit,
    onStartWorkflowFromRecommendation: (SmartOptimizationRecommendation) -> Unit,
    onStartGeneralWorkflow: () -> Unit,
    onResumeSession: (OptimizationSessionEntity) -> Unit,
    onExecuteCurrentStep: () -> Unit,
    onSkipCurrentStep: () -> Unit,
    onCancelWorkflow: () -> Unit,
    onLaunchSafeAction: (SafeActionType) -> Unit,
    onDismissRecommendation: (String) -> Unit,
    onDeleteHistorySession: (Long) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var confirmClearHistory by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshAnalysis()
    }

    // Automatically surface Guided Fix tab when a workflow becomes active
    LaunchedEffect(state.activeWorkflow?.sessionId) {
        if (state.activeWorkflow != null) {
            selectedTab = 1
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Overview") },
                modifier = Modifier.testTag("p6_tab_overview")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Guided Fix") },
                modifier = Modifier.testTag("p6_tab_guided")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("History") },
                modifier = Modifier.testTag("p6_tab_history")
            )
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        // A. Current Network Condition
                        item {
                            HanCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = state.currentNetworkLabel,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${state.currentQualityLabel} • ${state.detectedProblems.size} issue(s) • " +
                                                (state.lastAnalyzedAtMillis?.let { "Checked ${formatTimestamp(it)}" } ?: "Not checked yet"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onRefreshAnalysis,
                                        enabled = !state.isAnalyzing,
                                        modifier = Modifier.testTag("p6_analyze_now_button")
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (state.isAnalyzing) "Checking…" else "Scan")
                                    }
                                }
                                Text(
                                    text = "100% local rule-based optimization. HAN never modifies system settings silently.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Resumable session banner if an earlier workflow was interrupted
                        val resumable = state.resumableSession
                        if (resumable != null && state.activeWorkflow == null) {
                            item {
                                HanCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Unfinished Troubleshooting",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${resumable.problemTitle} • Step ${resumable.currentStepIndex + 1}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Button(
                                            onClick = { onResumeSession(resumable) },
                                            modifier = Modifier.testTag("p6_resume_session_button")
                                        ) {
                                            Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Resume")
                                        }
                                    }
                                }
                            }
                        }

                        // Latest comparison result if available
                        state.latestComparison?.let { cmp ->
                            item { BeforeAfterComparisonCard(comparison = cmp) }
                        }

                        // B. Detected Problems
                        if (state.detectedProblems.isEmpty()) {
                            item {
                                EmptyOptimizationHealthyCard(
                                    onRunAnalysis = onRefreshAnalysis,
                                    onStartGeneralGuide = onStartGeneralWorkflow
                                )
                            }
                        } else {
                            item {
                                Text(
                                    text = "Detected Problems",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            items(state.detectedProblems, key = { it.problemKey }) { problem ->
                                DetectedProblemCard(problem = problem)
                            }
                        }

                        // C. Smart Recommendations
                        if (state.recommendations.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Recommended Actions",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            items(state.recommendations, key = { it.id }) { rec ->
                                SmartRecommendationCard(
                                    recommendation = rec,
                                    onStartWorkflow = { onStartWorkflowFromRecommendation(rec) },
                                    onLaunchSafeAction = onLaunchSafeAction,
                                    onDismiss = { onDismissRecommendation(rec.id) }
                                )
                            }
                        }
                    }

                    1 -> {
                        // D. Guided Troubleshooting Workflow
                        val workflow = state.activeWorkflow
                        if (workflow == null) {
                            item {
                                HanCard {
                                    Text(
                                        text = "Guided Troubleshooting",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Pick a detected recommendation from Overview, or launch a step-by-step latency & stability guide below.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = onStartGeneralWorkflow,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("p6_guided_start_general")
                                    ) {
                                        Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Start General Optimization Guide")
                                    }
                                }
                            }
                        } else {
                            item {
                                HanCard {
                                    Text(
                                        text = workflow.workflowType.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Issue: ${workflow.problemTitle}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    LinearProgressIndicator(
                                        progress = { workflow.progressFraction.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = "Step ${(workflow.currentStepIndex + 1).coerceAtMost(workflow.steps.size)} of ${workflow.steps.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            items(workflow.steps, key = { it.index }) { step ->
                                val isCurrent = workflow.currentStepIndex == step.index && workflow.latestComparison == null
                                val isDone = step.index in workflow.completedSteps
                                val isSkipped = step.index in workflow.skippedSteps
                                val kindLabel = when (step.kind) {
                                    WorkflowStepKind.AUTO_CHECK -> "HAN Check"
                                    WorkflowStepKind.SETTINGS_INTENT -> "Manual Settings"
                                    WorkflowStepKind.USER_ACTION -> "User Step"
                                    WorkflowStepKind.COMPARE_RESULT -> "Verification"
                                }
                                HanCard(
                                    borderColor = when {
                                        isCurrent -> MaterialTheme.colorScheme.primary
                                        isDone -> HanThemeExtras.semanticColors.success.copy(alpha = 0.5f)
                                        else -> MaterialTheme.colorScheme.outlineVariant
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${step.index + 1}. ${step.title}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                        ) {
                                            Text(
                                                text = when {
                                                    isDone -> "Done"
                                                    isSkipped -> "Skipped"
                                                    else -> kindLabel
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isDone) HanThemeExtras.semanticColors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = step.instruction,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    workflow.stepNotes[step.index]?.let { note ->
                                        Text(
                                            text = "Result: $note",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    if (isCurrent) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = onExecuteCurrentStep,
                                                enabled = !workflow.isRunningCheck && !state.isVerifying,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("p6_step_continue_${step.index}")
                                            ) {
                                                if (step.kind == WorkflowStepKind.SETTINGS_INTENT) {
                                                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                }
                                                Text(
                                                    text = when {
                                                        workflow.isRunningCheck || state.isVerifying -> "Running…"
                                                        step.kind == WorkflowStepKind.AUTO_CHECK -> "Run Check"
                                                        step.kind == WorkflowStepKind.SETTINGS_INTENT -> "Open Settings"
                                                        step.kind == WorkflowStepKind.COMPARE_RESULT -> "Verify & Compare"
                                                        else -> "I Did This"
                                                    },
                                                    maxLines = 1
                                                )
                                            }
                                            if (step.optional) {
                                                OutlinedButton(
                                                    onClick = onSkipCurrentStep,
                                                    modifier = Modifier.testTag("p6_step_skip_${step.index}")
                                                ) {
                                                    Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Skip")
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            workflow.latestComparison?.let { cmp ->
                                item { BeforeAfterComparisonCard(comparison = cmp) }
                            }

                            item {
                                OutlinedButton(
                                    onClick = onCancelWorkflow,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("p6_cancel_workflow_button")
                                ) {
                                    Text(if (workflow.latestComparison != null) "Close Guide" else "Cancel Troubleshooting")
                                }
                            }
                        }
                    }

                    2 -> {
                        // F. Optimization History
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${state.historySessions.size} recorded session(s)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (state.historySessions.isNotEmpty()) {
                                    TextButton(
                                        onClick = { confirmClearHistory = true },
                                        modifier = Modifier.testTag("p6_clear_history_button")
                                    ) {
                                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Clear All")
                                    }
                                }
                            }
                        }

                        if (state.historySessions.isEmpty()) {
                            item {
                                HanCard {
                                    Text(
                                        text = "No optimization history yet",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Completed, cancelled, and verified troubleshooting workflows appear here locally.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            items(state.historySessions, key = { it.id }) { session ->
                                val linkedComp = state.historyComparisons.firstOrNull { it.sessionId == session.id }
                                HanCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = session.problemTitle,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${TroubleshootingWorkflowType.fromKey(session.workflowType).title} • ${formatTimestamp(session.startedAt)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteHistorySession(session.id) },
                                            modifier = Modifier.testTag("p6_delete_session_${session.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Delete,
                                                contentDescription = "Delete session",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow
                                        ) {
                                            Text(
                                                text = session.status,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        session.resultClassification?.let { cls ->
                                            OutcomePill(outcome = OptimizationOutcome.fromKey(cls))
                                        }
                                    }

                                    session.baselineSnapshotSummary?.let { base ->
                                        Text(
                                            text = "Before: $base",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    session.afterSnapshotSummary?.let { after ->
                                        Text(
                                            text = "After: $after",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    linkedComp?.summaryText?.let { sum ->
                                        Text(
                                            text = sum,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (session.status == "IN_PROGRESS") {
                                        OutlinedButton(
                                            onClick = { onResumeSession(session) },
                                            modifier = Modifier.testTag("p6_hist_resume_${session.id}")
                                        ) {
                                            Text("Resume Workflow")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item { HanCompanyFooter() }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("Clear optimization history?") },
            text = { Text("This deletes all saved troubleshooting sessions, action logs, and comparison records.") },
            confirmButton = {
                Button(
                    onClick = {
                        onClearHistory()
                        confirmClearHistory = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("p6_confirm_clear_history")
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) { Text("Cancel") }
            }
        )
    }
}
