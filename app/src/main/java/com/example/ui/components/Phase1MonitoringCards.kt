package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.room.NetworkEventEntity
import com.example.data.telemetry.SignalQuality
import com.example.monitoring.LiveStabilityStatus
import com.example.monitoring.LiveTrafficPoint
import com.example.monitoring.NetworkEventTypes
import com.example.monitoring.Phase1EngineStatus
import com.example.monitoring.Phase1Formatters
import com.example.monitoring.Phase1MonitoringState
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras

/**
 * Phase 1 Dashboard Card B: Real-time device-wide download/upload traffic calculated
 * strictly from Android TrafficStats byte-counter deltas, clearly distinguished from
 * HAN's own UID traffic and historical speed-test results.
 */
@Composable
fun LiveTrafficCard(
    state: Phase1MonitoringState,
    modifier: Modifier = Modifier
) {
    val traffic = state.trafficRate
    val semantic = HanThemeExtras.semanticColors
    val dlColor = MaterialTheme.colorScheme.secondary
    val ulColor = semantic.success

    val statusQuality = when (state.engineStatus) {
        Phase1EngineStatus.ACTIVE, Phase1EngineStatus.BACKGROUND -> SignalQuality.EXCELLENT
        Phase1EngineStatus.PAUSED -> SignalQuality.FAIR
        Phase1EngineStatus.ERROR -> SignalQuality.POOR
        Phase1EngineStatus.STOPPED -> SignalQuality.UNAVAILABLE
    }

    HanCard(modifier = modifier.testTag("phase1_live_traffic_card")) {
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
                    imageVector = Icons.Filled.SwapVert,
                    contentDescription = null,
                    tint = dlColor,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Live Traffic",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Device-wide TrafficStats • every ${state.activeSamplingIntervalMs / 1000L}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            StatusPillBadge(
                label = state.engineStatus.label,
                quality = statusQuality
            )
        }

        // Download / Upload side-by-side metrics
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TrafficMetricTile(
                label = "Download",
                value = Phase1Formatters.formatBytesPerSecond(
                    traffic.downloadBytesPerSec,
                    traffic.isDeviceTrafficSupported
                ),
                accentColor = dlColor,
                isDownload = true,
                modifier = Modifier.weight(1f)
            )
            TrafficMetricTile(
                label = "Upload",
                value = Phase1Formatters.formatBytesPerSecond(
                    traffic.uploadBytesPerSec,
                    traffic.isDeviceTrafficSupported
                ),
                accentColor = ulColor,
                isDownload = false,
                modifier = Modifier.weight(1f)
            )
        }

        // HAN own app traffic (explicit separation from device-wide traffic)
        Text(
            text = if (traffic.isAppTrafficSupported) {
                "HAN app only: ↓ ${Phase1Formatters.formatBytesPerSecond(traffic.appDownloadBytesPerSec)}  •  ↑ ${Phase1Formatters.formatBytesPerSecond(traffic.appUploadBytesPerSec)}"
            } else {
                "HAN app-only counters unavailable on this device"
            },
            style = HanMonoStyles.Small,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        traffic.statusNote?.let { note ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = semantic.warningContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.onWarningContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // Smooth live Canvas chart
        LiveTrafficCanvasChart(
            points = state.trafficHistory,
            downloadColor = dlColor,
            uploadColor = ulColor,
            isSupported = traffic.isDeviceTrafficSupported
        )
    }
}

