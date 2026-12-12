package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SpeedUnit
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SpeedTestPhase
import com.example.data.telemetry.SpeedTestUiState
import com.example.data.telemetry.ThroughputPoint
import com.example.ui.components.HanCard
import com.example.ui.components.HanMetricTile
import com.example.ui.components.LiveThroughputChart
import com.example.ui.components.formatSpeedValue
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import java.util.Locale

@Composable
fun SpeedTestScreen(
    snapshot: NetworkSnapshot,
    speedTestState: SpeedTestUiState,
    throughputHistory: List<ThroughputPoint>,
    speedUnit: SpeedUnit,
    onStartTest: () -> Unit,
    onCancelTest: () -> Unit,
    onSavePlace: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isTesting = speedTestState.phase.isActive

    val gaugeValue = when (speedTestState.phase) {
        SpeedTestPhase.DOWNLOAD, SpeedTestPhase.UPLOAD -> speedTestState.currentLiveMbps
        SpeedTestPhase.COMPLETED -> speedTestState.downloadMbps ?: 0.0
        else -> speedTestState.downloadMbps ?: 0.0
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
            item {
                HanCard(modifier = Modifier.testTag("speed_test_gauge_card")) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${snapshot.primaryNetworkName} (${snapshot.activeTransport})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        speedTestState.userError?.let { err ->
                            var showTechDetails by remember(err) { mutableStateOf(false) }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("speed_test_error_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = err.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = err.explanation,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Next step: ${err.nextAction}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (!err.technicalDetails.isNullOrBlank()) {
                                        TextButton(
                                            onClick = { showTechDetails = !showTechDetails },
                                            contentPadding = PaddingValues(0.dp),
                                            modifier = Modifier.testTag("toggle_technical_details_button")
                                        ) {
                                            Text(
                                                text = if (showTechDetails) "Hide technical details" else "Technical details",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                            Icon(
                                                imageVector = if (showTechDetails) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        AnimatedVisibility(visible = showTechDetails) {
                                            Text(
                                                text = err.technicalDetails,
                                                style = HanMonoStyles.Small,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        } ?: Text(
                            text = speedTestState.errorMessage
                                ?: speedTestState.statusMessage
                                ?: "Real HTTPS throughput & application-level latency test",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (speedTestState.errorMessage != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        speedTestState.endpointLabel?.let { ep ->
                            Text(
                                text = "Endpoint: $ep",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        PrecisionSpeedGauge(
                            valueMbps = gaugeValue,
                            speedUnit = speedUnit,
                            progress = speedTestState.progress,
                            phaseLabel = speedTestState.phase.label
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isTesting) {
                                OutlinedButton(
                                    onClick = onCancelTest,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("speed_screen_cancel_button")
                                ) {
                                    Icon(Icons.Filled.Cancel, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cancel", color = MaterialTheme.colorScheme.error)
                                }
                            } else {
                                Button(
                                    onClick = onStartTest,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("speed_screen_start_button")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        if (speedTestState.phase == SpeedTestPhase.ERROR) "Retry Test"
                                        else stringResource(R.string.action_start_speed_test)
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = onSavePlace,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("speed_screen_save_place_button")
                            ) {
                                Icon(Icons.Filled.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_save_place))
                            }
                        }
                    }
                }
            }

            item {
                HanCard {
                    Text(
                        text = "Measured Results",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HanMetricTile(modifier = Modifier.weight(1f)) {
                            Text("Download", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = speedTestState.downloadMbps?.let { "${formatSpeedValue(it, speedUnit)} ${speedUnit.label}" }
                                    ?: if (speedTestState.phase == SpeedTestPhase.COMPLETED) "Unavailable" else "Not measured",
                                style = HanMonoStyles.Medium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        HanMetricTile(modifier = Modifier.weight(1f)) {
                            Text("Upload", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = speedTestState.uploadMbps?.let { "${formatSpeedValue(it, speedUnit)} ${speedUnit.label}" }
                                    ?: if (speedTestState.phase == SpeedTestPhase.COMPLETED) "Unavailable" else "Not measured",
                                style = HanMonoStyles.Medium,
                                color = HanThemeExtras.semanticColors.success
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HanMetricTile(modifier = Modifier.weight(1f)) {
                            Text("Median Ping", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = speedTestState.pingMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "Not measured",
                                style = HanMonoStyles.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        HanMetricTile(modifier = Modifier.weight(1f)) {
                            Text("Jitter / Loss", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = if (speedTestState.jitterMs != null || speedTestState.packetLossPercent != null) {
                                    "${speedTestState.jitterMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "—"} • ${speedTestState.packetLossPercent?.let { "${String.format(Locale.US, "%.0f", it)}%" } ?: "—"}"
                                } else "Not measured",
                                style = HanMonoStyles.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Text(
                        text = "Methodology: 1 warm-up probe excluded + 6 timed probes (median latency). Jitter is the mean absolute difference between consecutive successful probes. Saved place names and history are never sent to the speed-test endpoint.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                HanCard {
                    Text(
                        text = "Throughput Curve",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LiveThroughputChart(points = throughputHistory)
                }
            }
        }
    }
}

@Composable
private fun PrecisionSpeedGauge(
    valueMbps: Double,
    speedUnit: SpeedUnit,
    progress: Float,
    phaseLabel: String
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val activeColor = MaterialTheme.colorScheme.secondary
    val gaugeSweep = (valueMbps / 200.0).toFloat().coerceIn(progress * 0.2f, 1f)

    Box(
        modifier = Modifier
            .size(210.dp)
            .padding(8.dp)
            .semantics { contentDescription = "Speed gauge ${formatSpeedValue(valueMbps, speedUnit)} ${speedUnit.label}, $phaseLabel" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 18f, cap = StrokeCap.Round)
            val arcSize = Size(size.width - 24f, size.height - 24f)
            val topLeft = Offset(12f, 12f)
            drawArc(
                color = trackColor,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = stroke
            )
            drawArc(
                color = activeColor,
                startAngle = 140f,
                sweepAngle = 260f * gaugeSweep.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = stroke
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = formatSpeedValue(valueMbps, speedUnit),
                style = HanMonoStyles.Display,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = speedUnit.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = phaseLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}
