package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.data.local.MetricStatus
import com.example.data.telemetry.DiagnosticCheckStatus
import com.example.data.telemetry.LiveMeasurementPoint
import com.example.data.telemetry.LivePointSource
import com.example.data.telemetry.SignalQuality
import com.example.data.telemetry.ThroughputPoint
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras

@Composable
fun HanCard(
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
fun HanMetricTile(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content
        )
    }
}

@Composable
fun qualityForegroundColor(quality: SignalQuality): Color {
    val semantic = HanThemeExtras.semanticColors
    return when (quality) {
        SignalQuality.EXCELLENT, SignalQuality.GOOD -> semantic.success
        SignalQuality.FAIR -> semantic.warning
        SignalQuality.WEAK, SignalQuality.POOR -> semantic.error
        SignalQuality.UNAVAILABLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

@Composable
fun signalRatingColor(rating: Int?): Color {
    val semantic = HanThemeExtras.semanticColors
    return when (rating) {
        4, 5 -> semantic.success
        3 -> semantic.warning
        1, 2 -> semantic.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

@Composable
fun StatusPillBadge(
    label: String,
    quality: SignalQuality,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true
) {
    val semantic = HanThemeExtras.semanticColors
    val (bg, fg, icon) = when (quality) {
        SignalQuality.EXCELLENT, SignalQuality.GOOD ->
            Triple(semantic.successContainer, semantic.onSuccessContainer, Icons.Filled.CheckCircle)
        SignalQuality.FAIR ->
            Triple(semantic.warningContainer, semantic.onWarningContainer, Icons.Filled.Warning)
        SignalQuality.WEAK, SignalQuality.POOR ->
            Triple(semantic.errorContainer, semantic.onErrorContainer, Icons.Filled.Error)
        SignalQuality.UNAVAILABLE ->
            Triple(
                MaterialTheme.colorScheme.surfaceContainer,
                MaterialTheme.colorScheme.onSurfaceVariant,
                Icons.Filled.Info
            )
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (showIcon) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg
            )
        }
    }
}

@Composable
fun DiagnosticStatusBadge(
    status: DiagnosticCheckStatus,
    modifier: Modifier = Modifier
) {
    val mappedQuality = when (status) {
        DiagnosticCheckStatus.PASS -> SignalQuality.EXCELLENT
        DiagnosticCheckStatus.WARNING -> SignalQuality.FAIR
        DiagnosticCheckStatus.FAIL -> SignalQuality.POOR
        DiagnosticCheckStatus.UNAVAILABLE -> SignalQuality.UNAVAILABLE
    }
    StatusPillBadge(label = status.label, quality = mappedQuality, modifier = modifier)
}

@Composable
fun MetricStatusChip(
    status: MetricStatus,
    modifier: Modifier = Modifier
) {
    val mappedQuality = when (status) {
        MetricStatus.ACTUAL -> SignalQuality.EXCELLENT
        MetricStatus.ESTIMATED -> SignalQuality.FAIR
        MetricStatus.PERMISSION_DENIED -> SignalQuality.FAIR
        MetricStatus.UNAVAILABLE, MetricStatus.NOT_APPLICABLE, MetricStatus.SAMPLE -> SignalQuality.UNAVAILABLE
    }
    StatusPillBadge(label = status.label, quality = mappedQuality, showIcon = false, modifier = modifier)
}

@Composable
fun SignalProgressBar(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(8.dp)
                .clip(CircleShape)
                .background(color)
        )
    }
}

@Composable
fun LiveThroughputChart(
    points: List<ThroughputPoint>,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val downloadColor = MaterialTheme.colorScheme.secondary
    val uploadColor = HanThemeExtras.semanticColors.success

    if (points.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(112.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Run a speed test to plot live download & upload throughput",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        return
    }

    val maxVal = (points.maxOfOrNull { maxOf(it.downloadMbps, it.uploadMbps) } ?: 10.0)
        .coerceAtLeast(10.0) * 1.15

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(112.dp)
            .semantics { contentDescription = "Live download and upload throughput chart" }
    ) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
        val gridYs = listOf(size.height * 0.2f, size.height * 0.52f, size.height * 0.84f)
        gridYs.forEach { y ->
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 2f,
                pathEffect = dash
            )
        }

        val stepX = size.width / (points.size - 1).coerceAtLeast(1)

        fun buildPath(selector: (ThroughputPoint) -> Double): Path {
            val path = Path()
            points.forEachIndexed { index, pt ->
                val x = index * stepX
                val ratio = (selector(pt) / maxVal).toFloat().coerceIn(0f, 1f)
                val y = size.height - (ratio * (size.height * 0.85f)) - (size.height * 0.08f)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            return path
        }

        drawPath(
            path = buildPath { it.downloadMbps },
            color = downloadColor,
            style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = buildPath { it.uploadMbps },
            color = uploadColor,
            style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun MiniLineHistoryChart(
    values: List<Double>,
    lineColor: Color,
    contentDescriptionText: String,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    if (values.size < 2) return
    val minVal = values.minOrNull() ?: 0.0
    val maxVal = values.maxOrNull() ?: 1.0
    val span = (maxVal - minVal).coerceAtLeast(1.0)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(74.dp)
            .semantics { contentDescription = contentDescriptionText }
    ) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
        drawLine(gridColor, Offset(0f, size.height * 0.25f), Offset(size.width, size.height * 0.25f), 2f, pathEffect = dash)
        drawLine(gridColor, Offset(0f, size.height * 0.75f), Offset(size.width, size.height * 0.75f), 2f, pathEffect = dash)

        val stepX = size.width / (values.size - 1).coerceAtLeast(1)
        val path = Path()
        values.forEachIndexed { idx, v ->
            val x = idx * stepX
            val normalized = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
            val y = size.height - (normalized * size.height * 0.75f) - size.height * 0.12f
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun KeyValueMetricRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    leadingIcon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = HanMonoStyles.Medium,
            color = valueColor
        )
    }
}

