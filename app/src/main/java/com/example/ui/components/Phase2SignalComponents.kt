package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.telemetry.SignalQuality
import com.example.data.telemetry.rssiToProgress
import com.example.monitoring.cellular.SimSubscriptionSummary
import com.example.monitoring.common.InsightSeverity
import com.example.monitoring.common.SignalHistoryStats
import com.example.monitoring.common.SignalInsight
import com.example.monitoring.wifi.WifiChannelMapper
import com.example.monitoring.wifi.WifiScanState
import com.example.monitoring.wifi.WifiScanStatus
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import java.util.Locale

/**
 * Consistent radial arc + readout signal meter shared by Wi-Fi and Cellular analyzers.
 * Always displays real measured values or "Unavailable" when missing.
 */
@Composable
fun SignalStrengthMeter(
    dbm: Int?,
    metricLabel: String,
    qualityLabel: String,
    quality: SignalQuality,
    minDbm: Int,
    maxDbm: Int,
    subtitle: String? = null,
    signalLevel: Int? = null,
    modifier: Modifier = Modifier
) {
    val accent = qualityForegroundColor(quality)
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val progress = if (dbm != null) rssiToProgress(dbm, minDbm, maxDbm) else 0f

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .semantics {
                    contentDescription = "$metricLabel meter: ${dbm?.let { "$it dBm" } ?: "Unavailable"}, $qualityLabel"
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(92.dp)) {
                val strokeWidth = 10.dp.toPx()
                val pad = strokeWidth / 2f
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val startAngle = 140f
                val sweepTotal = 260f

                drawArc(
                    color = trackColor,
                    startAngle = startAngle,
                    sweepAngle = sweepTotal,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
                if (dbm != null) {
                    drawArc(
                        color = accent,
                        startAngle = startAngle,
                        sweepAngle = sweepTotal * progress.coerceIn(0.05f, 1f),
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = dbm?.toString() ?: "—",
                    style = HanMonoStyles.Large.copy(fontWeight = FontWeight.Bold),
                    color = if (dbm != null) accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (dbm != null) "dBm" else "N/A",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = metricLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = dbm?.let { "$it dBm" } ?: "Unavailable",
                style = HanMonoStyles.Large,
                color = accent
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPillBadge(label = qualityLabel, quality = quality)
                if (signalLevel != null) {
                    Text(
                        text = "Level $signalLevel/4",
                        style = HanMonoStyles.Small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Deterministic rule-based signal intelligence card (zero AI/LLM).
 */
@Composable
fun SignalIntelligenceCard(
    title: String,
    insights: List<SignalInsight>,
    modifier: Modifier = Modifier
) {
    val semantic = HanThemeExtras.semanticColors
    HanCard(modifier = modifier.testTag("phase2_signal_intelligence_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Lightbulb,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        insights.forEachIndexed { idx, insight ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val dotColor = when (insight.severity) {
                InsightSeverity.GOOD -> semantic.success
                InsightSeverity.WARNING -> semantic.warning
                InsightSeverity.CRITICAL -> semantic.error
                InsightSeverity.INFO -> MaterialTheme.colorScheme.secondary
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = insight.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    insight.recommendation?.let { rec ->
                        Text(
                            text = rec,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Signal history statistics + Canvas chart backed strictly by saved Room signal_measurements
 * samples (or live session observations when passed explicitly).
 */
@Composable
fun SignalStatsAndHistoryCard(
    title: String,
    subtitle: String,
    samples: List<Pair<Long, Int>>,
    stats: SignalHistoryStats,
    lineColor: Color,
    minDbm: Int,
    maxDbm: Int,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    HanCard(modifier = modifier.testTag("phase2_signal_history_card")) {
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
                    imageVector = Icons.Filled.Analytics,
                    contentDescription = null,
                    tint = lineColor,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (stats.hasData) {
                Text(
                    text = "${stats.sampleCount} pts",
                    style = HanMonoStyles.Small,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!stats.hasData) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Collecting aggregated 30s signal snapshots locally. Historical trends appear automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MiniStatTile("Current", stats.currentDbm?.let { "$it" } ?: "—", "dBm", Modifier.weight(1f))
                MiniStatTile("Best", stats.bestDbm?.let { "$it" } ?: "—", "dBm", Modifier.weight(1f))
                MiniStatTile("Weakest", stats.weakestDbm?.let { "$it" } ?: "—", "dBm", Modifier.weight(1f))
                MiniStatTile(
                    "Average",
                    stats.averageDbm?.let { String.format(Locale.US, "%.0f", it) } ?: "—",
                    "dBm",
                    Modifier.weight(1f)
                )
            }
            Text(
                text = "Fluctuation: ${stats.fluctuationRangeDb ?: 0} dB range • σ ${
                    String.format(Locale.US, "%.1f", stats.fluctuationStdDevDb ?: 0.0)
                } dB • Updated ${formatTimestamp(samples.last().first)}",
                style = HanMonoStyles.Small,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .semantics { contentDescription = "$title line chart" }
            ) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                listOf(size.height * 0.2f, size.height * 0.5f, size.height * 0.8f).forEach { y ->
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.5f,
                        pathEffect = dash
                    )
                }

                val pad = 10f
                val plotH = (size.height - pad * 2f).coerceAtLeast(1f)
                val span = (maxDbm - minDbm).coerceAtLeast(1).toFloat()

                fun xAt(i: Int): Float = if (samples.size == 1) size.width / 2f else (i.toFloat() / (samples.size - 1)) * size.width
                fun yFor(dbm: Int): Float = pad + plotH * (1f - ((dbm - minDbm) / span).coerceIn(0f, 1f))

                if (samples.size >= 2) {
                    val line = Path()
                    val fill = Path()
                    samples.forEachIndexed { i, (_, dbm) ->
                        val x = xAt(i)
                        val y = yFor(dbm)
                        if (i == 0) {
                            line.moveTo(x, y)
                            fill.moveTo(x, size.height - pad)
                            fill.lineTo(x, y)
                        } else {
                            line.lineTo(x, y)
                            fill.lineTo(x, y)
                        }
                    }
                    fill.lineTo(xAt(samples.lastIndex), size.height - pad)
                    fill.close()
                    drawPath(
                        path = fill,
                        brush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.22f), Color.Transparent),
                            startY = pad,
                            endY = size.height
                        )
                    )
                    drawPath(
                        path = line,
                        color = lineColor,
                        style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                } else {
                    drawCircle(
                        color = lineColor,
                        radius = 5f,
                        center = Offset(size.width / 2f, yFor(samples.first().second))
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniStatTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = HanMonoStyles.Medium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Color-coded metric card pair/grid used strictly for the active cellular radio technology.
 */
@Composable
fun RadioMetricTileGrid(
    metrics: List<Triple<String, String, SignalQuality>>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        metrics.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { (label, value, quality) ->
                    val fg = if (quality == SignalQuality.UNAVAILABLE) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        qualityForegroundColor(quality)
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = value,
                                style = HanMonoStyles.Medium.copy(fontWeight = FontWeight.SemiBold),
                                color = fg,
                                maxLines = 1
                            )
                            if (quality != SignalQuality.UNAVAILABLE) {
                                Text(
                                    text = quality.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = fg
                                )
                            }
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Optional nearby Wi-Fi scanner control card honoring Android scan throttling and
 * distinguishing confirmed fresh scans from cached results.
 */
@Composable
fun WifiNearbyScanCard(
    scanState: WifiScanState,
    onRequestScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    val badgeQuality = when (scanState.status) {
        WifiScanStatus.FRESH -> SignalQuality.EXCELLENT
        WifiScanStatus.SCANNING, WifiScanStatus.CACHED -> SignalQuality.FAIR
        WifiScanStatus.THROTTLED, WifiScanStatus.PERMISSION_DENIED, WifiScanStatus.LOCATION_OFF -> SignalQuality.WEAK
        WifiScanStatus.UNAVAILABLE -> SignalQuality.POOR
        WifiScanStatus.IDLE -> SignalQuality.UNAVAILABLE
    }

    HanCard(modifier = modifier.testTag("phase2_wifi_scan_card")) {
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
                    imageVector = Icons.Filled.Radar,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Nearby Wi-Fi Scanner",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = scanState.lastScanTimestampMillis?.let {
                            "${if (scanState.isConfirmedFresh) "Fresh" else "Cached"} • ${formatTimestamp(it)}"
                        } ?: "User-initiated • respects Android throttling",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            StatusPillBadge(label = scanState.status.label, quality = badgeQuality)
        }

        scanState.statusDetail?.let { detail ->
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Button(
            onClick = onRequestScan,
            enabled = scanState.status != WifiScanStatus.SCANNING,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("wifi_scan_now_button")
        ) {
            Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (scanState.status == WifiScanStatus.SCANNING) "Scanning…" else "Scan Nearby Networks")
        }

        if (scanState.networks.isNotEmpty()) {
            scanState.networks.take(15).forEachIndexed { idx, ap ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val security = WifiChannelMapper.parseSecurityFromCapabilities(ap.capabilities)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ap.ssid,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${ap.band} • Ch ${ap.channel} (${ap.frequencyMhz} MHz) • $security",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "${ap.rssiDbm} dBm",
                        style = HanMonoStyles.Medium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}

/**
 * Privacy-safe Dual-SIM subscription summary card. Never exposes phone numbers or SIM IDs,
 * and never assumes SIM slot 1 is the active data SIM.
 */
@Composable
fun DualSimSubscriptionsCard(
    subscriptions: List<SimSubscriptionSummary>,
    modifier: Modifier = Modifier
) {
    if (subscriptions.isEmpty()) return
    HanCard(modifier = modifier.testTag("phase2_dual_sim_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.SimCard,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = if (subscriptions.size > 1) "Active SIM Slots (${subscriptions.size})" else "Active SIM",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        subscriptions.forEachIndexed { idx, sub ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SIM ${sub.slotIndex + 1} • ${sub.carrierName}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = sub.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (sub.isDefaultDataSim) {
                    StatusPillBadge(label = "Data SIM", quality = SignalQuality.EXCELLENT)
                }
            }
        }
    }
}