@Composable
private fun TrafficMetricTile(
    label: String,
    value: String,
    accentColor: Color,
    isDownload: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (isDownload) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = value,
                style = HanMonoStyles.Medium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LiveTrafficCanvasChart(
    points: List<LiveTrafficPoint>,
    downloadColor: Color,
    uploadColor: Color,
    isSupported: Boolean,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val validPoints = points.filter { it.isSupported && it.downloadBytesPerSec != null && it.uploadBytesPerSec != null }

    if (!isSupported || validPoints.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (!isSupported) {
                    "Live traffic graph unavailable (platform counters unsupported)."
                } else {
                    "Collecting real device byte-counter samples…"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        return
    }

    val maxBps = validPoints.maxOf {
        maxOf(it.downloadBytesPerSec ?: 0L, it.uploadBytesPerSec ?: 0L)
    }.coerceAtLeast(10_240L).toFloat() * 1.15f

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Scale: 0 – ${Phase1Formatters.formatBytesPerSecond(maxBps.toLong())}",
                style = HanMonoStyles.Small,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniLegendDot("Download", downloadColor)
                MiniLegendDot("Upload", uploadColor)
            }
        }
        Canvas(
            modifier = modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .semantics { contentDescription = "Live device download and upload traffic chart" }
        ) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            listOf(size.height * 0.2f, size.height * 0.52f, size.height * 0.85f).forEach { y ->
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.5f,
                    pathEffect = dash
                )
            }

            val topPad = 8f
            val bottomPad = 8f
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
            val stepX = if (validPoints.size == 1) size.width else size.width / (validPoints.size - 1).coerceAtLeast(1)

            fun xAt(i: Int): Float = if (validPoints.size == 1) size.width / 2f else i * stepX
            fun yFor(bps: Long): Float =
                topPad + plotH * (1f - (bps.toFloat() / maxBps).coerceIn(0f, 1f))

            if (validPoints.size >= 2) {
                val dlLine = Path()
                val dlFill = Path()
                val ulLine = Path()

                validPoints.forEachIndexed { idx, pt ->
                    val x = xAt(idx)
                    val dlY = yFor(pt.downloadBytesPerSec ?: 0L)
                    val ulY = yFor(pt.uploadBytesPerSec ?: 0L)
                    if (idx == 0) {
                        dlLine.moveTo(x, dlY)
                        dlFill.moveTo(x, size.height - bottomPad)
                        dlFill.lineTo(x, dlY)
                        ulLine.moveTo(x, ulY)
                    } else {
                        dlLine.lineTo(x, dlY)
                        dlFill.lineTo(x, dlY)
                        ulLine.lineTo(x, ulY)
                    }
                }
                dlFill.lineTo(xAt(validPoints.lastIndex), size.height - bottomPad)
                dlFill.close()

                drawPath(
                    path = dlFill,
                    brush = Brush.verticalGradient(
                        colors = listOf(downloadColor.copy(alpha = 0.22f), Color.Transparent),
                        startY = topPad,
                        endY = size.height
                    )
                )
                drawPath(
                    path = dlLine,
                    color = downloadColor,
                    style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    path = ulLine,
                    color = uploadColor,
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            } else {
                val pt = validPoints.first()
                drawCircle(color = downloadColor, radius = 5f, center = Offset(size.width / 2f, yFor(pt.downloadBytesPerSec ?: 0L)))
                drawCircle(color = uploadColor, radius = 4.5f, center = Offset(size.width / 2f, yFor(pt.uploadBytesPerSec ?: 0L)))
            }
        }
    }
}

/**
 * Phase 1 Dashboard Card C: Connection Stability Intelligence & Uptime Tracker.
 * Kept strictly separate from active speed-test latency/jitter/packet-loss scores.
 */
