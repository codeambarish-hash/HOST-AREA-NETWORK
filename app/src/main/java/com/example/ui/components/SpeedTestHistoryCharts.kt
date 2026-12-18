package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.SpeedUnit
import com.example.data.local.room.SpeedTestEntity
import com.example.data.telemetry.SpeedTestAnalytics
import com.example.data.telemetry.SpeedTestChartPoint
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

enum class SpeedChartMetric(val label: String) {
    BOTH("DL + UL"),
    DOWNLOAD("Download"),
    UPLOAD("Upload"),
    PING("Ping"),
    JITTER("Jitter")
}

@Composable
fun SpeedTestPerformanceAnalyticsCard(
    speedTests: List<SpeedTestEntity>,
    speedUnit: SpeedUnit,
    modifier: Modifier = Modifier
) {
    val stats = remember(speedTests) { SpeedTestAnalytics.analyze(speedTests) }
    var selectedMetric by remember { mutableStateOf(SpeedChartMetric.BOTH) }
    var selectedIndex by remember(stats.points.size) { mutableStateOf<Int?>(null) }
    val inspectedPoint = selectedIndex?.let { idx -> stats.points.getOrNull(idx) }

    val dlColor = MaterialTheme.colorScheme.secondary
    val ulColor = HanThemeExtras.semanticColors.success
    val pingColor = HanThemeExtras.semanticColors.warning
    val jitterColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val crosshairColor = MaterialTheme.colorScheme.onSurfaceVariant

    HanCard(modifier = modifier.testTag("speed_test_analytics_card")) {
        // Header + Trend Badge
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
                    imageVector = Icons.AutoMirrored.Filled.ShowChart,
                    contentDescription = null,
                    tint = dlColor,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Performance Over Time",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${stats.completedRuns} completed • ${stats.failedRuns} failed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            stats.downloadTrendDeltaPercent?.let { delta ->
                val positive = delta >= 0.0
                val tint = if (positive) ulColor else MaterialTheme.colorScheme.error
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = tint.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (positive) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = String.format(Locale.US, "%+.0f%%", delta),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = tint
                        )
                    }
                }
            }
        }

        // KPI Statistics Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HanMetricTile(modifier = Modifier.weight(1f)) {
                Text("Peak DL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = stats.maxDownloadMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—",
                    style = HanMonoStyles.Small,
                    color = dlColor
                )
            }
            HanMetricTile(modifier = Modifier.weight(1f)) {
                Text("Avg DL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = stats.avgDownloadMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—",
                    style = HanMonoStyles.Small,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            HanMetricTile(modifier = Modifier.weight(1f)) {
                Text("Best Ping", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = stats.bestPingMs?.let { "${String.format(Locale.US, "%.0f", it)} ms" } ?: "—",
                    style = HanMonoStyles.Small,
                    color = pingColor
                )
            }
        }

        if (!stats.hasAnySpeedData) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "No completed speed test data yet",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Run a speed test from the Dashboard or home screen widget to plot download, upload, ping, and jitter trends.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // Metric Selector Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpeedChartMetric.entries.forEach { metric ->
                    FilterChip(
                        selected = selectedMetric == metric,
                        onClick = {
                            selectedMetric = metric
                            selectedIndex = null
                        },
                        label = { Text(metric.label) },
                        modifier = Modifier.testTag("speed_chart_metric_${metric.name.lowercase()}")
                    )
                }
            }

            // Legend Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (selectedMetric) {
                    SpeedChartMetric.BOTH -> {
                        ChartLegendDot("Download (${speedUnit.label})", dlColor)
                        ChartLegendDot("Upload (${speedUnit.label})", ulColor)
                    }
                    SpeedChartMetric.DOWNLOAD -> {
                        ChartLegendDot("Download (${speedUnit.label})", dlColor)
                        stats.avgDownloadMbps?.let {
                            Text("Avg ${formatSpeedWithUnit(it, speedUnit)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    SpeedChartMetric.UPLOAD -> {
                        ChartLegendDot("Upload (${speedUnit.label})", ulColor)
                        stats.avgUploadMbps?.let {
                            Text("Avg ${formatSpeedWithUnit(it, speedUnit)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    SpeedChartMetric.PING -> {
                        ChartLegendDot("Ping (ms)", pingColor)
                        stats.avgPingMs?.let {
                            Text("Avg ${String.format(Locale.US, "%.1f ms", it)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    SpeedChartMetric.JITTER -> {
                        ChartLegendDot("Jitter (ms)", jitterColor)
                        stats.avgJitterMs?.let {
                            Text("Avg ${String.format(Locale.US, "%.1f ms", it)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            val unitScale = when (selectedMetric) {
                SpeedChartMetric.PING, SpeedChartMetric.JITTER -> 1.0
                else -> if (speedUnit == SpeedUnit.MBS) 1.0 / 8.0 else 1.0
            }
            val primaryValues = stats.points.map { pt ->
                when (selectedMetric) {
                    SpeedChartMetric.BOTH, SpeedChartMetric.DOWNLOAD -> pt.downloadMbps?.let { it * unitScale }
                    SpeedChartMetric.UPLOAD -> pt.uploadMbps?.let { it * unitScale }
                    SpeedChartMetric.PING -> pt.pingMs
                    SpeedChartMetric.JITTER -> pt.jitterMs
                }
            }
            val secondaryValues = if (selectedMetric == SpeedChartMetric.BOTH) {
                stats.points.map { pt -> pt.uploadMbps?.let { it * unitScale } }
            } else {
                emptyList()
            }

            val allNonNull = (primaryValues + secondaryValues).filterNotNull()
            val maxVal = computeNiceCeiling(allNonNull.maxOrNull() ?: 10.0)
            val avgBaseline = primaryValues.filterNotNull().takeIf { it.size >= 2 }?.average()
            val unitSuffix = when (selectedMetric) {
                SpeedChartMetric.PING, SpeedChartMetric.JITTER -> "ms"
                else -> speedUnit.label
            }
            val primaryLineColor = when (selectedMetric) {
                SpeedChartMetric.UPLOAD -> ulColor
                SpeedChartMetric.PING -> pingColor
                SpeedChartMetric.JITTER -> jitterColor
                else -> dlColor
            }

            // Interactive Compose Canvas Line + Area Chart
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = surfaceBg,
                border = BorderStroke(1.dp, gridColor.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        // Left Y-axis labels
                        Column(
                            modifier = Modifier
                                .height(180.dp)
                                .width(42.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.End
                        ) {
                            listOf(maxVal, maxVal * 0.66, maxVal * 0.33, 0.0).forEach { tick ->
                                Text(
                                    text = formatAxisTick(tick),
                                    style = HanMonoStyles.Small.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                            }
                        }

                        // Canvas Plot Area
                        Canvas(
                            modifier = Modifier
                                .weight(1f)
                                .height(180.dp)
                                .testTag("speed_test_history_canvas")
                                .pointerInput(stats.points.size) {
                                    detectTapGestures { offset ->
                                        if (stats.points.isNotEmpty()) {
                                            selectedIndex = mapXToIndex(offset.x, size.width.toFloat(), stats.points.size)
                                        }
                                    }
                                }
                                .pointerInput(stats.points.size) {
                                    detectHorizontalDragGestures { change, _ ->
                                        change.consume()
                                        if (stats.points.isNotEmpty()) {
                                            selectedIndex = mapXToIndex(change.position.x, size.width.toFloat(), stats.points.size)
                                        }
                                    }
                                }
                        ) {
                            val w = size.width
                            val h = size.height
                            val padTop = 10f
                            val padBottom = 10f
                            val padHoriz = 12f
                            val plotW = (w - padHoriz * 2f).coerceAtLeast(1f)
                            val plotH = (h - padTop - padBottom).coerceAtLeast(1f)

                            // Dashed horizontal grid lines
                            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                            for (step in 0..3) {
                                val y = padTop + plotH * (step / 3f)
                                drawLine(
                                    color = gridColor.copy(alpha = 0.55f),
                                    start = Offset(0f, y),
                                    end = Offset(w, y),
                                    strokeWidth = 1.5f,
                                    pathEffect = if (step == 3) null else dashEffect
                                )
                            }

                            fun xAt(index: Int): Float = if (stats.points.size <= 1) {
                                w / 2f
                            } else {
                                padHoriz + (index.toFloat() / (stats.points.size - 1).toFloat()) * plotW
                            }

                            fun yAt(value: Double): Float {
                                val frac = (value / maxVal).toFloat().coerceIn(0f, 1f)
                                return padTop + plotH * (1f - frac)
                            }

                            // Average baseline line
                            if (avgBaseline != null) {
                                val avgY = yAt(avgBaseline)
                                drawLine(
                                    color = primaryLineColor.copy(alpha = 0.45f),
                                    start = Offset(0f, avgY),
                                    end = Offset(w, avgY),
                                    strokeWidth = 2f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                                )
                            }

                            // Draw secondary series first (Upload when BOTH selected)
                            if (secondaryValues.isNotEmpty()) {
                                drawSmoothSeries(
                                    values = secondaryValues,
                                    color = ulColor,
                                    xAt = ::xAt,
                                    yAt = ::yAt,
                                    bottomY = padTop + plotH,
                                    fillAlpha = 0.14f,
                                    selectedIndex = selectedIndex
                                )
                            }

                            // Draw primary series
                            drawSmoothSeries(
                                values = primaryValues,
                                color = primaryLineColor,
                                xAt = ::xAt,
                                yAt = ::yAt,
                                bottomY = padTop + plotH,
                                fillAlpha = 0.22f,
                                selectedIndex = selectedIndex
                            )

                            // Interactive crosshair line
                            selectedIndex?.let { selIdx ->
                                val cx = xAt(selIdx)
                                drawLine(
                                    color = crosshairColor.copy(alpha = 0.7f),
                                    start = Offset(cx, padTop),
                                    end = Offset(cx, padTop + plotH),
                                    strokeWidth = 2f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                                )
                            }
                        }
                    }

                    // Bottom X-axis labels
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 42.dp, top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val first = stats.points.firstOrNull()
                        val mid = stats.points.getOrNull(stats.points.size / 2)
                        val last = stats.points.lastOrNull()
                        Text(
                            text = first?.let { formatShortRunTime(it.timestampMillis) } ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (stats.points.size >= 3 && mid != null) {
                            Text(
                                text = formatShortRunTime(mid.timestampMillis),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = last?.let { "${formatShortRunTime(it.timestampMillis)} ($unitSuffix)" } ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Inspected Run Detail Strip
            inspectedPoint?.let { pt ->
                InspectedRunBanner(
                    point = pt,
                    speedUnit = speedUnit,
                    onClose = { selectedIndex = null }
                )
            } ?: run {
                Text(
                    text = "Tap or drag across the chart to inspect any recorded speed test.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Wi-Fi vs Mobile Data Comparison Bar Chart
            if (stats.wifiTestCount > 0 || stats.mobileTestCount > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "Network Type Averages",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val maxBar = maxOf(
                    stats.wifiAvgDownloadMbps ?: 0.0,
                    stats.wifiAvgUploadMbps ?: 0.0,
                    stats.mobileAvgDownloadMbps ?: 0.0,
                    stats.mobileAvgUploadMbps ?: 0.0,
                    1.0
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (stats.wifiTestCount > 0) {
                        TransportComparisonBarRow(
                            label = "Wi-Fi (${stats.wifiTestCount})",
                            dlMbps = stats.wifiAvgDownloadMbps,
                            ulMbps = stats.wifiAvgUploadMbps,
                            maxMbps = maxBar,
                            speedUnit = speedUnit,
                            dlColor = dlColor,
                            ulColor = ulColor
                        )
                    }
                    if (stats.mobileTestCount > 0) {
                        TransportComparisonBarRow(
                            label = "Mobile (${stats.mobileTestCount})",
                            dlMbps = stats.mobileAvgDownloadMbps,
                            ulMbps = stats.mobileAvgUploadMbps,
                            maxMbps = maxBar,
                            speedUnit = speedUnit,
                            dlColor = dlColor,
                            ulColor = ulColor
                        )
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSmoothSeries(
    values: List<Double?>,
    color: Color,
    xAt: (Int) -> Float,
    yAt: (Double) -> Float,
    bottomY: Float,
    fillAlpha: Float,
    selectedIndex: Int?
) {
    val segments = mutableListOf<MutableList<Pair<Int, Offset>>>()
    var currentSeg = mutableListOf<Pair<Int, Offset>>()
    values.forEachIndexed { idx, value ->
        if (value != null) {
            currentSeg.add(idx to Offset(xAt(idx), yAt(value)))
        } else if (currentSeg.isNotEmpty()) {
            segments.add(currentSeg)
            currentSeg = mutableListOf()
        }
    }
    if (currentSeg.isNotEmpty()) segments.add(currentSeg)

    segments.forEach { seg ->
        if (seg.size >= 2) {
            val linePath = Path().apply {
                moveTo(seg.first().second.x, seg.first().second.y)
                for (i in 1 until seg.size) {
                    val prev = seg[i - 1].second
                    val curr = seg[i].second
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(seg.last().second.x, bottomY)
                lineTo(seg.first().second.x, bottomY)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(color.copy(alpha = fillAlpha), color.copy(alpha = 0.0f)),
                    startY = 0f,
                    endY = bottomY
                )
            )
            drawPath(
                path = linePath,
                color = color,
                style = Stroke(width = 4.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        seg.forEach { (idx, pt) ->
            val isSelected = selectedIndex == idx
            if (isSelected) {
                drawCircle(color = color.copy(alpha = 0.25f), radius = 14f, center = pt)
            }
            drawCircle(color = color, radius = if (isSelected) 7.5f else 5f, center = pt)
            drawCircle(color = Color.White, radius = if (isSelected) 3.2f else 2f, center = pt)
        }
    }
}

@Composable
private fun InspectedRunBanner(
    point: SpeedTestChartPoint,
    speedUnit: SpeedUnit,
    onClose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${point.networkType} • ${formatTimestampFull(point.timestampMillis)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = buildString {
                        append("DL ${point.downloadMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—"}")
                        append("  •  UL ${point.uploadMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—"}")
                        point.pingMs?.let { append("  •  Ping ${String.format(Locale.US, "%.1f ms", it)}") }
                        point.jitterMs?.let { append("  •  Jitter ${String.format(Locale.US, "%.1f ms", it)}") }
                    },
                    style = HanMonoStyles.Small,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Clear selection", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun TransportComparisonBarRow(
    label: String,
    dlMbps: Double?,
    ulMbps: Double?,
    maxMbps: Double,
    speedUnit: SpeedUnit,
    dlColor: Color,
    ulColor: Color
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = "↓ ${dlMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—"}   ↑ ${ulMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—"}",
                style = HanMonoStyles.Small,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        ) {
            val h = size.height
            val halfH = (h - 4f) / 2f
            val w = size.width
            // DL track & bar
            drawRoundRect(trackColor, Offset(0f, 0f), Size(w, halfH), CornerRadius(6f, 6f))
            if (dlMbps != null && dlMbps > 0.0) {
                val dlW = ((dlMbps / maxMbps).toFloat().coerceIn(0.03f, 1f)) * w
                drawRoundRect(dlColor, Offset(0f, 0f), Size(dlW, halfH), CornerRadius(6f, 6f))
            }
            // UL track & bar
            val ulTop = halfH + 4f
            drawRoundRect(trackColor, Offset(0f, ulTop), Size(w, halfH), CornerRadius(6f, 6f))
            if (ulMbps != null && ulMbps > 0.0) {
                val ulW = ((ulMbps / maxMbps).toFloat().coerceIn(0.03f, 1f)) * w
                drawRoundRect(ulColor, Offset(0f, ulTop), Size(ulW, halfH), CornerRadius(6f, 6f))
            }
        }
    }
}

@Composable
private fun ChartLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun mapXToIndex(x: Float, width: Float, count: Int): Int {
    if (count <= 1) return 0
    val frac = (x / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
    return (frac * (count - 1)).toInt().coerceIn(0, count - 1)
}

private fun computeNiceCeiling(rawMax: Double): Double {
    val safe = rawMax.coerceAtLeast(1.0) * 1.15
    return when {
        safe <= 10.0 -> ceil(safe / 2.0) * 2.0
        safe <= 50.0 -> ceil(safe / 10.0) * 10.0
        safe <= 200.0 -> ceil(safe / 25.0) * 25.0
        safe <= 1000.0 -> ceil(safe / 100.0) * 100.0
        else -> ceil(safe / 250.0) * 250.0
    }
}

private fun formatAxisTick(value: Double): String = when {
    value == 0.0 -> "0"
    value < 10.0 -> String.format(Locale.US, "%.1f", value).trimEnd('0').trimEnd('.')
    else -> String.format(Locale.US, "%.0f", value)
}

private fun formatShortRunTime(millis: Long): String {
    val ageMs = abs(System.currentTimeMillis() - millis)
    val pattern = if (ageMs < 24L * 60L * 60L * 1000L) "HH:mm" else "MMM d"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
}
