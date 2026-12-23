package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SignalCellularOff
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.NetworkTransport
import com.example.data.local.SpeedUnit
import com.example.data.telemetry.LiveNetworkSnapshot
import com.example.data.telemetry.MonitoringState
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalQuality
import com.example.data.telemetry.SpeedTestUiState
import com.example.data.telemetry.classifyWifiRssi
import com.example.monitoring.ConnectionStatus
import com.example.monitoring.InternetAvailability
import com.example.monitoring.LiveStabilityStatus
import com.example.monitoring.Phase1EngineStatus
import com.example.monitoring.Phase1Formatters
import com.example.monitoring.Phase1MonitoringState
import com.example.ui.theme.DynamicIslandBackground
import com.example.ui.theme.DynamicIslandBorder
import com.example.ui.theme.DynamicIslandConnected
import com.example.ui.theme.DynamicIslandDisconnected
import com.example.ui.theme.DynamicIslandInactive
import com.example.ui.theme.DynamicIslandOnSurface
import com.example.ui.theme.DynamicIslandOnSurfaceMuted
import com.example.ui.theme.DynamicIslandSurface
import com.example.ui.theme.DynamicIslandUnstable
import com.example.ui.theme.DynamicIslandWeak
import com.example.ui.theme.HanMonoStyles

/**
 * Dynamic visual states for the in-app Dynamic Island-inspired [NetworkStatusPill].
 */
enum class NetworkPillVisualState(val statusTitle: String) {
    CONNECTED("Connected"),
    DISCONNECTED("No Internet"),
    WEAK_SIGNAL("Weak Signal"),
    UNSTABLE("Unstable Network"),
    MONITORING_OFF("Monitoring Off")
}

/**
 * Immutable display state mapped purely from existing HAN monitoring engines.
 * Never fabricates or simulates metrics; unavailable readings stay labeled "Unavailable".
 */
@Immutable
data class NetworkPillUiModel(
    val visualState: NetworkPillVisualState,
    val transport: NetworkTransport,
    val connectionLabel: String,
    val compactMetricText: String,
    val downloadDisplay: String,
    val uploadDisplay: String,
    val downloadSourceLabel: String,
    val uploadSourceLabel: String,
    val signalDisplay: String,
    val healthStatusLabel: String,
    val healthDetailLabel: String? = null
)

/**
 * Pure, unit-testable state mapper reusing HAN's existing monitoring StateFlows.
 * Registers zero extra network listeners.
 */
object NetworkStatusPillResolver {