@Composable
fun NetworkStabilityCard(
    state: Phase1MonitoringState,
    modifier: Modifier = Modifier
) {
    val stability = state.stability
    val uptime = state.uptime

    val quality = when (stability.status) {
        LiveStabilityStatus.STABLE -> SignalQuality.EXCELLENT
        LiveStabilityStatus.UNSTABLE -> SignalQuality.FAIR
        LiveStabilityStatus.POOR -> SignalQuality.POOR
        LiveStabilityStatus.INSUFFICIENT_DATA -> SignalQuality.UNAVAILABLE
    }

    HanCard(modifier = modifier.testTag("phase1_stability_card")) {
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
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = qualityForegroundColor(quality),
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Network Stability & Uptime",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Connection reliability • separate from speed/latency",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            StatusPillBadge(
                label = if (stability.stabilityScore != null) {
                    "${stability.status.label} (${stability.stabilityScore})"
                } else {
                    stability.status.label
                },
                quality = quality
            )
        }

        // Primary live uptime banner
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (uptime.isConnected) {
                        "Connected for ${Phase1Formatters.formatDurationHms(uptime.currentStateDurationMs)}"
                    } else {
                        "Disconnected for ${Phase1Formatters.formatDurationHms(uptime.currentStateDurationMs)}"
                    },
                    style = HanMonoStyles.Medium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = uptime.currentNetworkType,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 2x2 session stats
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CompactStatBox(
                label = "Connected",
                value = Phase1Formatters.formatDurationHms(stability.connectedDurationMs),
                modifier = Modifier.weight(1f)
            )
            CompactStatBox(
                label = "Disconnected",
                value = Phase1Formatters.formatDurationHms(stability.disconnectedDurationMs),
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CompactStatBox(
                label = "Interruptions",
                value = stability.interruptionCount.toString(),
                modifier = Modifier.weight(1f)
            )
            CompactStatBox(
                label = "Longest Link",
                value = Phase1Formatters.formatCompactDuration(stability.longestContinuousConnectionMs),
                modifier = Modifier.weight(1f)
            )
        }

        val lastDropText = if (stability.mostRecentInterruptionMillis != null) {
            val durStr = Phase1Formatters.formatCompactDuration(stability.mostRecentInterruptionDurationMs)
            "Last interruption: ${formatTimestamp(stability.mostRecentInterruptionMillis)} (duration: $durStr)"
        } else {
            "Last interruption: None recorded in this session"
        }
        Text(
            text = lastDropText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (stability.status == LiveStabilityStatus.INSUFFICIENT_DATA) {
            Text(
                text = "Gathering at least 60s of live observation before classifying stability.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CompactStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = HanMonoStyles.Small.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/**
 * Phase 1 Dashboard Card E: Recent persisted network transition & drop events.
 */
@Composable
fun RecentNetworkEventsCard(
    events: List<NetworkEventEntity>,
    onViewAllHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = HanThemeExtras.semanticColors
    HanCard(modifier = modifier.testTag("phase1_recent_events_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Recent Network Events",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            TextButton(onClick = onViewAllHistory) {
                Text("View all", color = MaterialTheme.colorScheme.secondary)
            }
        }

        if (events.isEmpty()) {
            Text(
                text = "No connectivity transitions recorded yet. Changes, drops, and recoveries appear here automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            events.take(5).forEachIndexed { idx, event ->
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                val dotColor = when (event.eventType) {
                    NetworkEventTypes.CONNECTION_RESTORED,
                    NetworkEventTypes.INTERNET_RESTORED -> semantic.success
                    NetworkEventTypes.CONNECTION_LOST,
                    NetworkEventTypes.REPEATED_DISCONNECTION -> semantic.error
                    NetworkEventTypes.INTERNET_UNAVAILABLE -> semantic.warning
                    else -> MaterialTheme.colorScheme.secondary
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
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
                            text = event.description,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val meta = buildList {
                            add(formatTimestamp(event.timestamp))
                            event.duration?.let { add("Outage ${Phase1Formatters.formatCompactDuration(it)}") }
                        }.joinToString(" • ")
                        Text(
                            text = meta,
                            style = HanMonoStyles.Small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Opt-in Background Monitoring toggle row handling runtime POST_NOTIFICATIONS permission
 * cleanly on Android 13+ before starting the foreground service.
 */
@Composable
fun BackgroundMonitoringToggleRow(
    enabled: Boolean,
    backgroundIntervalSec: Int,
    onToggle: (Boolean) -> Unit,
    onPermissionDenied: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onToggle(true)
        } else {
            onPermissionDenied()
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
            Column {
                Text(
                    text = "Background Monitoring",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Optional ongoing notification • ${backgroundIntervalSec}s cadence when closed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = enabled,
            onCheckedChange = { wantEnable ->
                if (!wantEnable) {
                    onToggle(false)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    onToggle(true)
                }
            },
            modifier = Modifier.testTag("toggle_background_monitoring")
        )
    }
}

@Composable
private fun MiniLegendDot(label: String, color: Color) {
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
