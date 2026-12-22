package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.intelligence.ComparisonMetricRow
import com.example.intelligence.QualityClassification
import com.example.intelligence.TrendBucketPoint
import com.example.intelligence.TrendMetric
import com.example.ui.theme.HanThemeExtras
import java.util.Locale
import kotlin.math.abs

@Composable
fun QualityScoreGauge(
    score: Int?,
    classification: QualityClassification,
    modifier: Modifier = Modifier
) {
    val semantic = HanThemeExtras.semanticColors
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val accentColor = when (classification) {
        QualityClassification.EXCELLENT -> semantic.success
        QualityClassification.GOOD -> MaterialTheme.colorScheme.secondary
        QualityClassification.FAIR -> semantic.warning
        QualityClassification.POOR, QualityClassification.UNSTABLE -> MaterialTheme.colorScheme.error
        QualityClassification.INSUFFICIENT_DATA -> MaterialTheme.colorScheme.outline
    }

    Box(
        modifier = modifier.size(120.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(120.dp)) {
            val stroke = 11.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (score != null) {
                val sweep = (score.coerceIn(0, 100) / 100f) * 270f
                drawArc(
                    color = accentColor,
                    startAngle = 135f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = score?.toString() ?: "—",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = if (score != null) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (score != null) "/ 100" else "No score",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun TrendSeriesBarChart(
    buckets: List<TrendBucketPoint>,
    metric: TrendMetric,
    modifier: Modifier = Modifier
) {
    val values = buckets.map { b ->
        when (metric) {
            TrendMetric.DOWNLOAD -> b.avgDownloadMbps
            TrendMetric.UPLOAD -> b.avgUploadMbps
            TrendMetric.LATENCY -> b.avgLatencyMs
            TrendMetric.JIT -> b.avgJitterMs
            TrendMetric.WIFI_SIGNAL -> b.avgWifiRssiDbm
            TrendMetric.CELLULAR_SIGNAL -> b.avgCellularDbm
        }
    }

    val measured = values.filterNotNull()
    if (measured.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .height(124.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Outlined.BarChart,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "No ${metric.label.lowercase()} records in this window yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val barColor = when (metric) {
        TrendMetric.DOWNLOAD -> HanThemeExtras.semanticColors.success
        TrendMetric.UPLOAD -> MaterialTheme.colorScheme.secondary
        TrendMetric.LATENCY, TrendMetric.JIT -> HanThemeExtras.semanticColors.warning
        TrendMetric.WIFI_SIGNAL, TrendMetric.CELLULAR_SIGNAL -> MaterialTheme.colorScheme.primary
    }
    val emptySlotColor = MaterialTheme.colorScheme.surfaceContainerHighest

    val isDbm = metric == TrendMetric.WIFI_SIGNAL || metric == TrendMetric.CELLULAR_SIGNAL
    val minVal = if (isDbm) -120.0 else 0.0
    val maxVal = if (isDbm) -35.0 else (measured.maxOrNull() ?: 1.0).coerceAtLeast(1.0) * 1.15

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Avg ${String.format(Locale.US, "%.1f", measured.average())} ${metric.unit}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${measured.size}/${buckets.size} buckets with data",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
        ) {
            val count = values.size.coerceAtLeast(1)
            val gap = (size.width * 0.16f / count).coerceAtLeast(2.dp.toPx())
            val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(3.dp.toPx())
            val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            val span = (maxVal - minVal).coerceAtLeast(1.0)

            values.forEachIndexed { i, v ->
                val x = i * (barWidth + gap)
                // Background track slot
                drawRoundRect(
                    color = emptySlotColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = radius
                )
                if (v != null) {
                    val norm = ((v - minVal) / span).toFloat().coerceIn(0.06f, 1f)
                    val h = size.height * norm
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, size.height - h),
                        size = Size(barWidth, h),
                        cornerRadius = radius
                    )
                }
            }
        }

        // Sparse x-axis labels so text never overlaps
        val labelIndices = when {
            buckets.size <= 7 -> buckets.indices.toList()
            else -> listOf(0, buckets.size / 3, (buckets.size * 2) / 3, buckets.lastIndex).distinct()
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            labelIndices.forEach { idx ->
                Text(
                    text = buckets[idx].label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ComparisonMetricBarRow(
    row: ComparisonMetricRow,
    labelA: String,
    labelB: String,
    colorA: Color = MaterialTheme.colorScheme.primary,
    colorB: Color = MaterialTheme.colorScheme.secondary
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val valA = row.valueA
    val valB = row.valueB
    val maxAbs = maxOf(abs(valA ?: 0.0), abs(valB ?: 0.0), 1.0)
    val isDbm = row.unit == "dBm"

    fun barFraction(v: Double?): Float {
        if (v == null) return 0f
        return if (isDbm) {
            ((v + 120.0) / 85.0).toFloat().coerceIn(0.05f, 1f)
        } else {
            (abs(v) / maxAbs).toFloat().coerceIn(0.05f, 1f)
        }
    }

    fun fmt(v: Double?): String =
        if (v == null) "Unavailable" else "${String.format(Locale.US, "%.1f", v)} ${row.unit}"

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
                text = row.metricLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            when (row.winnerSide) {
                "A" -> Text(labelA, style = MaterialTheme.typography.labelSmall, color = colorA, fontWeight = FontWeight.SemiBold)
                "B" -> Text(labelB, style = MaterialTheme.typography.labelSmall, color = colorB, fontWeight = FontWeight.SemiBold)
                else -> Text("—", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = labelA.take(10),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(0.24f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Canvas(modifier = Modifier.weight(0.48f).height(8.dp)) {
                val r = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                drawRoundRect(trackColor, size = size, cornerRadius = r)
                val frac = barFraction(valA)
                if (frac > 0f) {
                    drawRoundRect(colorA, size = Size(size.width * frac, size.height), cornerRadius = r)
                }
            }
            Text(
                text = fmt(valA),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(0.28f),
                maxLines = 1
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = labelB.take(10),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(0.24f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Canvas(modifier = Modifier.weight(0.48f).height(8.dp)) {
                val r = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                drawRoundRect(trackColor, size = size, cornerRadius = r)
                val frac = barFraction(valB)
                if (frac > 0f) {
                    drawRoundRect(colorB, size = Size(size.width * frac, size.height), cornerRadius = r)
                }
            }
            Text(
                text = fmt(valB),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(0.28f),
                maxLines = 1
            )
        }
    }
}