    fun resolve(
        snapshot: NetworkSnapshot,
        liveSnapshot: LiveNetworkSnapshot,
        monitoringState: MonitoringState,
        phase1State: Phase1MonitoringState,
        speedTestState: SpeedTestUiState,
        speedUnit: SpeedUnit,
        stabilityQuality: SignalQuality,
        latestRecordedDownloadMbps: Double? = null,
        latestRecordedUploadMbps: Double? = null
    ): NetworkPillUiModel {
        val phase1Active = phase1State.activeSessionId != null ||
            phase1State.engineStatus != Phase1EngineStatus.STOPPED
        val isMonitoringOff = (monitoringState == MonitoringState.STOPPED ||
            monitoringState == MonitoringState.PAUSED) &&
            (phase1State.engineStatus == Phase1EngineStatus.STOPPED ||
                phase1State.engineStatus == Phase1EngineStatus.PAUSED) &&
            !speedTestState.phase.isActive

        val effectiveInternet = if (phase1Active) {
            phase1State.connectionState.internetAvailability
        } else {
            when {
                snapshot.isValidated -> InternetAvailability.VALIDATED
                snapshot.isOnline -> InternetAvailability.NOT_VALIDATED
                else -> InternetAvailability.NO_INTERNET
            }
        }

        val isConnected = if (phase1Active) {
            phase1State.connectionState.status == ConnectionStatus.CONNECTED
        } else {
            snapshot.isOnline
        }

        val transport = when {
            phase1Active && phase1State.connectionState.transport != NetworkTransport.NONE ->
                phase1State.connectionState.transport
            else -> snapshot.transport
        }

        val connectionLabel = when (transport) {
            NetworkTransport.WIFI -> "Wi-Fi"
            NetworkTransport.CELLULAR -> "Mobile"
            NetworkTransport.ETHERNET -> "Ethernet"
            NetworkTransport.VPN -> "VPN"
            NetworkTransport.BLUETOOTH -> "Bluetooth"
            NetworkTransport.NONE -> "Offline"
            NetworkTransport.UNKNOWN -> snapshot.activeTransport.ifBlank { "Network" }
        }

        // Resolve real download speed (Speed Test > Live TrafficStats > latest saved test > Unavailable)
        val speedTestDownMbps = speedTestState.downloadMbps ?: liveSnapshot.lastActualDownloadMbps ?: latestRecordedDownloadMbps
        val speedTestUpMbps = speedTestState.uploadMbps ?: liveSnapshot.lastActualUploadMbps ?: latestRecordedUploadMbps
        val liveDownBps = phase1State.trafficRate.downloadBytesPerSec.takeIf { phase1State.trafficRate.isDeviceTrafficSupported }
        val liveUpBps = phase1State.trafficRate.uploadBytesPerSec.takeIf { phase1State.trafficRate.isDeviceTrafficSupported }

        val (downloadDisplay, downloadSource) = when {
            speedTestState.phase.isActive && speedTestState.downloadMbps != null ->
                formatSpeedWithUnit(speedTestState.downloadMbps, speedUnit) to "Speed Test"
            liveDownBps != null && liveDownBps > 0L ->
                Phase1Formatters.formatBytesPerSecond(liveDownBps, isSupported = true) to "Live Traffic"
            speedTestDownMbps != null ->
                formatSpeedWithUnit(speedTestDownMbps, speedUnit) to "Speed Test"
            liveDownBps != null ->
                Phase1Formatters.formatBytesPerSecond(liveDownBps, isSupported = true) to "Live Traffic"
            else ->
                "Unavailable" to "Unavailable"
        }

        val (uploadDisplay, uploadSource) = when {
            speedTestState.phase.isActive && speedTestState.uploadMbps != null ->
                formatSpeedWithUnit(speedTestState.uploadMbps, speedUnit) to "Speed Test"
            liveUpBps != null && liveUpBps > 0L ->
                Phase1Formatters.formatBytesPerSecond(liveUpBps, isSupported = true) to "Live Traffic"
            speedTestUpMbps != null ->
                formatSpeedWithUnit(speedTestUpMbps, speedUnit) to "Speed Test"
            liveUpBps != null ->
                Phase1Formatters.formatBytesPerSecond(liveUpBps, isSupported = true) to "Live Traffic"
            else ->
                "Unavailable" to "Unavailable"
        }

        // Resolve real signal strength for the active transport (never fabricate zero)
        val wifiQuality = classifyWifiRssi(snapshot.wifiRssiDbm)
        val cellularQuality = snapshot.cellularQuality
        val signalDisplay = when (transport) {
            NetworkTransport.WIFI -> {
                val rssi = snapshot.wifiRssiDbm
                if (rssi != null) "$rssi dBm • ${wifiQuality.label}" else "Unavailable"
            }
            NetworkTransport.CELLULAR -> {
                val dbm = snapshot.primaryCellularDbm
                if (dbm != null) "$dbm dBm • ${cellularQuality.label}" else "Unavailable"
            }
            else -> {
                val rssi = snapshot.wifiRssiDbm
                val cellDbm = snapshot.primaryCellularDbm
                when {
                    rssi != null -> "$rssi dBm • ${wifiQuality.label}"
                    cellDbm != null -> "$cellDbm dBm • ${cellularQuality.label}"
                    else -> "Unavailable"
                }
            }
        }

        val isWeakSignal = when (transport) {
            NetworkTransport.WIFI -> wifiQuality == SignalQuality.WEAK || wifiQuality == SignalQuality.POOR
            NetworkTransport.CELLULAR -> cellularQuality == SignalQuality.WEAK || cellularQuality == SignalQuality.POOR
            else -> false
        }

        val isUnstable = phase1State.stability.status == LiveStabilityStatus.UNSTABLE ||
            phase1State.stability.status == LiveStabilityStatus.POOR ||
            stabilityQuality == SignalQuality.POOR ||
            stabilityQuality == SignalQuality.WEAK ||
            snapshot.isWifiReconnecting ||
            snapshot.isCaptivePortal ||
            (isConnected && effectiveInternet == InternetAvailability.NOT_VALIDATED)

        val visualState = when {
            isMonitoringOff -> NetworkPillVisualState.MONITORING_OFF
            !isConnected || effectiveInternet == InternetAvailability.NO_INTERNET ||
                monitoringState == MonitoringState.CONNECTION_LOST ->
                NetworkPillVisualState.DISCONNECTED
            isUnstable -> NetworkPillVisualState.UNSTABLE
            isWeakSignal -> NetworkPillVisualState.WEAK_SIGNAL
            else -> NetworkPillVisualState.CONNECTED
        }

        val compactMetricText = when (visualState) {
            NetworkPillVisualState.MONITORING_OFF -> "Monitoring Off"
            NetworkPillVisualState.DISCONNECTED -> "No Internet"
            NetworkPillVisualState.UNSTABLE -> "Unstable Network"
            NetworkPillVisualState.WEAK_SIGNAL -> "Weak Signal"
            NetworkPillVisualState.CONNECTED -> {
                if (downloadDisplay == "Unavailable") "Unavailable" else "↓ $downloadDisplay"
            }
        }

        val healthStatusLabel = when (visualState) {
            NetworkPillVisualState.MONITORING_OFF -> "Monitoring Off"
            NetworkPillVisualState.DISCONNECTED -> "No Internet"
            NetworkPillVisualState.UNSTABLE -> when {
                snapshot.isCaptivePortal -> "Captive Portal"
                snapshot.isWifiReconnecting -> "Reconnecting"
                else -> "Unstable Network"
            }
            NetworkPillVisualState.WEAK_SIGNAL -> "Weak Signal"
            NetworkPillVisualState.CONNECTED -> "Healthy"
        }

        val healthDetailLabel = when {
            visualState == NetworkPillVisualState.MONITORING_OFF -> "Resume monitoring for live updates"
            visualState == NetworkPillVisualState.DISCONNECTED -> "Check Wi-Fi, mobile data, or router"
            snapshot.isCaptivePortal -> "Sign-in may be required"
            phase1State.uptime.isSessionLive && phase1State.uptime.isConnected ->
                "Up ${Phase1Formatters.formatDurationHms(phase1State.uptime.currentStateDurationMs)}"
            phase1State.stability.stabilityScore != null ->
                "Stability ${phase1State.stability.stabilityScore}%"
            else -> null
        }

        return NetworkPillUiModel(
            visualState = visualState,
            transport = transport,
            connectionLabel = connectionLabel,
            compactMetricText = compactMetricText,
            downloadDisplay = downloadDisplay,
            uploadDisplay = uploadDisplay,
            downloadSourceLabel = downloadSource,
            uploadSourceLabel = uploadSource,
            signalDisplay = signalDisplay,
            healthStatusLabel = healthStatusLabel,
            healthDetailLabel = healthDetailLabel
        )
    }
}