/**
 * Spec Section 26.12: Shows independent metric-group last-updated timestamp and a visible
 * Stale indicator when freshness exceeds policy threshold.
 */
@Composable
fun FreshnessBadge(
    lastUpdatedMillis: Long?,
    isStale: Boolean,
    modifier: Modifier = Modifier,
    prefix: String = "Updated"
) {
    val semantic = HanThemeExtras.semanticColors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = if (lastUpdatedMillis != null) "$prefix ${formatTimestamp(lastUpdatedMillis)}" else "Not yet observed",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (isStale && lastUpdatedMillis != null) {
            Surface(
                shape = CircleShape,
                color = semantic.warningContainer
            ) {
                Text(
                    text = "Stale",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.onWarningContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

/**
 * Spec Section 26.10: Passive live signal chart plotting Android Wi-Fi RSSI & Cellular dBm
 * observations over time. Gaps and failed attempts are never converted to 0.
 */
@Composable
fun LiveSignalPointsChart(
    points: List<LiveMeasurementPoint>,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val wifiColor = MaterialTheme.colorScheme.secondary
    val cellColor = HanThemeExtras.semanticColors.success
    val errorColor = HanThemeExtras.semanticColors.error

    val signalPoints = points.filter {
        it.wifiRssiDbm != null || it.cellularSignalDbm != null || it.source == LivePointSource.FAILED_ATTEMPT
    }
    val hasEnoughValues = signalPoints.count { it.wifiRssiDbm != null || it.cellularSignalDbm != null } >= 2

    if (!hasEnoughValues) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Collecting passive Android signal observations…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        return
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(104.dp)
            .semantics { contentDescription = "Live passive Wi-Fi and cellular signal chart" }
    ) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
        listOf(size.height * 0.2f, size.height * 0.52f, size.height * 0.84f).forEach { y ->
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f, pathEffect = dash)
        }

        val stepX = size.width / (signalPoints.size - 1).coerceAtLeast(1)

        fun yForDbm(dbm: Int): Float {
            val normalized = ((dbm - (-125f)) / ((-35f) - (-125f))).coerceIn(0f, 1f)
            return size.height - (normalized * size.height * 0.82f) - size.height * 0.09f
        }

        fun drawSeriesWithGaps(selector: (LiveMeasurementPoint) -> Int?, color: Color) {
            var currentPath: Path? = null
            var lastPointOffset: Offset? = null
            var segmentCount = 0
            signalPoints.forEachIndexed { idx, pt ->
                val value = if (pt.source == LivePointSource.FAILED_ATTEMPT) null else selector(pt)
                if (value == null) {
                    val activePath = currentPath
                    val lastPt = lastPointOffset
                    if (activePath != null) {
                        if (segmentCount >= 2) {
                            drawPath(activePath, color = color, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        } else if (lastPt != null) {
                            drawCircle(color = color, radius = 5f, center = lastPt)
                        }
                    }
                    currentPath = null
                    lastPointOffset = null
                    segmentCount = 0
                } else {
                    val offset = Offset(idx * stepX, yForDbm(value))
                    val activePath = currentPath
                    if (activePath == null) {
                        currentPath = Path().apply { moveTo(offset.x, offset.y) }
                    } else {
                        activePath.lineTo(offset.x, offset.y)
                    }
                    lastPointOffset = offset
                    segmentCount++
                }
            }
            val remainingPath = currentPath
            val remainingPt = lastPointOffset
            if (remainingPath != null) {
                if (segmentCount >= 2) {
                    drawPath(remainingPath, color = color, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else if (remainingPt != null) {
                    drawCircle(color = color, radius = 5f, center = remainingPt)
                }
            }
        }

        drawSeriesWithGaps({ it.wifiRssiDbm }, wifiColor)
        drawSeriesWithGaps({ it.cellularSignalDbm }, cellColor)

        signalPoints.forEachIndexed { idx, pt ->
            if (pt.source == LivePointSource.FAILED_ATTEMPT) {
                val x = idx * stepX
                drawCircle(color = errorColor, radius = 7f, center = Offset(x, size.height * 0.16f))
            }
        }
    }
}

/**
 * Spec Section 26.10: Active speed-test results chart separating actual HTTPS speed results
 * from passive signal observations. Failed attempts render gaps + red error markers, NEVER 0.
 */
@Composable
fun ActiveSpeedPointsChart(
    points: List<LiveMeasurementPoint>,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val downloadColor = MaterialTheme.colorScheme.secondary
    val uploadColor = HanThemeExtras.semanticColors.success
    val errorColor = HanThemeExtras.semanticColors.error

    val speedPoints = points.filter {
        it.source == LivePointSource.ACTIVE_SPEED_TEST ||
            it.source == LivePointSource.FAILED_ATTEMPT ||
            it.downloadMbps != null ||
            it.uploadMbps != null
    }

    if (speedPoints.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No active speed-test points yet. Run a manual speed test or enable scheduled active speed tests in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        return
    }

    val maxMbps = (speedPoints.maxOfOrNull { maxOf(it.downloadMbps ?: 0.0, it.uploadMbps ?: 0.0) } ?: 10.0)
        .coerceAtLeast(10.0) * 1.15

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(104.dp)
            .semantics { contentDescription = "Active speed test download and upload results chart" }
    ) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
        listOf(size.height * 0.2f, size.height * 0.52f, size.height * 0.84f).forEach { y ->
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f, pathEffect = dash)
        }

        val stepX = if (speedPoints.size == 1) size.width / 2f else size.width / (speedPoints.size - 1)

        fun xForIndex(idx: Int): Float = if (speedPoints.size == 1) size.width / 2f else idx * stepX

        fun yForMbps(mbps: Double): Float {
            val ratio = (mbps / maxMbps).toFloat().coerceIn(0f, 1f)
            return size.height - (ratio * size.height * 0.80f) - size.height * 0.10f
        }

        fun drawMetricWithGaps(selector: (LiveMeasurementPoint) -> Double?, color: Color) {
            var path: Path? = null
            var segmentCount = 0
            speedPoints.forEachIndexed { idx, pt ->
                val v = if (pt.source == LivePointSource.FAILED_ATTEMPT) null else selector(pt)
                if (v == null) {
                    val activePath = path
                    if (activePath != null && segmentCount >= 2) {
                        drawPath(activePath, color = color, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    path = null
                    segmentCount = 0
                } else {
                    val ptOffset = Offset(xForIndex(idx), yForMbps(v))
                    drawCircle(color = color, radius = 6f, center = ptOffset)
                    val activePath = path
                    if (activePath == null) {
                        path = Path().apply { moveTo(ptOffset.x, ptOffset.y) }
                    } else {
                        activePath.lineTo(ptOffset.x, ptOffset.y)
                    }
                    segmentCount++
                }
            }
            val remainingPath = path
            if (remainingPath != null && segmentCount >= 2) {
                drawPath(remainingPath, color = color, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }

        drawMetricWithGaps({ it.downloadMbps }, downloadColor)
        drawMetricWithGaps({ it.uploadMbps }, uploadColor)

        // Failed attempts render explicit red X markers, never 0
        speedPoints.forEachIndexed { idx, pt ->
            if (pt.source == LivePointSource.FAILED_ATTEMPT) {
                val cx = xForIndex(idx)
                val cy = size.height * 0.5f
                val r = 8f
                drawLine(errorColor, Offset(cx - r, cy - r), Offset(cx + r, cy + r), strokeWidth = 4f, cap = StrokeCap.Round)
                drawLine(errorColor, Offset(cx + r, cy - r), Offset(cx - r, cy + r), strokeWidth = 4f, cap = StrokeCap.Round)
            }
        }
    }
}

/**
 * Subtle, minimal company footer displayed at the bottom of primary and secondary screens.
 */
@Composable
fun HanCompanyFooter(
    modifier: Modifier = Modifier,
    showDivider: Boolean = true
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (showDivider) {
            androidx.compose.material3.HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(bottom = 10.dp)
            )
        }
        val footerColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
        val footerStyle = MaterialTheme.typography.labelSmall
        Text(text = "HAN", style = footerStyle, color = footerColor)
        Text(text = "Developed by AMBARISH", style = footerStyle, color = footerColor)
        Text(text = "INVICTUS Technology Ltd Pvt", style = footerStyle, color = footerColor)
        Text(text = "Madurai (MDU)", style = footerStyle, color = footerColor)
    }
}

