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
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.telemetry.ChannelCongestionLevel
import com.example.data.telemetry.ChannelScore
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.WifiBandFilter
import com.example.data.telemetry.WifiChannelAnalyzer
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import kotlin.math.cos

private val AP_SPECTRUM_PALETTE = listOf(
    Color(0xFF0EA5E9),
    Color(0xFF8B5CF6),
    Color(0xFFF59E0B),
    Color(0xFFEC4899),
    Color(0xFF14B8A6),
    Color(0xFF6366F1),
    Color(0xFFF97316),
    Color(0xFF22C55E)
)

/**
 * Interactive real-time Wi-Fi channel interference spectrum graph (Compose Canvas)
 * visualizing actual scanned nearby access points and recommending the optimal channel.
 */
@Composable
fun WifiChannelInterferenceCard(
    snapshot: NetworkSnapshot,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedBand by remember(snapshot.wifiBand) {
        mutableStateOf(WifiChannelAnalyzer.detectDefaultBand(snapshot))
    }
    val report = remember(
        selectedBand,
        snapshot.nearbyWifiNetworks,
        snapshot.wifiBssid,
        snapshot.wifiSsid,
        snapshot.wifiChannel,
        snapshot.wifiBand
    ) {
        WifiChannelAnalyzer.analyzeBand(
            band = selectedBand,
            nearbyNetworks = snapshot.nearbyWifiNetworks,
            activeBssid = snapshot.wifiBssid,
            activeSsid = snapshot.wifiSsid,
            activeChannel = snapshot.wifiChannel,
            activeBandLabel = snapshot.wifiBand
        )
    }

    var selectedChannelIndex by remember(selectedBand, report.scores.size) {
        mutableStateOf<Int?>(null)
    }
    val inspectedScore = selectedChannelIndex?.let { report.scores.getOrNull(it) }

    val optimalColor = HanThemeExtras.semanticColors.success
    val warnColor = HanThemeExtras.semanticColors.warning
    val errorColor = HanThemeExtras.semanticColors.error
    val currentColor = MaterialTheme.colorScheme.secondary
    val cursorColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLowest

    HanCard(modifier = modifier.testTag("wifi_channel_interference_card")) {
        // Header row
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
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = null,
                    tint = currentColor,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Channel Interference Graph",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${report.networksInBand.size} network(s) on ${selectedBand.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.testTag("wifi_channel_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Rescan Wi-Fi channels",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Band Selector Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WifiBandFilter.entries.forEach { band ->
                val count = snapshot.nearbyWifiNetworks.count { WifiChannelAnalyzer.bandOf(it) == band }
                FilterChip(
                    selected = selectedBand == band,
                    onClick = {
                        selectedBand = band
                        selectedChannelIndex = null
                    },
                    label = {
                        Text(if (count > 0) "${band.label} ($count)" else band.label)
                    },
                    modifier = Modifier.testTag("wifi_band_chip_${band.name.lowercase()}")
                )
            }
        }

        // Optimal Channel Recommendation Banner
        report.recommendedChannel?.let { best ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = optimalColor.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, optimalColor.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = optimalColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Optimal Channel: Ch ${best.channel}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = optimalColor
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = optimalColor.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = "${100 - best.interferencePercent}% Clear",
                                style = HanMonoStyles.Small,
                                color = optimalColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { ((100 - best.interferencePercent) / 100f).coerceIn(0.05f, 1f) },
                        color = optimalColor,
                        trackColor = gridColor.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Text(
                        text = report.summaryReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (report.networksInBand.isEmpty()) {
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
                        text = "No ${selectedBand.label} networks detected",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (!snapshot.hasLocationPermission) {
                            "Grant Location permission above to scan real nearby Wi-Fi access points and visualize channel overlap."
                        } else if (!snapshot.isLocationServicesEnabled) {
                            "Turn on Location Services to let Android return nearby Wi-Fi scan results."
                        } else {
                            "Tap Refresh to run a live Wi-Fi channel scan. HAN never displays simulated access points."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // Spectral Overlap Bell-Curve Graph (Compose Canvas)
            val channelList = report.scores.map { it.channel }
            val minCh = (channelList.minOrNull() ?: 1).toFloat()
            val maxCh = (channelList.maxOrNull() ?: 13).toFloat()
            val halfSpan = WifiChannelAnalyzer.channelWidthHalfSpan(selectedBand)
            val domainStart = minCh - halfSpan
            val domainEnd = maxCh + halfSpan
            val domainSpan = (domainEnd - domainStart).coerceAtLeast(1f)

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = surfaceBg,
                border = BorderStroke(1.dp, gridColor.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        // Left dBm axis
                        Column(
                            modifier = Modifier
                                .height(190.dp)
                                .width(40.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.End
                        ) {
                            listOf("-30", "-50", "-70", "-90").forEach { tick ->
                                Text(
                                    text = tick,
                                    style = HanMonoStyles.Small.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 5.dp)
                                )
                            }
                        }

                        Canvas(
                            modifier = Modifier
                                .weight(1f)
                                .height(190.dp)
                                .testTag("wifi_channel_spectrum_canvas")
                                .pointerInput(report.scores.size) {
                                    detectTapGestures { offset ->
                                        selectedChannelIndex = mapCanvasXToChannelIndex(
                                            x = offset.x,
                                            width = size.width.toFloat(),
                                            domainStart = domainStart,
                                            domainSpan = domainSpan,
                                            channels = channelList
                                        )
                                    }
                                }
                                .pointerInput(report.scores.size) {
                                    detectHorizontalDragGestures { change, _ ->
                                        change.consume()
                                        selectedChannelIndex = mapCanvasXToChannelIndex(
                                            x = change.position.x,
                                            width = size.width.toFloat(),
                                            domainStart = domainStart,
                                            domainSpan = domainSpan,
                                            channels = channelList
                                        )
                                    }
                                }
                        ) {
                            val w = size.width
                            val h = size.height
                            val padTop = 10f
                            val padBottom = 6f
                            val plotH = (h - padTop - padBottom).coerceAtLeast(1f)
                            val bottomY = padTop + plotH

                            fun xForChannel(ch: Float): Float = ((ch - domainStart) / domainSpan) * w
                            fun yForDbm(dbm: Float): Float {
                                val frac = ((dbm - (-100f)) / (-30f - (-100f))).coerceIn(0f, 1f)
                                return padTop + plotH * (1f - frac)
                            }

                            // Horizontal dBm dashed grid
                            val dash = PathEffect.dashPathEffect(floatArrayOf(7f, 7f), 0f)
                            listOf(-30f, -50f, -70f, -90f).forEach { dbm ->
                                val y = yForDbm(dbm)
                                drawLine(
                                    color = gridColor.copy(alpha = 0.5f),
                                    start = Offset(0f, y),
                                    end = Offset(w, y),
                                    strokeWidth = 1.4f,
                                    pathEffect = if (dbm == -90f) null else dash
                                )
                            }

                            // Subtle highlight column for optimal channel
                            report.recommendedChannel?.let { best ->
                                val bx = xForChannel(best.channel.toFloat())
                                val bandHalfPx = ((1.0f / domainSpan) * w).coerceAtLeast(10f)
                                drawRect(
                                    color = optimalColor.copy(alpha = 0.12f),
                                    topLeft = Offset(bx - bandHalfPx, padTop),
                                    size = Size(bandHalfPx * 2f, plotH)
                                )
                            }

                            // Draw raised-cosine bell curves for every scanned AP
                            report.networksInBand.forEachIndexed { idx, ap ->
                                val isCurrent = WifiChannelAnalyzer.isCurrentNetwork(
                                    ap = ap,
                                    activeBssid = snapshot.wifiBssid,
                                    activeSsid = snapshot.wifiSsid,
                                    activeChannel = snapshot.wifiChannel
                                )
                                val color = if (isCurrent) {
                                    currentColor
                                } else {
                                    AP_SPECTRUM_PALETTE[idx % AP_SPECTRUM_PALETTE.size]
                                }
                                val center = ap.channel.toFloat()
                                val peakY = yForDbm(ap.rssiDbm.toFloat())
                                val steps = 32
                                val curvePath = Path()
                                val fillPath = Path()

                                for (s in 0..steps) {
                                    val t = -1f + 2f * (s.toFloat() / steps.toFloat()) // -1..1
                                    val ch = center + t * halfSpan
                                    // Smooth raised cosine dome matching 802.11 spectral mask feel
                                    val bell = (0.5 * (1.0 + cos(Math.PI * t.toDouble()))).toFloat()
                                    val px = xForChannel(ch)
                                    val py = bottomY - (bottomY - peakY) * bell
                                    if (s == 0) {
                                        curvePath.moveTo(px, py)
                                        fillPath.moveTo(px, bottomY)
                                        fillPath.lineTo(px, py)
                                    } else {
                                        curvePath.lineTo(px, py)
                                        fillPath.lineTo(px, py)
                                    }
                                }
                                fillPath.lineTo(xForChannel(center + halfSpan), bottomY)
                                fillPath.close()

                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            color.copy(alpha = if (isCurrent) 0.30f else 0.16f),
                                            color.copy(alpha = 0.02f)
                                        ),
                                        startY = peakY,
                                        endY = bottomY
                                    )
                                )
                                drawPath(
                                    path = curvePath,
                                    color = color,
                                    style = Stroke(
                                        width = if (isCurrent) 4.2f else 2.6f,
                                        cap = StrokeCap.Round,
                                        pathEffect = if (isCurrent) null else null
                                    )
                                )
                                // Peak marker dot
                                drawCircle(
                                    color = color,
                                    radius = if (isCurrent) 6f else 4f,
                                    center = Offset(xForChannel(center), peakY)
                                )
                            }

                            // Inspected channel vertical cursor
                            inspectedScore?.let { sc ->
                                val cx = xForChannel(sc.channel.toFloat())
                                drawLine(
                                    color = cursorColor,
                                    start = Offset(cx, padTop),
                                    end = Offset(cx, bottomY),
                                    strokeWidth = 2f,
                                    pathEffect = dash
                                )
                            }
                        }
                    }

                    // Channel X-axis labels
                    val labelStep = if (channelList.size > 14) 2 else 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 40.dp, top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        channelList.filterIndexed { i, _ -> i % labelStep == 0 || i == channelList.lastIndex }.forEach { ch ->
                            val score = report.scores.firstOrNull { it.channel == ch }
                            val labelColor = when {
                                score?.isRecommended == true -> optimalColor
                                score?.isCurrentChannel == true -> currentColor
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Text(
                                text = ch.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (score?.isRecommended == true || score?.isCurrentChannel == true) FontWeight.Bold else FontWeight.Normal
                                ),
                                color = labelColor
                            )
                        }
                    }
                }
            }

            // Legend row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChannelLegendItem("Current Wi-Fi", currentColor)
                ChannelLegendItem("Optimal Channel", optimalColor)
                Text("dBm (higher = stronger)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // Channel Congestion Bar Heatmap
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Channel Congestion Rating",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("wifi_channel_congestion_bars")
                ) {
                    val count = report.scores.size.coerceAtLeast(1)
                    val gap = 6f
                    val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(4f)
                    val maxH = size.height - 8f

                    report.scores.forEachIndexed { idx, sc ->
                        val left = idx * (barW + gap)
                        val barColor = when (sc.level) {
                            ChannelCongestionLevel.OPTIMAL -> optimalColor
                            ChannelCongestionLevel.LOW -> Color(0xFF22C55E)
                            ChannelCongestionLevel.MODERATE -> warnColor
                            ChannelCongestionLevel.HIGH -> Color(0xFFF97316)
                            ChannelCongestionLevel.CONGESTED -> errorColor
                        }
                        // Background slot
                        drawRoundRect(
                            color = gridColor.copy(alpha = 0.25f),
                            topLeft = Offset(left, 0f),
                            size = Size(barW, maxH),
                            cornerRadius = CornerRadius(5f, 5f)
                        )
                        val frac = (sc.interferencePercent / 100f).coerceIn(0.08f, 1f)
                        val fillH = maxH * frac
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(left, maxH - fillH),
                            size = Size(barW, fillH),
                            cornerRadius = CornerRadius(5f, 5f)
                        )
                        if (sc.isCurrentChannel) {
                            drawCircle(
                                color = currentColor,
                                radius = 3.5f,
                                center = Offset(left + barW / 2f, size.height - 3f)
                            )
                        }
                    }
                }
            }

            // Inspected channel details OR top 3 cleanest channels
            inspectedScore?.let { sc ->
                ChannelInspectionBanner(sc, optimalColor, warnColor, errorColor)
            } ?: run {
                val top3 = (if (selectedBand == WifiBandFilter.BAND_2_4) {
                    report.scores.filter { it.channel in WifiChannelAnalyzer.CHANNELS_2_4_NON_OVERLAPPING }
                } else {
                    report.scores
                }).sortedBy { it.interferencePercent }.take(3)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    top3.forEach { sc ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (sc.isRecommended) optimalColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (sc.isRecommended) optimalColor.copy(alpha = 0.4f) else gridColor
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Ch ${sc.channel}${if (sc.isRecommended) " ★" else ""}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (sc.isRecommended) optimalColor else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${sc.level.label} • ${sc.interferencePercent}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelInspectionBanner(
    score: ChannelScore,
    optimalColor: Color,
    warnColor: Color,
    errorColor: Color
) {
    val tint = when (score.level) {
        ChannelCongestionLevel.OPTIMAL, ChannelCongestionLevel.LOW -> optimalColor
        ChannelCongestionLevel.MODERATE -> warnColor
        ChannelCongestionLevel.HIGH, ChannelCongestionLevel.CONGESTED -> errorColor
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = tint.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Channel ${score.channel} • ${score.level.label}${if (score.isCurrentChannel) " (Current)" else ""}",
                    style = MaterialTheme.typography.labelLarge,
                    color = tint
                )
                Text(
                    text = "${score.overlappingApCount} overlapping AP(s)" +
                        (score.strongestNeighborDbm?.let { " • Strongest $it dBm" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "${score.interferencePercent}%",
                style = HanMonoStyles.Medium,
                color = tint
            )
        }
    }
}

@Composable
private fun ChannelLegendItem(label: String, color: Color) {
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

private fun mapCanvasXToChannelIndex(
    x: Float,
    width: Float,
    domainStart: Float,
    domainSpan: Float,
    channels: List<Int>
): Int {
    if (channels.isEmpty()) return 0
    val frac = (x / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val approxChannel = domainStart + frac * domainSpan
    return channels.indices.minByOrNull { kotlin.math.abs(channels[it] - approxChannel) } ?: 0
}
