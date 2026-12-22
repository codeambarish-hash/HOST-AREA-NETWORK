package com.example.ui.components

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.usage.UsageByteFormatter
import com.example.usage.UsageSeriesPoint
import com.example.usage.UsageTotals
import java.util.Locale

@Composable
fun UsageSourceBadge(
    isExact: Boolean,
    modifier: Modifier = Modifier
) {
    val container = if (isExact) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val content = if (isExact) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = container,
        modifier = modifier
    ) {
        Text(
            text = if (isExact) "Exact • NetworkStats" else "Est. • TrafficStats",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = content,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun UsageDonutRing(
    totals: UsageTotals,
    periodLabel: String,
    modifier: Modifier = Modifier
) {
    val rxColor = MaterialTheme.colorScheme.primary
    val txColor = MaterialTheme.colorScheme.tertiary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val total = totals.totalBytes.coerceAtLeast(0L)
    val rxSweep = if (total > 0L) ((totals.rxBytes.toFloat() / total.toFloat()) * 360f) else 0f
    val txSweep = if (total > 0L) ((totals.txBytes.toFloat() / total.toFloat()) * 360f) else 0f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(164.dp)
    ) {
        Canvas(modifier = Modifier.size(164.dp)) {
            val strokePx = 16.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (total > 0L) {
                drawArc(
                    color = rxColor,
                    startAngle = -90f,
                    sweepAngle = rxSweep.coerceAtLeast(2f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                )
                if (totals.txBytes > 0L) {
                    drawArc(
                        color = txColor,
                        startAngle = -90f + rxSweep,
                        sweepAngle = txSweep.coerceAtLeast(2f),
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = UsageByteFormatter.format(total),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = periodLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun UsageBarChart(
    series: List<UsageSeriesPoint>,
    modifier: Modifier = Modifier
) {
    val maxBytes = series.maxOfOrNull { it.totalBytes } ?: 0L
    val wifiColor = MaterialTheme.colorScheme.primary
    val mobileColor = MaterialTheme.colorScheme.tertiary
    val otherColor = MaterialTheme.colorScheme.secondary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    if (series.isEmpty() || maxBytes <= 0L) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Text(
                text = "No usage samples recorded for this period yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .padding(top = 8.dp)
        ) {
            val count = series.size.coerceAtLeast(1)
            val slotW = size.width / count
            val barW = (slotW * 0.56f).coerceIn(4.dp.toPx(), 26.dp.toPx())
            val maxH = size.height - 6.dp.toPx()

            series.forEachIndexed { idx, pt ->
                val x = idx * slotW + (slotW - barW) / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barW, maxH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                if (pt.totalBytes > 0L) {
                    val totalH = ((pt.totalBytes.toFloat() / maxBytes.toFloat()) * maxH).coerceAtLeast(3.dp.toPx())
                    val mobileH = ((pt.mobileBytes.toFloat() / pt.totalBytes.toFloat()) * totalH)
                    val wifiH = ((pt.wifiBytes.toFloat() / pt.totalBytes.toFloat()) * totalH)
                    val otherH = (totalH - mobileH - wifiH).coerceAtLeast(0f)

                    var cursorY = maxH
                    if (wifiH > 0f) {
                        cursorY -= wifiH
                        drawRoundRect(
                            color = wifiColor,
                            topLeft = Offset(x, cursorY),
                            size = Size(barW, wifiH),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                    }
                    if (mobileH > 0f) {
                        cursorY -= mobileH
                        drawRoundRect(
                            color = mobileColor,
                            topLeft = Offset(x, cursorY),
                            size = Size(barW, mobileH),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                    }
                    if (otherH > 0.5f) {
                        cursorY -= otherH
                        drawRoundRect(
                            color = otherColor,
                            topLeft = Offset(x, cursorY),
                            size = Size(barW, otherH),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        // Keep axis labels sparse and legible across 24h or 30d views
        val step = when {
            series.size > 16 -> 6
            series.size > 8 -> 3
            else -> 1
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            series.forEachIndexed { idx, pt ->
                if (idx % step == 0 || idx == series.lastIndex) {
                    Text(
                        text = pt.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UsageLegendDot(color = wifiColor, label = "Wi-Fi")
            UsageLegendDot(color = mobileColor, label = "Mobile")
            Text(
                text = "Peak: ${UsageByteFormatter.format(maxBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun UsageSplitBar(
    wifiBytes: Long,
    mobileBytes: Long,
    modifier: Modifier = Modifier
) {
    val total = (wifiBytes + mobileBytes).coerceAtLeast(0L)
    val wifiRatio = if (total > 0L) (wifiBytes.toFloat() / total.toFloat()) else 0f
    val wifiPct = if (total > 0L) String.format(Locale.US, "%.0f%%", wifiRatio * 100f) else "—"
    val mobPct = if (total > 0L) String.format(Locale.US, "%.0f%%", (1f - wifiRatio) * 100f) else "—"

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Wi-Fi • ${UsageByteFormatter.format(wifiBytes)} ($wifiPct)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Mobile • ${UsageByteFormatter.format(mobileBytes)} ($mobPct)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { if (total > 0L) wifiRatio else 0f },
            color = MaterialTheme.colorScheme.primary,
            trackColor = if (total > 0L) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
        )
    }
}

@Composable
fun UsageLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
