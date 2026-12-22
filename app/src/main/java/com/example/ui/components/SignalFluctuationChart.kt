package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.data.telemetry.LiveMeasurementPoint
import com.example.data.telemetry.LivePointSource
import com.example.data.telemetry.SignalFluctuationAnalytics
import com.example.data.telemetry.SignalFluctuationSeries
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import java.util.Locale
import kotlin.math.abs

private const val GAP_BREAK_THRESHOLD_MS = 45_000L

/**
 * Interactive Jetpack Compose Canvas visualization plotting real Android Wi-Fi RSSI and
 * Cellular signal fluctuation across a rolling 10-minute timeline.
 *
 * - Maps samples accurately by timestamp across [nowMillis - 10m, nowMillis].
 * - Draws gaps across missing/interrupted observations and red markers for failed attempts
 *   (never converts missing readings to 0).
 * - Supports tap & horizontal drag scrubbing to inspect exact timestamped dBm readings.
 */
@Composable
fun SignalFluctuation10MinChart(
    points: List<LiveMeasurementPoint>,
    nowMillis: Long,
    modifier: Modifier = Modifier,
    lockedSeries: SignalFluctuationSeries? = null
) {
    var selectedSeries by remember(lockedSeries) {
        mutableStateOf(lockedSeries ?: SignalFluctuationSeries.ALL)
    }
    val activeSeries = lockedSeries ?: selectedSeries

    val windowedPoints = remember(points, nowMillis) {
        SignalFluctuationAnalytics.filterLastTenMinutes(points, nowMillis)
    }
    val summary = remember(windowedPoints, activeSeries, nowMillis) {
        SignalFluctuationAnalytics.summarize(windowedPoints, activeSeries, nowMillis)
    }

    var inspectedTimestamp by remember { mutableStateOf<Long?>(null) }
    val inspectedPoint = remember(windowedPoints, inspectedTimestamp) {
        inspectedTimestamp?.let { ts ->
            windowedPoints.minByOrNull { abs(it.timestampMillis - ts) }
        }
    }

    val minDbm = if (activeSeries == SignalFluctuationSeries.WIFI) -100 else -120
    val maxDbm = if (activeSeries == SignalFluctuationSeries.WIFI) -35 else -40
    val yTicks = if (activeSeries == SignalFluctuationSeries.WIFI) {
        listOf(-40, -60, -80, -100)
    } else {
        listOf(-40, -60, -80, -100, -120)
    }

    val wifiColor = MaterialTheme.colorScheme.secondary
    val cellColor = HanThemeExtras.semanticColors.success
    val errorColor = HanThemeExtras.semanticColors.error
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val crosshairColor = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLowest

    val windowEnd = nowMillis
    val windowStart = nowMillis - SignalFluctuationAnalytics.TEN_MINUTES_MILLIS

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("signal_fluctuation_10m_chart"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Optional series filter chips on combined Dashboard view
        if (lockedSeries == null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SignalFluctuationSeries.entries.forEach { series ->
                        FilterChip(
                            selected = activeSeries == series,
                            onClick = {
                                selectedSeries = series
                                inspectedTimestamp = null
                            },
                            label = { Text(series.label) },
                            modifier = Modifier.testTag("signal_chart_series_${series.name.lowercase()}")
                        )
                    }
                }
                Text(
                    text = summary.stabilityLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${summary.sampleCount} observation(s) in last 10m",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = summary.stabilityLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        // Scrubbed point readout banner when user taps/drags across the graph
        inspectedPoint?.let { pt ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("signal_chart_inspected_readout")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val details = buildList {
                        add(formatTimestamp(pt.timestampMillis))
                        if (activeSeries != SignalFluctuationSeries.CELLULAR && pt.wifiRssiDbm != null) {
                            add("Wi-Fi ${pt.wifiRssiDbm} dBm")
                        }
                        if (activeSeries != SignalFluctuationSeries.WIFI && pt.cellularSignalDbm != null) {
                            add("Cell ${pt.cellularSignalDbm} dBm")
                        }
                        if (pt.source == LivePointSource.FAILED_ATTEMPT) {
                            add("Failed attempt")
                        }
                    }.joinToString(" • ")
                    Text(
                        text = details,
                        style = HanMonoStyles.Small,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { inspectedTimestamp = null },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Clear selected signal point",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Plot container with Y-axis dBm labels + Canvas
        val chartSemantics = if (summary.sampleCount > 0) {
            "10-minute signal fluctuation chart showing ${summary.sampleCount} readings, minimum ${summary.minDbm} dBm, maximum ${summary.maxDbm} dBm, latest ${summary.latestDbm} dBm"
        } else {
            "10-minute signal fluctuation chart waiting for live Android radio readings"
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Y-axis dBm scale labels
            Column(
                modifier = Modifier
                    .width(42.dp)
                    .height(156.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                yTicks.forEach { dbm ->
                    Text(
                        text = "$dbm",
                        style = HanMonoStyles.Small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Main Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(156.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Canvas(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                        .semantics { contentDescription = chartSemantics }
                        .pointerInput(windowedPoints, windowStart, windowEnd) {
                            if (windowedPoints.isEmpty()) return@pointerInput

                            fun selectByX(xPos: Float) {
                                val width = size.width.toFloat().coerceAtLeast(1f)
                                val frac = (xPos / width).coerceIn(0f, 1f)
                                val targetTs = windowStart + (frac * SignalFluctuationAnalytics.TEN_MINUTES_MILLIS).toLong()
                                val nearest = windowedPoints.minByOrNull { abs(it.timestampMillis - targetTs) }
                                inspectedTimestamp = nearest?.timestampMillis
                            }

                            detectTapGestures(onTap = { offset -> selectByX(offset.x) })
                        }
                        .pointerInput(windowedPoints, windowStart, windowEnd) {
                            if (windowedPoints.isEmpty()) return@pointerInput
                            detectHorizontalDragGestures { change, _ ->
                                val width = size.width.toFloat().coerceAtLeast(1f)
                                val frac = (change.position.x / width).coerceIn(0f, 1f)
                                val targetTs = windowStart + (frac * SignalFluctuationAnalytics.TEN_MINUTES_MILLIS).toLong()
                                val nearest = windowedPoints.minByOrNull { abs(it.timestampMillis - targetTs) }
                                inspectedTimestamp = nearest?.timestampMillis
                            }
                        }
                ) {
                    val w = size.width
                    val h = size.height
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                    val spanDbm = (maxDbm - minDbm).toFloat().coerceAtLeast(1f)

                    fun yForDbm(dbm: Int): Float {
                        val norm = ((dbm - minDbm) / spanDbm).coerceIn(0f, 1f)
                        return h - (norm * h)
                    }

                    fun xForTime(ts: Long): Float {
                        val frac = ((ts - windowStart).toFloat() / SignalFluctuationAnalytics.TEN_MINUTES_MILLIS.toFloat())
                            .coerceIn(0f, 1f)
                        return frac * w
                    }

                    // Horizontal dBm reference gridlines
                    yTicks.forEach { dbm ->
                        val y = yForDbm(dbm)
                        drawLine(
                            color = gridColor.copy(alpha = 0.65f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.5f,
                            pathEffect = dash
                        )
                    }

                    // Vertical time markers (-10m, -7.5m, -5m, -2.5m, Now)
                    listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                        val x = w * frac
                        drawLine(
                            color = gridColor.copy(alpha = 0.4f),
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 1.5f,
                            pathEffect = dash
                        )
                    }

                    fun drawSignalSeries(
                        selector: (LiveMeasurementPoint) -> Int?,
                        color: Color
                    ) {
                        var strokePath: Path? = null
                        var fillPath: Path? = null
                        var segmentStartX = 0f
                        var lastOffset: Offset? = null
                        var lastTs: Long? = null
                        var segmentPoints = 0
                        var overallLatestOffset: Offset? = null

                        fun flushSegment() {
                            val currentStroke = strokePath
                            val currentFill = fillPath
                            val currentLast = lastOffset
                            if (currentStroke != null) {
                                if (segmentPoints >= 2 && currentFill != null && currentLast != null) {
                                    currentFill.lineTo(currentLast.x, h)
                                    currentFill.lineTo(segmentStartX, h)
                                    currentFill.close()
                                    drawPath(
                                        path = currentFill,
                                        brush = Brush.verticalGradient(
                                            colors = listOf(color.copy(alpha = 0.22f), Color.Transparent),
                                            startY = 0f,
                                            endY = h
                                        )
                                    )
                                    drawPath(
                                        path = currentStroke,
                                        color = color,
                                        style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                } else if (currentLast != null) {
                                    drawCircle(color = color, radius = 5.5f, center = currentLast)
                                }
                            }
                            strokePath = null
                            fillPath = null
                            lastOffset = null
                            lastTs = null
                            segmentPoints = 0
                        }

                        windowedPoints.forEach { pt ->
                            val value = if (pt.source == LivePointSource.FAILED_ATTEMPT) null else selector(pt)
                            if (value == null) {
                                flushSegment()
                                return@forEach
                            }
                            val prevTs = lastTs
                            if (prevTs != null && (pt.timestampMillis - prevTs) > GAP_BREAK_THRESHOLD_MS) {
                                flushSegment()
                            }
                            val offset = Offset(xForTime(pt.timestampMillis), yForDbm(value))
                            val currentStroke = strokePath
                            val currentFill = fillPath
                            if (currentStroke == null || currentFill == null) {
                                segmentStartX = offset.x
                                strokePath = Path().apply { moveTo(offset.x, offset.y) }
                                fillPath = Path().apply { moveTo(offset.x, offset.y) }
                            } else {
                                currentStroke.lineTo(offset.x, offset.y)
                                currentFill.lineTo(offset.x, offset.y)
                            }
                            lastOffset = offset
                            lastTs = pt.timestampMillis
                            segmentPoints++
                            overallLatestOffset = offset
                        }
                        flushSegment()

                        // Highlight latest live observation dot with soft ring halo
                        overallLatestOffset?.let { latest ->
                            drawCircle(color = color.copy(alpha = 0.24f), radius = 11f, center = latest)
                            drawCircle(color = color, radius = 5.5f, center = latest)
                            drawCircle(color = surfaceColor, radius = 2.2f, center = latest)
                        }
                    }

                    if (activeSeries == SignalFluctuationSeries.ALL || activeSeries == SignalFluctuationSeries.WIFI) {
                        drawSignalSeries({ it.wifiRssiDbm }, wifiColor)
                    }
                    if (activeSeries == SignalFluctuationSeries.ALL || activeSeries == SignalFluctuationSeries.CELLULAR) {
                        drawSignalSeries({ it.cellularSignalDbm }, cellColor)
                    }

                    // Failed attempt markers (explicit red X, never 0)
                    windowedPoints.forEach { pt ->
                        if (pt.source == LivePointSource.FAILED_ATTEMPT) {
                            val cx = xForTime(pt.timestampMillis)
                            val cy = 12f
                            val r = 6f
                            drawLine(errorColor, Offset(cx - r, cy - r), Offset(cx + r, cy + r), strokeWidth = 3f, cap = StrokeCap.Round)
                            drawLine(errorColor, Offset(cx + r, cy - r), Offset(cx - r, cy + r), strokeWidth = 3f, cap = StrokeCap.Round)
                        }
                    }

                    // Active scrub crosshair & highlighted ring
                    inspectedPoint?.let { pt ->
                        val cx = xForTime(pt.timestampMillis)
                        drawLine(
                            color = crosshairColor.copy(alpha = 0.7f),
                            start = Offset(cx, 0f),
                            end = Offset(cx, h),
                            strokeWidth = 2.5f
                        )
                        if (activeSeries != SignalFluctuationSeries.CELLULAR) {
                            pt.wifiRssiDbm?.let { dbm ->
                                val y = yForDbm(dbm)
                                drawCircle(color = surfaceColor, radius = 8f, center = Offset(cx, y))
                                drawCircle(color = wifiColor, radius = 6f, center = Offset(cx, y))
                            }
                        }
                        if (activeSeries != SignalFluctuationSeries.WIFI) {
                            pt.cellularSignalDbm?.let { dbm ->
                                val y = yForDbm(dbm)
                                drawCircle(color = surfaceColor, radius = 8f, center = Offset(cx, y))
                                drawCircle(color = cellColor, radius = 6f, center = Offset(cx, y))
                            }
                        }
                    }
                }

                // Honest empty overlay when no readings are in the 10-minute window yet
                if (summary.sampleCount == 0) {
                    Box(
                        modifier = Modifier.matchParentSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Waiting for live radio readings in the last 10 minutes…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }
        }

        // X-axis time labels aligned under the plot area
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 48.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "-10 min",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "-5 min",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Now (dBm)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 10-minute Min / Avg / Max / Fluctuation Swing summary tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FluctuationStatPill(
                label = "Min",
                value = summary.minDbm?.let { "$it dBm" } ?: "—",
                modifier = Modifier.weight(1f)
            )
            FluctuationStatPill(
                label = "Avg",
                value = summary.avgDbm?.let { "${String.format(Locale.US, "%.0f", it)} dBm" } ?: "—",
                modifier = Modifier.weight(1f)
            )
            FluctuationStatPill(
                label = "Max",
                value = summary.maxDbm?.let { "$it dBm" } ?: "—",
                modifier = Modifier.weight(1f)
            )
            FluctuationStatPill(
                label = "Swing",
                value = summary.fluctuationSwingDb?.let { "±$it dB" } ?: "—",
                modifier = Modifier.weight(1f)
            )
        }

        // Subtle helper caption + legend
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (summary.sampleCount == 1) {
                    "1 sample captured — curve connects as readings arrive"
                } else {
                    "Tap or drag chart to inspect exact timestamped dBm"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (activeSeries != SignalFluctuationSeries.CELLULAR) {
                    SmallLegendDot("Wi-Fi", wifiColor)
                }
                if (activeSeries != SignalFluctuationSeries.WIFI) {
                    SmallLegendDot("Cell", cellColor)
                }
            }
        }
    }
}

@Composable
private fun FluctuationStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = HanMonoStyles.Small,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SmallLegendDot(
    label: String,
    color: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