/**
 * Reusable Dynamic Island-inspired in-app floating pill displaying live HAN network status.
 * Visually separate from the physical device notch/status bar; tap to smoothly expand or collapse.
 */
@Composable
fun NetworkStatusPill(
    model: NetworkPillUiModel,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }

    val indicatorTargetColor = when (model.visualState) {
        NetworkPillVisualState.CONNECTED -> DynamicIslandConnected
        NetworkPillVisualState.DISCONNECTED -> DynamicIslandDisconnected
        NetworkPillVisualState.WEAK_SIGNAL -> DynamicIslandWeak
        NetworkPillVisualState.UNSTABLE -> DynamicIslandUnstable
        NetworkPillVisualState.MONITORING_OFF -> DynamicIslandInactive
    }
    val indicatorColor by animateColorAsState(
        targetValue = indicatorTargetColor,
        animationSpec = tween(durationMillis = 260),
        label = "pill_indicator_color"
    )

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pill_chevron_rotation"
    )

    val shouldPulse = model.visualState != NetworkPillVisualState.MONITORING_OFF
    val pulseDuration = when (model.visualState) {
        NetworkPillVisualState.DISCONNECTED -> 900
        NetworkPillVisualState.UNSTABLE -> 1100
        else -> 1800
    }
    val infiniteTransition = rememberInfiniteTransition(label = "pill_dot_pulse")
    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = pulseDuration, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pill_pulse_progress"
    )

    val transportIcon: ImageVector = when {
        model.visualState == NetworkPillVisualState.MONITORING_OFF -> Icons.Filled.PauseCircleOutline
        model.visualState == NetworkPillVisualState.DISCONNECTED && model.transport == NetworkTransport.CELLULAR ->
            Icons.Filled.SignalCellularOff
        model.visualState == NetworkPillVisualState.DISCONNECTED -> Icons.Filled.WifiOff
        model.transport == NetworkTransport.WIFI -> Icons.Filled.Wifi
        model.transport == NetworkTransport.CELLULAR -> Icons.Filled.SignalCellularAlt
        model.transport == NetworkTransport.ETHERNET -> Icons.Filled.Lan
        model.transport == NetworkTransport.VPN -> Icons.Filled.VpnLock
        else -> Icons.Filled.Wifi
    }

    val pillDescription = buildString {
        append("HAN network status: ${model.healthStatusLabel}, ${model.connectionLabel}. ")
        append("Download ${model.downloadDisplay}. ")
        append(if (expanded) "Tap to collapse." else "Tap to expand details.")
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = DynamicIslandBackground,
            contentColor = DynamicIslandOnSurface,
            border = BorderStroke(1.dp, DynamicIslandBorder),
            tonalElevation = 0.dp,
            shadowElevation = 2.dp,
            modifier = Modifier
                .widthIn(max = 520.dp)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(28.dp))
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
                .clickable { expanded = !expanded }
                .semantics { contentDescription = pillDescription }
                .testTag("network_status_pill")
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = 16.dp,
                    vertical = if (expanded) 14.dp else 11.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Compact primary capsule row (always visible)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("network_status_pill_compact")
                ) {
                    Text(
                        text = "HAN",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = DynamicIslandOnSurface,
                        maxLines = 1
                    )

                    // Subtle animated status dot
                    Box(
                        modifier = Modifier.size(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (shouldPulse) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .scale(0.65f + (pulseProgress * 0.65f))
                                    .alpha((1f - pulseProgress) * 0.48f)
                                    .background(indicatorColor, CircleShape)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(indicatorColor, CircleShape)
                        )
                    }

                    Icon(
                        imageVector = transportIcon,
                        contentDescription = model.connectionLabel,
                        tint = if (model.visualState == NetworkPillVisualState.CONNECTED) {
                            DynamicIslandOnSurface
                        } else {
                            indicatorColor
                        },
                        modifier = Modifier.size(15.dp)
                    )

                    if (model.visualState == NetworkPillVisualState.CONNECTED || expanded) {
                        Text(
                            text = model.connectionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = DynamicIslandOnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = if (expanded) model.healthStatusLabel else model.compactMetricText,
                        style = if (model.visualState == NetworkPillVisualState.CONNECTED && !expanded) {
                            HanMonoStyles.Small.copy(fontWeight = FontWeight.SemiBold)
                        } else {
                            MaterialTheme.typography.labelMedium
                        },
                        color = when (model.visualState) {
                            NetworkPillVisualState.CONNECTED -> DynamicIslandOnSurface
                            NetworkPillVisualState.MONITORING_OFF -> DynamicIslandOnSurfaceMuted
                            else -> indicatorColor
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (expanded) Modifier.weight(1f) else Modifier
                    )

                    Icon(
                        imageVector = Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = DynamicIslandOnSurfaceMuted,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(chevronRotation)
                    )
                }

                // Expanded details panel
                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn(tween(180)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                    exit = fadeOut(tween(140)) + shrinkVertically(spring(stiffness = Spring.StiffnessMedium))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("network_status_pill_expanded")
                    ) {
                        HorizontalDivider(color = DynamicIslandBorder)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PillMetricTile(
                                label = "Download",
                                value = model.downloadDisplay,
                                subtitle = model.downloadSourceLabel,
                                icon = Icons.Filled.ArrowDownward,
                                accentColor = DynamicIslandConnected,
                                modifier = Modifier.weight(1f)
                            )
                            PillMetricTile(
                                label = "Upload",
                                value = model.uploadDisplay,
                                subtitle = model.uploadSourceLabel,
                                icon = Icons.Filled.ArrowUpward,
                                accentColor = DynamicIslandOnSurfaceMuted,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PillMetricTile(
                                label = "Signal Strength",
                                value = model.signalDisplay,
                                subtitle = model.connectionLabel,
                                icon = transportIcon,
                                accentColor = indicatorColor,
                                modifier = Modifier.weight(1f)
                            )
                            PillMetricTile(
                                label = "Network Health",
                                value = model.healthStatusLabel,
                                subtitle = model.healthDetailLabel ?: "Live status",
                                icon = null,
                                dotColor = indicatorColor,
                                accentColor = indicatorColor,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Real-time HAN monitoring",
                                style = MaterialTheme.typography.labelSmall,
                                color = DynamicIslandOnSurfaceMuted
                            )
                            Text(
                                text = "Tap to collapse",
                                style = MaterialTheme.typography.labelSmall,
                                color = DynamicIslandOnSurfaceMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PillMetricTile(
    label: String,
    value: String,
    subtitle: String,
    icon: ImageVector?,
    accentColor: Color,
    modifier: Modifier = Modifier,
    dotColor: Color? = null
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = DynamicIslandSurface,
        border = BorderStroke(1.dp, DynamicIslandBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(13.dp)
                    )
                } else if (dotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(dotColor, CircleShape)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = DynamicIslandOnSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = HanMonoStyles.Small.copy(fontWeight = FontWeight.SemiBold),
                color = DynamicIslandOnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = DynamicIslandOnSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
