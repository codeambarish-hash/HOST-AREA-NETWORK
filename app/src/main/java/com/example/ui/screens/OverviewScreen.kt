package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MeasurementRecord
import com.example.data.local.NetworkTransport
import com.example.data.local.PlaceAggregates
import com.example.data.local.SpeedUnit
import com.example.data.local.room.NetworkEventEntity
import com.example.data.telemetry.FreshnessPolicy
import com.example.data.telemetry.LiveMeasurementPoint
import com.example.data.telemetry.LiveNetworkSnapshot
import com.example.data.telemetry.MonitoringConfig
import com.example.data.telemetry.MonitoringState
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalQuality
import com.example.data.telemetry.SpeedTestPhase
import com.example.data.telemetry.SpeedTestUiState
import com.example.data.telemetry.classifyDownloadSpeed
import com.example.data.telemetry.classifyJitterMs
import com.example.data.telemetry.classifyPingMs
import com.example.data.telemetry.classifyStability
import com.example.data.telemetry.classifyWifiRssi
import com.example.data.telemetry.rssiToProgress
import com.example.monitoring.ConnectionStatus
import com.example.monitoring.InternetAvailability
import com.example.monitoring.Phase1EngineStatus
import com.example.monitoring.Phase1Formatters
import com.example.monitoring.Phase1MonitoringState
import com.example.monitoring.common.SignalIntelligence
import com.example.overlay.OverlayUiSnapshot
import com.example.security.WifiSecurityAssessment
import com.example.ui.components.ActiveSpeedPointsChart
import com.example.ui.components.WifiSecuritySummaryCard
import com.example.ui.components.BackgroundMonitoringToggleRow
import com.example.ui.components.CompactDetailRow
import com.example.ui.components.ExpandableInfoCard
import com.example.ui.components.ExpandableRow
import com.example.ui.components.FloatingOverlayQuickRow
import com.example.ui.components.FreshnessBadge
import com.example.ui.components.HanCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.InlineStatusIndicator
import com.example.ui.components.LiveTrafficCard
import com.example.ui.components.NetworkStabilityCard
import com.example.ui.components.NetworkStatusPill
import com.example.ui.components.NetworkStatusPillResolver
import com.example.ui.components.RecentNetworkEventsCard
import com.example.ui.components.SignalFluctuation10MinChart
import com.example.ui.components.SignalProgressBar
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatSpeedValue
import com.example.ui.components.formatSpeedWithUnit
import com.example.ui.components.formatTimestamp
import com.example.ui.components.qualityForegroundColor
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun OverviewScreen(
    snapshot: NetworkSnapshot,
    liveSnapshot: LiveNetworkSnapshot,
    monitoringState: MonitoringState,
    monitoringConfig: MonitoringConfig,
    recentLivePoints: List<LiveMeasurementPoint>,
    signalHistory10Min: List<LiveMeasurementPoint>,
    speedTestState: SpeedTestUiState,
    recentHistory: List<MeasurementRecord>,
    bestPlace: PlaceAggregates?,
    speedUnit: SpeedUnit,
    showOnboarding: Boolean,
    recoveryWarning: String?,
    onDismissOnboarding: () -> Unit,
    onDismissRecoveryWarning: () -> Unit,
    onStartSpeedTest: () -> Unit,
    onCancelSpeedTest: () -> Unit,
    onOpenOptimize: () -> Unit,
    onStartMonitoring: () -> Unit,
    onPauseMonitoring: () -> Unit,
    onResumeMonitoring: () -> Unit,
    onStopMonitoring: () -> Unit,
    onRefreshPassiveNow: () -> Unit,
    onOpenSaveCurrentMeasurement: () -> Unit,
    onOpenSaveSheet: () -> Unit,
    onOpenMonitoringSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenPlaces: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenWifi: () -> Unit,
    onOpenMobile: () -> Unit,
    onOpenIntelligence: () -> Unit = {},
    onOpenWidgets: () -> Unit = {},
    phase1State: Phase1MonitoringState = Phase1MonitoringState(),
    recentNetworkEvents: List<NetworkEventEntity> = emptyList(),
    backgroundMonitoringEnabled: Boolean = false,
    backgroundIntervalSec: Int = 5,
    onToggleBackgroundMonitoring: (Boolean) -> Unit = {},
    onNotificationPermissionDenied: () -> Unit = {},
    overlayState: OverlayUiSnapshot = OverlayUiSnapshot(),
    onToggleFloatingOverlay: (Boolean) -> Unit = {},
    onOpenOverlaySettings: () -> Unit = {},
    onMarkOverlayPending: () -> Unit = {},
    onOverlaySettingsReturned: () -> Unit = {},
    wifiSecurityAssessment: WifiSecurityAssessment = WifiSecurityAssessment(),
    onOpenWifiSecurity: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isTesting = speedTestState.phase.isActive || monitoringState == MonitoringState.RUNNING_ACTIVE_TEST
    val latestSpeedRecord = recentHistory.firstOrNull { it.downloadMbps != null || it.uploadMbps != null || it.pingMs != null }

    // Periodic UI clock for real-time freshness/Stale badges and rolling 10-minute signal window
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000L)
            nowMillis = System.currentTimeMillis()
        }
    }
    val effectiveNowMillis = maxOf(
        nowMillis,
        signalHistory10Min.lastOrNull()?.timestampMillis ?: nowMillis
    )
    val freshnessPolicy = remember { FreshnessPolicy() }

    // Data-use confirmation dialog when user starts an active test on cellular/metered network
    var showDataUseConfirmDialog by remember { mutableStateOf(false) }

    val displayDownload = speedTestState.downloadMbps ?: liveSnapshot.lastActualDownloadMbps ?: latestSpeedRecord?.downloadMbps
    val displayUpload = speedTestState.uploadMbps ?: liveSnapshot.lastActualUploadMbps ?: latestSpeedRecord?.uploadMbps
    val displayPing = speedTestState.pingMs ?: liveSnapshot.lastActualPingMs ?: latestSpeedRecord?.pingMs
    val displayJitter = speedTestState.jitterMs ?: liveSnapshot.lastActualJitterMs ?: latestSpeedRecord?.jitterMs
    val displayLoss = speedTestState.packetLossPercent ?: liveSnapshot.lastActualPacketLossPercent ?: latestSpeedRecord?.packetLossPercent
    val stability = classifyStability(displayJitter, displayLoss)

    val speedUpdatedMillis = liveSnapshot.timestamps.speedUpdatedAtMillis ?: latestSpeedRecord?.capturedAtMillis
    val wifiUpdatedMillis = liveSnapshot.timestamps.wifiUpdatedAtMillis
    val cellularUpdatedMillis = liveSnapshot.timestamps.cellularUpdatedAtMillis

    val wifiQuality = classifyWifiRssi(snapshot.wifiRssiDbm)
    val mobileQuality = snapshot.cellularQuality

    val monitoringBadgeQuality = when (monitoringState) {
        MonitoringState.RUNNING_PASSIVE, MonitoringState.RUNNING_ACTIVE_TEST -> SignalQuality.EXCELLENT
        MonitoringState.STARTING, MonitoringState.PAUSED, MonitoringState.PERMISSION_REQUIRED -> SignalQuality.FAIR
        MonitoringState.CONNECTION_LOST, MonitoringState.FAILED -> SignalQuality.POOR
        MonitoringState.STOPPED -> SignalQuality.UNAVAILABLE
    }

    val pillModel = remember(
        snapshot,
        liveSnapshot,
        monitoringState,
        phase1State,
        speedTestState,
        speedUnit,
        stability,
        latestSpeedRecord
    ) {
        val stabilityQuality = when (stability) {
            com.example.data.local.StabilityLevel.STABLE -> SignalQuality.EXCELLENT
            com.example.data.local.StabilityLevel.VARIABLE -> SignalQuality.FAIR
            com.example.data.local.StabilityLevel.UNSTABLE -> SignalQuality.POOR
            com.example.data.local.StabilityLevel.UNKNOWN -> SignalQuality.UNAVAILABLE
        }
        NetworkStatusPillResolver.resolve(
            snapshot = snapshot,
            liveSnapshot = liveSnapshot,
            monitoringState = monitoringState,
            phase1State = phase1State,
            speedTestState = speedTestState,
            speedUnit = speedUnit,
            stabilityQuality = stabilityQuality,
            latestRecordedDownloadMbps = latestSpeedRecord?.downloadMbps,
            latestRecordedUploadMbps = latestSpeedRecord?.uploadMbps
        )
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
            // Dynamic Island-inspired In-App Network Pill (separate from physical notch/status bar)
            item(key = "network_status_pill") {
                NetworkStatusPill(
                    model = pillModel,
                    modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                )
            }

            // One-tap Floating Display (system-level Dynamic Island) control
            item(key = "floating_overlay_quick_row") {
                FloatingOverlayQuickRow(
                    overlayState = overlayState,
                    onToggleOverlay = onToggleFloatingOverlay,
                    onOpenOverlaySettings = onOpenOverlaySettings,
                    onMarkOverlayPending = onMarkOverlayPending,
                    onOverlaySettingsReturned = onOverlaySettingsReturned
                )
            }

            // Phase 13 Wi-Fi Security summary (Progressive Disclosure)
            item(key = "wifi_security_summary") {
                WifiSecuritySummaryCard(
                    assessment = wifiSecurityAssessment,
                    onOpenDetails = onOpenWifiSecurity
                )
            }

            if (recoveryWarning != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = HanThemeExtras.semanticColors.warningContainer,
                        border = BorderStroke(1.dp, HanThemeExtras.semanticColors.warning.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = HanThemeExtras.semanticColors.onWarningContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Local Data Recovery Notice",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = HanThemeExtras.semanticColors.onWarningContainer
                                )
                                Text(
                                    text = recoveryWarning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HanThemeExtras.semanticColors.onWarningContainer
                                )
                                TextButton(onClick = onDismissRecoveryWarning) {
                                    Text("Dismiss")
                                }
                            }
                        }
                    }
                }
            }

            if (showOnboarding) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_welcome_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                    Text(
                                        text = "HAN Local Network Monitor",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                TextButton(
                                    onClick = onDismissOnboarding,
                                    modifier = Modifier.testTag("dismiss_onboarding_button")
                                ) {
                                    Text("Dismiss", color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }
                    }
                }
            }

            // 1. Main Connection Status Card
            item {
                HanCard(modifier = Modifier.testTag("overview_status_card")) {
                    val p1Conn = phase1State.connectionState
                    val effectiveInternetAvailability = if (phase1State.activeSessionId != null || phase1State.engineStatus != Phase1EngineStatus.STOPPED) {
                        p1Conn.internetAvailability
                    } else {
                        when {
                            snapshot.isValidated -> InternetAvailability.VALIDATED
                            snapshot.isOnline -> InternetAvailability.NOT_VALIDATED
                            else -> InternetAvailability.NO_INTERNET
                        }
                    }
                    val isEngineConnected = if (phase1State.activeSessionId != null || phase1State.engineStatus != Phase1EngineStatus.STOPPED) {
                        p1Conn.status == ConnectionStatus.CONNECTED
                    } else {
                        snapshot.isOnline
                    }
                    val networkTypeText = if (phase1State.activeSessionId != null || phase1State.engineStatus != Phase1EngineStatus.STOPPED) {
                        p1Conn.networkTypeLabel
                    } else {
                        snapshot.activeTransport
                    }
                    val internetBadgeQuality = when (effectiveInternetAvailability) {
                        InternetAvailability.VALIDATED -> SignalQuality.EXCELLENT
                        InternetAvailability.NOT_VALIDATED, InternetAvailability.UNKNOWN -> SignalQuality.FAIR
                        InternetAvailability.NO_INTERNET -> SignalQuality.POOR
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${if (isEngineConnected) "Connected" else "Disconnected"} • $networkTypeText",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = snapshot.primaryNetworkName,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusPillBadge(
                            label = effectiveInternetAvailability.label,
                            quality = internetBadgeQuality
                        )
                    }

                    if (phase1State.uptime.isSessionLive) {
                        Text(
                            text = "${if (phase1State.uptime.isConnected) "Connected" else "Disconnected"} • ${Phase1Formatters.formatDurationHms(phase1State.uptime.currentStateDurationMs)}",
                            style = HanMonoStyles.Small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (isTesting) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = speedTestState.statusMessage ?: "Testing network speed…",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            LinearProgressIndicator(
                                progress = { speedTestState.progress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                                color = MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        }
                    } else if (speedTestState.phase == SpeedTestPhase.ERROR && speedTestState.errorMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = HanThemeExtras.semanticColors.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = speedTestState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = HanThemeExtras.semanticColors.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // Prominent primary action row: Start Speed Test + Optimize Network
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (speedTestState.phase.isActive) {
                            OutlinedButton(
                                onClick = onCancelSpeedTest,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("overview_cancel_speed_test_button")
                            ) {
                                Icon(Icons.Filled.Cancel, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Cancel Test", color = MaterialTheme.colorScheme.error)
                            }
                        } else {
                            Button(
                                onClick = {
                                    val needsNotice = (snapshot.transport == NetworkTransport.CELLULAR || snapshot.isMetered) &&
                                        !monitoringConfig.dataUseNoticeAccepted
                                    if (needsNotice) {
                                        showDataUseConfirmDialog = true
                                    } else {
                                        onStartSpeedTest()
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("start_speed_test_button")
                            ) {
                                Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_start_speed_test), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }

                        Button(
                            onClick = onOpenOptimize,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("overview_optimize_button")
                        ) {
                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Optimize", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenSaveSheet,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("overview_save_place_button")
                    ) {
                        Icon(Icons.Filled.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_save_place), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // 1B. Phase 1 Live Traffic (collapsed by default)
            item {
                val dlRate = phase1State.trafficRate.downloadBytesPerSec?.let {
                    Phase1Formatters.formatBytesPerSecond(it, phase1State.trafficRate.isDeviceTrafficSupported)
                }
                ExpandableInfoCard(
                    title = "Live Traffic",
                    valueText = dlRate?.let { "↓ $it" },
                    headerTestTag = "overview_expand_live_traffic"
                ) {
                    LiveTrafficCard(state = phase1State)
                }
            }

            // 1C. Phase 1 Connection Stability & Uptime (collapsed by default)
            item {
                ExpandableInfoCard(
                    title = "Stability & Uptime",
                    valueText = stability.label,
                    headerTestTag = "overview_expand_stability"
                ) {
                    NetworkStabilityCard(state = phase1State)
                }
            }

            // 2. Spec Section 26 + Phase 1: Live Monitoring Controls Card
            item {
                HanCard(modifier = Modifier.testTag("overview_live_monitoring_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Live Monitoring",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusPillBadge(
                            label = monitoringState.label,
                            quality = monitoringBadgeQuality
                        )
                    }

                    liveSnapshot.pauseOrBlockReason?.let { reason ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = HanThemeExtras.semanticColors.warningContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = HanThemeExtras.semanticColors.onWarningContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (liveSnapshot.lastSpeedAttemptFailed && liveSnapshot.lastSpeedFailureReason != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = HanThemeExtras.semanticColors.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Speed Test Failed",
                                style = MaterialTheme.typography.bodySmall,
                                color = HanThemeExtras.semanticColors.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // Primary Start / Pause / Resume / Stop row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when {
                            monitoringState == MonitoringState.STOPPED || monitoringState == MonitoringState.FAILED -> {
                                Button(
                                    onClick = onStartMonitoring,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("start_live_monitoring_button")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Start Live Monitoring")
                                }
                            }
                            monitoringState == MonitoringState.PAUSED -> {
                                Button(
                                    onClick = onResumeMonitoring,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("resume_monitoring_button")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Resume Monitoring")
                                }
                                OutlinedButton(
                                    onClick = onStopMonitoring,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("stop_monitoring_button")
                                ) {
                                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Stop")
                                }
                            }
                            else -> {
                                OutlinedButton(
                                    onClick = onPauseMonitoring,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pause_monitoring_button")
                                ) {
                                    Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Pause Monitoring")
                                }
                                OutlinedButton(
                                    onClick = onStopMonitoring,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("stop_monitoring_button")
                                ) {
                                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Stop")
                                }
                            }
                        }
                    }

                    ExpandableRow(
                        title = "Monitoring Options",
                        valueText = if (backgroundMonitoringEnabled) "BG On" else "FG Only",
                        testTag = "overview_expand_monitoring_options"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onRefreshPassiveNow,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("refresh_passive_now_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Refresh", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = onOpenSaveCurrentMeasurement,
                                enabled = liveSnapshot.hasAnyActualObservation,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1.25f)
                                    .height(48.dp)
                                    .testTag("save_current_measurement_button")
                            ) {
                                Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save Snapshot", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        BackgroundMonitoringToggleRow(
                            enabled = backgroundMonitoringEnabled,
                            backgroundIntervalSec = backgroundIntervalSec,
                            onToggle = onToggleBackgroundMonitoring,
                            onPermissionDenied = onNotificationPermissionDenied
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onOpenMonitoringSettings,
                                modifier = Modifier.testTag("configure_intervals_button")
                            ) {
                                Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Intervals", color = MaterialTheme.colorScheme.secondary)
                            }
                            TextButton(
                                onClick = onOpenMonitoringSettings,
                                modifier = Modifier.testTag("data_use_settings_button")
                            ) {
                                Text("Data-Use", color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
            }

            // 2B. Phase 1 Recent Network Events (collapsed by default)
            if (recentNetworkEvents.isNotEmpty()) {
                item {
                    ExpandableInfoCard(
                        title = "Recent Events",
                        valueText = "${recentNetworkEvents.size}",
                        headerTestTag = "overview_expand_recent_events"
                    ) {
                        RecentNetworkEventsCard(
                            events = recentNetworkEvents,
                            onViewAllHistory = onOpenHistory
                        )
                    }
                }
            }

            // 3. Active HTTP Speed & Latency Metrics 2x2 Grid with independent freshness badge
            item {
                val dlQuality = classifyDownloadSpeed(displayDownload)
                val pingQuality = classifyPingMs(displayPing)
                val jitterQuality = classifyJitterMs(displayJitter)

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Speed & Latency",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SpeedStatCard(
                            label = "Download",
                            value = displayDownload?.let { formatSpeedValue(it, speedUnit) } ?: "Not measured",
                            unit = if (displayDownload != null) "${speedUnit.label} • ${dlQuality.label}" else "",
                            compactValue = displayDownload == null,
                            modifier = Modifier.weight(1f)
                        )
                        SpeedStatCard(
                            label = "Upload",
                            value = displayUpload?.let { formatSpeedValue(it, speedUnit) } ?: "Not measured",
                            unit = if (displayUpload != null) speedUnit.label else "",
                            compactValue = displayUpload == null,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SpeedStatCard(
                            label = "Median Ping",
                            value = displayPing?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "Not measured",
                            unit = if (displayPing != null) pingQuality.label else "",
                            compactValue = true,
                            valueColor = if (displayPing != null) qualityForegroundColor(pingQuality) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        SpeedStatCard(
                            label = "Jitter / Loss",
                            value = if (displayJitter != null || displayLoss != null) {
                                "${displayJitter?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "—"} • ${displayLoss?.let { "${String.format(Locale.US, "%.0f", it)}%" } ?: "—"}"
                            } else "Not measured",
                            unit = if (displayJitter != null) jitterQuality.label else "",
                            compactValue = true,
                            valueColor = if (displayJitter != null) qualityForegroundColor(jitterQuality) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 4. Separate Wi-Fi & Cellular Passive Signal Cards with per-group freshness timestamps
            item {
                HanCard(modifier = Modifier.testTag("overview_signal_quality_card")) {
                    val activeInsight = remember(
                        snapshot.transport,
                        snapshot.wifiConnected,
                        snapshot.wifiRssiDbm,
                        snapshot.isValidated,
                        snapshot.lteRsrpDbm,
                        snapshot.nrSsRsrpDbm,
                        snapshot.cellularGeneration
                    ) {
                        when (snapshot.transport) {
                            NetworkTransport.WIFI -> SignalIntelligence.analyzeWifi(snapshot).firstOrNull()
                            NetworkTransport.CELLULAR -> SignalIntelligence.analyzeCellular(snapshot).firstOrNull()
                            else -> null
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Unified Signal Dashboard",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(onClick = onOpenDiagnostics) {
                            Icon(Icons.Filled.Troubleshoot, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Diagnostics", color = MaterialTheme.colorScheme.secondary)
                        }
                    }

                    if (activeInsight != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = activeInsight.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    } else if (!snapshot.isOnline && !snapshot.wifiConnected) {
                        Text(
                            text = "No Active Signal",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Clear navigation shortcuts between Overview analyzers and History
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenWifi,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("unified_nav_wifi")
                        ) {
                            Text("Wi-Fi", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenMobile,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("unified_nav_mobile")
                        ) {
                            Text("Cellular", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenHistory,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("unified_nav_history")
                        ) {
                            Text("History", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenIntelligence,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("unified_nav_intelligence")
                        ) {
                            Text("Insights", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }

                    // Wi-Fi collapsible row (default collapsed — no API/timestamp clutter)
                    ExpandableRow(
                        title = "Wi-Fi ${snapshot.wifiBand?.let { "($it)" } ?: ""}".trim(),
                        valueText = snapshot.wifiRssiDbm?.let { "$it dBm" }
                            ?: if (snapshot.wifiConnected) "Unavailable" else "Offline",
                        valueColor = qualityForegroundColor(wifiQuality),
                        leadingIcon = Icons.Filled.Wifi,
                        leadingIconTint = qualityForegroundColor(wifiQuality),
                        trailingBadge = {
                            InlineStatusIndicator(
                                label = if (snapshot.wifiConnected) wifiQuality.label else "Off",
                                dotColor = qualityForegroundColor(wifiQuality)
                            )
                        },
                        alwaysVisibleBottom = if (snapshot.wifiRssiDbm != null) {
                            {
                                SignalProgressBar(
                                    progress = rssiToProgress(snapshot.wifiRssiDbm, -95, -35),
                                    color = qualityForegroundColor(wifiQuality)
                                )
                            }
                        } else null,
                        testTag = "overview_open_wifi_card"
                    ) {
                        CompactDetailRow("Band", snapshot.wifiBand ?: "Unavailable")
                        CompactDetailRow("Signal Strength", snapshot.wifiRssiDbm?.let { "$it dBm" } ?: "Unavailable")
                        CompactDetailRow("Quality", if (snapshot.wifiConnected) wifiQuality.label else "Offline")
                        snapshot.wifiSsid?.let { CompactDetailRow("Network", it) }
                        snapshot.wifiChannel?.let { CompactDetailRow("Channel", "Ch $it") }
                        snapshot.wifiLinkSpeedMbps?.let { CompactDetailRow("Link Speed", "$it Mbps") }
                        snapshot.wifiStandard?.let { CompactDetailRow("Standard", it) }
                        snapshot.wifiSecurityType?.let { CompactDetailRow("Security", it) }
                        snapshot.localIpv4?.let { CompactDetailRow("Local IP", it) }
                        snapshot.gatewayAddress?.let { CompactDetailRow("Gateway", it) }
                        wifiUpdatedMillis?.let { CompactDetailRow("Updated", formatTimestamp(it)) }
                        CompactDetailRow("Source", "Android Wi-Fi API")
                        OutlinedButton(
                            onClick = onOpenWifi,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("overview_wifi_open_analyzer_btn")
                        ) {
                            Text("Open Wi-Fi Analyzer")
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Cellular collapsible row (default collapsed — no API/timestamp clutter)
                    ExpandableRow(
                        title = "Cellular",
                        valueText = snapshot.primaryCellularDbm?.let { "$it dBm" }
                            ?: snapshot.cellularState.label,
                        valueColor = qualityForegroundColor(mobileQuality),
                        leadingIcon = Icons.Filled.SignalCellularAlt,
                        leadingIconTint = qualityForegroundColor(mobileQuality),
                        trailingBadge = {
                            InlineStatusIndicator(
                                label = mobileQuality.label,
                                dotColor = qualityForegroundColor(mobileQuality)
                            )
                        },
                        alwaysVisibleBottom = if (snapshot.primaryCellularDbm != null) {
                            {
                                SignalProgressBar(
                                    progress = rssiToProgress(snapshot.primaryCellularDbm, -120, -60),
                                    color = qualityForegroundColor(mobileQuality)
                                )
                            }
                        } else null,
                        testTag = "overview_open_mobile_card"
                    ) {
                        CompactDetailRow("Network Type", snapshot.cellularType ?: "Unavailable")
                        CompactDetailRow("Signal Strength", snapshot.primaryCellularDbm?.let { "$it dBm" } ?: "Unavailable")
                        CompactDetailRow("Quality", mobileQuality.label)
                        snapshot.cellularCarrier?.let { CompactDetailRow("Operator", it) }
                        CompactDetailRow("Service State", snapshot.cellularServiceStateLabel)
                        snapshot.cellularIsRoaming?.let { CompactDetailRow("Roaming", if (it) "Yes" else "Home") }
                        snapshot.cellularSimSlot?.let { CompactDetailRow("SIM Slot", "SIM $it") }
                        cellularUpdatedMillis?.let { CompactDetailRow("Updated", formatTimestamp(it)) }
                        CompactDetailRow("Source", "Telephony API")
                        OutlinedButton(
                            onClick = onOpenMobile,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("overview_mobile_open_analyzer_btn")
                        ) {
                            Text("Open Cellular Analyzer")
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Home Screen Widgets shortcut row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenWidgets)
                            .padding(vertical = 8.dp)
                            .testTag("overview_open_widgets_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Widgets,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Home Screen Widgets",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = "Add home screen widgets",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (bestPlace != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenPlaces)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Top saved place",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val metricStr = bestPlace.bestDownloadMbps?.let { formatSpeedWithUnit(it, speedUnit) }
                                    ?: bestPlace.bestWifiRssiDbm?.let { "$it dBm" }
                                    ?: "${bestPlace.measurements.size} test(s)"
                                Text(
                                    text = "${bestPlace.place.name} • $metricStr",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            }

            // 5. Rolling 10-Minute Signal Fluctuation Graph (collapsed by default)
            item {
                ExpandableInfoCard(
                    title = "Signal Fluctuation",
                    valueText = "10 min",
                    headerTestTag = "overview_live_signal_chart_card"
                ) {
                    SignalFluctuation10MinChart(
                        points = signalHistory10Min,
                        nowMillis = effectiveNowMillis
                    )
                }
            }

            // 6. Active Speed-Test Results Chart & Timestamps (collapsed by default)
            item {
                ExpandableInfoCard(
                    title = "Speed Test Details",
                    valueText = speedUpdatedMillis?.let { formatTimestamp(it) },
                    headerTestTag = "overview_live_graph_card"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FreshnessBadge(
                            lastUpdatedMillis = speedUpdatedMillis,
                            isStale = freshnessPolicy.isActiveSpeedStale(speedUpdatedMillis, nowMillis)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ChartLegendDot("Down", MaterialTheme.colorScheme.secondary)
                            ChartLegendDot("Up", HanThemeExtras.semanticColors.success)
                            ChartLegendDot("Fail", HanThemeExtras.semanticColors.error)
                        }
                    }
                    ActiveSpeedPointsChart(points = recentLivePoints)
                }
            }

            // 7. Recent Saved Measurements (collapsed by default)
            item {
                ExpandableInfoCard(
                    title = "Recent Measurements",
                    valueText = if (recentHistory.isEmpty()) "0" else "${recentHistory.size}",
                    headerTestTag = "overview_recent_tests_card"
                ) {
                    if (recentHistory.isEmpty()) {
                        Text(
                            text = "No Measurements Yet",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        recentHistory.take(4).forEachIndexed { idx, entry ->
                            if (idx > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.placeName,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${entry.transport.label} • ${formatTimestamp(entry.capturedAtMillis)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = entry.downloadMbps?.let { formatSpeedWithUnit(it, speedUnit) }
                                            ?: entry.wifiRssiDbm?.let { "$it dBm" }
                                            ?: "Snapshot",
                                        style = HanMonoStyles.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val sub = buildList {
                                        entry.uploadMbps?.let { add("${formatSpeedValue(it, speedUnit)} up") }
                                        entry.pingMs?.let { add("${String.format(Locale.US, "%.0f", it)} ms") }
                                    }.joinToString(" • ")
                                    if (sub.isNotEmpty()) {
                                        Text(
                                            text = sub,
                                            style = HanMonoStyles.Small,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        TextButton(
                            onClick = onOpenHistory,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("View All History", color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }

            // 8. Subtle Company Footer
            item {
                HanCompanyFooter()
            }
        }
    }

    if (showDataUseConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDataUseConfirmDialog = false },
            title = { Text("Active Speed Test Data-Use Notice") },
            text = {
                Text(
                    "Your current connection is ${if (snapshot.transport == NetworkTransport.CELLULAR) "mobile data" else "metered"}. Running an active speed test transfers real HTTPS download and upload payloads and consumes data. Continue?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDataUseConfirmDialog = false
                        onStartSpeedTest()
                    }
                ) {
                    Text("Run Speed Test")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDataUseConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SpeedStatCard(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    compactValue: Boolean = false,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = if (compactValue) HanMonoStyles.Medium else HanMonoStyles.Large,
                color = valueColor
            )
            if (unit.isNotEmpty()) {
                Text(
                    text = unit,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ChartLegendDot(
    label: String,
    color: androidx.compose.ui.graphics.Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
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
