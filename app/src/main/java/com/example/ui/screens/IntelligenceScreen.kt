package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.intelligence.ComparisonMode
import com.example.intelligence.IntelligenceSettings
import com.example.intelligence.IntelligenceUiState
import com.example.intelligence.TrendMetric
import com.example.intelligence.TrendPeriod
import com.example.ui.components.AnomaliesCard
import com.example.ui.components.DetectedPatternsCard
import com.example.ui.components.ExpandableInfoCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.IntelligenceSettingsSheet
import com.example.ui.components.NetworkComparisonsCard
import com.example.ui.components.PerformanceTrendsCard
import com.example.ui.components.PredictionsCard
import com.example.ui.components.QualityOverviewCard
import com.example.ui.components.RecommendationsCard

@Composable
fun IntelligenceScreen(
    state: IntelligenceUiState,
    onRefreshAnalysis: (Boolean) -> Unit,
    onUpdateSettings: (IntelligenceSettings) -> Unit,
    onSelectTrendPeriod: (TrendPeriod) -> Unit,
    onSelectTrendMetric: (TrendMetric) -> Unit,
    onSelectComparisonMode: (ComparisonMode) -> Unit,
    onDismissInsight: (Long) -> Unit,
    onDismissAnomaly: (Long) -> Unit,
    onDismissRecommendation: (Long) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSettingsSheet by remember { mutableStateOf(false) }

    // Analyze stored records lazily on screen entry rather than heavy continuous background polling
    LaunchedEffect(Unit) {
        onRefreshAnalysis(false)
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
            // Quick Controls: Analysis Window + Intelligence Settings
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 7, 30).forEach { days ->
                            FilterChip(
                                selected = state.settings.analysisPeriodDays == days,
                                onClick = { onUpdateSettings(state.settings.copy(analysisPeriodDays = days)) },
                                label = { Text("${days}d") },
                                modifier = Modifier.testTag("intel_window_${days}d")
                            )
                        }
                    }
                    AssistChip(
                        onClick = { showSettingsSheet = true },
                        label = { Text("Settings") },
                        leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = "Intelligence settings") },
                        modifier = Modifier.testTag("intel_settings_button")
                    )
                }
            }

            // A. Overall Network Quality
            item {
                QualityOverviewCard(
                    report = state.qualityReport,
                    isAnalyzing = state.isAnalyzing,
                    lastAnalyzedMillis = state.lastAnalyzedMillis,
                    onReanalyze = { onRefreshAnalysis(true) }
                )
            }

            // B. Performance Trends
            item {
                ExpandableInfoCard(
                    title = "Performance Trends",
                    valueText = state.selectedTrendPeriod.label,
                    headerTestTag = "intel_expand_trends"
                ) {
                    PerformanceTrendsCard(
                        trendResult = state.trendResult,
                        selectedPeriod = state.selectedTrendPeriod,
                        selectedMetric = state.selectedTrendMetric,
                        onSelectPeriod = onSelectTrendPeriod,
                        onSelectMetric = onSelectTrendMetric
                    )
                }
            }

            // C. Detected Patterns
            item {
                ExpandableInfoCard(
                    title = "Detected Patterns",
                    valueText = "${state.persistedInsights.size}",
                    headerTestTag = "intel_expand_patterns"
                ) {
                    DetectedPatternsCard(
                        insights = state.persistedInsights,
                        onDismiss = onDismissInsight
                    )
                }
            }

            // D. Anomalies
            item {
                ExpandableInfoCard(
                    title = "Anomalies",
                    valueText = "${state.persistedAnomalies.size}",
                    headerTestTag = "intel_expand_anomalies"
                ) {
                    AnomaliesCard(
                        anomalies = state.persistedAnomalies,
                        enabled = state.settings.anomalyDetectionEnabled,
                        onDismiss = onDismissAnomaly
                    )
                }
            }

            // E. Predictions
            item {
                ExpandableInfoCard(
                    title = "Predictions",
                    valueText = if (state.settings.predictionsEnabled) "On" else "Off",
                    headerTestTag = "intel_expand_predictions"
                ) {
                    PredictionsCard(
                        predictionReport = state.predictionReport,
                        enabled = state.settings.predictionsEnabled
                    )
                }
            }

            // F. Smart Recommendations
            item {
                ExpandableInfoCard(
                    title = "Recommendations",
                    valueText = "${state.persistedRecommendations.size}",
                    headerTestTag = "intel_expand_recommendations"
                ) {
                    RecommendationsCard(
                        recommendations = state.persistedRecommendations,
                        enabled = state.settings.recommendationsEnabled,
                        onDismiss = onDismissRecommendation
                    )
                }
            }

            // G. Network Comparisons
            item {
                ExpandableInfoCard(
                    title = "Network Comparisons",
                    valueText = state.selectedComparisonMode.label,
                    headerTestTag = "intel_expand_comparisons"
                ) {
                    NetworkComparisonsCard(
                        comparison = state.comparisonResult,
                        selectedMode = state.selectedComparisonMode,
                        onSelectMode = onSelectComparisonMode
                    )
                }
            }

            item { HanCompanyFooter() }
        }
    }

    if (showSettingsSheet) {
        IntelligenceSettingsSheet(
            settings = state.settings,
            onUpdateSettings = onUpdateSettings,
            onClearHistory = onClearHistory,
            onDismiss = { showSettingsSheet = false }
        )
    }
}
