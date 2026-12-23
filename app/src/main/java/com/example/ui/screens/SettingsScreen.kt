package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.HanSettings
import com.example.data.local.SpeedUnit
import com.example.data.local.ThemeMode
import com.example.data.telemetry.MonitoringConfig
import com.example.overlay.OverlayUiSnapshot
import com.example.ui.components.BackgroundMonitoringToggleRow
import com.example.ui.components.FeedbackType
import com.example.ui.components.FloatingOverlayCard
import com.example.ui.components.HanCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.HomeScreenWidgetsCard
import com.example.ui.theme.HanThemeExtras
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    settings: HanSettings,
    placesCount: Int,
    measurementsCount: Int,
    onThemeModeChange: (ThemeMode) -> Unit,
    onUpdateMonitoringConfig: (MonitoringConfig) -> Unit,
    onAcceptDataUseAndEnableActive: () -> Unit,
    onSpeedUnitChange: (SpeedUnit) -> Unit,
    onShowUnavailableChange: (Boolean) -> Unit,
    onConfirmBeforeDeleteChange: (Boolean) -> Unit,
    onAllowOptionalGpsChange: (Boolean) -> Unit,
    onDefaultPingHostSave: (String) -> Unit,
    onBuildJsonExport: suspend () -> String,
    onBuildCsvExport: () -> String,
    onImportJson: (rawJson: String, replaceExisting: Boolean) -> Unit,
    onDeleteAllPlaces: (Boolean) -> Unit,
    onDeleteAllMeasurements: () -> Unit,
    onDeleteAllLocalData: () -> Unit,
    onResetSettings: () -> Unit,
    onShowFeedback: (String, FeedbackType) -> Unit,
    onToggleBackgroundMonitoring: (Boolean) -> Unit = {},
    onForegroundIntervalChange: (Int) -> Unit = {},
    onBackgroundIntervalChange: (Int) -> Unit = {},
    onNetworkAlertsChange: (Boolean) -> Unit = {},
    onNotificationPermissionDenied: () -> Unit = {},
    onOpenSmartAlerts: () -> Unit = {},
    onOpenDataUsage: () -> Unit = {},
    onOpenHealthAssistant: () -> Unit = {},
    onOpenProductionReadiness: () -> Unit = {},
    overlayState: OverlayUiSnapshot = OverlayUiSnapshot(),
    onToggleFloatingOverlay: (Boolean) -> Unit = {},
    onOpenOverlaySettings: () -> Unit = {},
    onStopOverlayMonitoring: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val monConfig = settings.monitoringConfig

    var hostInput by rememberSaveable(settings.defaultPingHost) {
        mutableStateOf(settings.defaultPingHost)
    }

    var pendingImportJson by remember { mutableStateOf<String?>(null) }
    var confirmDialogType by remember { mutableStateOf<String?>(null) }
    var showDataUseNoticeDialog by remember { mutableStateOf(false) }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = runCatching {
                    val json = onBuildJsonExport()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                            out.flush()
                        } ?: error("Export failed")
                    }
                }
                if (res.isSuccess) onShowFeedback("Export completed", FeedbackType.SUCCESS)
                else onShowFeedback("Export failed", FeedbackType.ERROR)
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = runCatching {
                    val csv = onBuildCsvExport()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                            out.flush()
                        } ?: error("Export failed")
                    }
                }
                if (res.isSuccess) onShowFeedback("Export completed", FeedbackType.SUCCESS)
                else onShowFeedback("Export failed", FeedbackType.ERROR)
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                            it.readText()
                        } ?: error("Invalid file")
                    }
                }
                raw.onSuccess { text ->
                    pendingImportJson = text
                }.onFailure {
                    onShowFeedback("Invalid file", FeedbackType.ERROR)
                }
            }
        }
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
            // Appearance
            item {
                HanCard {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Switch between crisp light surfaces and deep maritime slate dark mode.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                label = {
                                    Text(
                                        when (mode) {
                                            ThemeMode.SYSTEM -> "System"
                                            ThemeMode.LIGHT -> "Light"
                                            ThemeMode.DARK -> "Dark"
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Home Screen Widgets (one-tap native pinning)
            item {
                HomeScreenWidgetsCard(onShowFeedback = onShowFeedback)
            }

            // Phase 11 System-Level Floating Dynamic Island Overlay
            item {
                FloatingOverlayCard(
                    overlayState = overlayState,
                    onToggleOverlay = onToggleFloatingOverlay,
                    onOpenOverlaySettings = onOpenOverlaySettings,
                    onStopMonitoringAndHide = onStopOverlayMonitoring
                )
            }

            // Phase 7 Smart Alerts, Quiet Hours & Background Rules shortcut
            item {
                HanCard(modifier = Modifier.testTag("settings_smart_alerts_card")) {
                    Text("Smart Alerts & Background Monitoring", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Configure alert categories, sensitivity, quiet hours, notification history, and widget display preferences.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenSmartAlerts,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_open_smart_alerts_btn")
                    ) {
                        Text("Open Smart Alerts & Widget Settings")
                    }
                }
            }

            // Phase 8 Data Usage Analytics & Limits shortcut
            item {
                HanCard(modifier = Modifier.testTag("settings_data_usage_card")) {
                    Text("Data Usage Analytics & Limits", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Inspect daily, weekly, and monthly consumption, Wi-Fi vs mobile splits, usage patterns, and configurable threshold alerts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenDataUsage,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_open_data_usage_btn")
                    ) {
                        Text("Open Data Usage & Limits")
                    }
                }
            }

            // Phase 9 Network Health Assistant & Troubleshooting shortcut
            item {
                HanCard(modifier = Modifier.testTag("settings_health_assistant_card")) {
                    Text("Network Health Assistant", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Run a one-tap 7-step local diagnosis, view your 0–100 health score, follow troubleshooting guides, and compare saved reports.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenHealthAssistant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_open_health_assistant_btn")
                    ) {
                        Text("Open Health Assistant")
                    }
                }
            }

            // Phase 10 Security, Battery & Production Readiness shortcut
            item {
                HanCard(modifier = Modifier.testTag("settings_production_readiness_card")) {
                    Text("Security, Battery & Production Readiness", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Audit security posture, adaptive battery policy, data retention & integrity checks, app version, and Phase 1–10 status.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenProductionReadiness,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_open_production_readiness_btn")
                    ) {
                        Text("Open Production Readiness")
                    }
                }
            }

            // Spec Section 26: Live Monitoring & Data-Use Protection
            item {
                HanCard(modifier = Modifier.testTag("settings_live_monitoring_card")) {
                    Text("Live Monitoring & Data-Use Protection", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Passive monitoring reads Android Wi-Fi & cellular APIs without generating speed traffic. Scheduled active speed tests stay off until you explicitly opt in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = "Passive signal interval (min 2s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(2L to "2s", 5L to "5s", 10L to "10s", 30L to "30s").forEach { (sec, label) ->
                            FilterChip(
                                selected = monConfig.passiveSignalIntervalSeconds == sec,
                                onClick = {
                                    onUpdateMonitoringConfig(monConfig.copy(passiveSignalIntervalSeconds = sec))
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("passive_interval_$sec")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    BackgroundMonitoringToggleRow(
                        enabled = settings.backgroundMonitoringEnabled,
                        backgroundIntervalSec = settings.backgroundTrafficIntervalSec,
                        onToggle = onToggleBackgroundMonitoring,
                        onPermissionDenied = onNotificationPermissionDenied
                    )

                    Text(
                        text = "Foreground traffic sampling",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1 to "1s", 2 to "2s").forEach { (sec, label) ->
                            FilterChip(
                                selected = settings.foregroundTrafficIntervalSec == sec,
                                onClick = { onForegroundIntervalChange(sec) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("fg_traffic_interval_$sec")
                            )
                        }
                    }

                    Text(
                        text = "Background traffic sampling",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5 to "5s", 10 to "10s").forEach { (sec, label) ->
                            FilterChip(
                                selected = settings.backgroundTrafficIntervalSec == sec,
                                onClick = { onBackgroundIntervalChange(sec) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("bg_traffic_interval_$sec")
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = "Network status alerts",
                        subtitle = "Show concise alerts when connectivity drops, switches, or recovers.",
                        checked = settings.networkAlertsEnabled,
                        testTag = "toggle_network_alerts",
                        onCheckedChange = onNetworkAlertsChange
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsSwitchRow(
                        title = "Scheduled active speed monitoring",
                        subtitle = "Periodically runs real HTTPS transfers while monitoring is active. Consumes network data.",
                        checked = monConfig.activeSpeedMonitoringEnabled && monConfig.dataUseNoticeAccepted,
                        testTag = "toggle_active_speed_monitoring",
                        onCheckedChange = { enable ->
                            if (enable && !monConfig.dataUseNoticeAccepted) {
                                showDataUseNoticeDialog = true
                            } else {
                                onUpdateMonitoringConfig(monConfig.copy(activeSpeedMonitoringEnabled = enable))
                            }
                        }
                    )

                    Text(
                        text = "Active speed test interval (min 1m)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(1L to "1m", 5L to "5m", 15L to "15m", 30L to "30m", 60L to "60m").forEach { (min, label) ->
                            FilterChip(
                                selected = monConfig.activeTestIntervalMinutes == min,
                                onClick = {
                                    onUpdateMonitoringConfig(monConfig.copy(activeTestIntervalMinutes = min))
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("active_interval_$min")
                            )
                        }
                    }

                    Text(
                        text = "Active test duration cap (min 5s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5L to "5s", 10L to "10s", 15L to "15s").forEach { (sec, label) ->
                            FilterChip(
                                selected = monConfig.activeTestDurationSeconds == sec,
                                onClick = {
                                    onUpdateMonitoringConfig(monConfig.copy(activeTestDurationSeconds = sec))
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("active_duration_$sec")
                            )
                        }
                    }

                    Text(
                        text = "Live chart retention (10–500 points)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(60, 120, 250, 500).forEach { count ->
                            FilterChip(
                                selected = monConfig.retainLivePoints == count,
                                onClick = {
                                    onUpdateMonitoringConfig(monConfig.copy(retainLivePoints = count))
                                },
                                label = { Text("$count pts") },
                                modifier = Modifier.testTag("retain_points_$count")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsSwitchRow(
                        title = "Run ping & jitter probes",
                        subtitle = "Include TCP latency, jitter, and packet loss during speed tests.",
                        checked = monConfig.runPingTests,
                        testTag = "toggle_run_ping_tests",
                        onCheckedChange = {
                            onUpdateMonitoringConfig(monConfig.copy(runPingTests = it))
                        }
                    )
                    SettingsSwitchRow(
                        title = "Run download tests",
                        subtitle = "Measure real HTTPS download throughput during speed tests.",
                        checked = monConfig.runDownloadTests,
                        testTag = "toggle_run_download_tests",
                        onCheckedChange = {
                            onUpdateMonitoringConfig(monConfig.copy(runDownloadTests = it))
                        }
                    )
                    SettingsSwitchRow(
                        title = "Run upload tests",
                        subtitle = "Measure real HTTPS upload throughput during speed tests.",
                        checked = monConfig.runUploadTests,
                        testTag = "toggle_run_upload_tests",
                        onCheckedChange = {
                            onUpdateMonitoringConfig(monConfig.copy(runUploadTests = it))
                        }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsSwitchRow(
                        title = "Allow mobile data for active tests",
                        subtitle = "Off by default. Keeps scheduled speed tests restricted to Wi-Fi.",
                        checked = monConfig.allowMobileData,
                        testTag = "toggle_allow_mobile_data",
                        onCheckedChange = {
                            onUpdateMonitoringConfig(monConfig.copy(allowMobileData = it))
                        }
                    )
                    SettingsSwitchRow(
                        title = "Allow metered networks for active tests",
                        subtitle = "Off by default. Skips scheduled speed tests on metered links.",
                        checked = monConfig.allowMeteredNetwork,
                        testTag = "toggle_allow_metered_network",
                        onCheckedChange = {
                            onUpdateMonitoringConfig(monConfig.copy(allowMeteredNetwork = it))
                        }
                    )
                    SettingsSwitchRow(
                        title = "Pause active tests when screen is off",
                        subtitle = "Saves battery and avoids background throughput transfers.",
                        checked = monConfig.pauseWhenScreenIsOff,
                        testTag = "toggle_pause_screen_off",
                        onCheckedChange = {
                            onUpdateMonitoringConfig(monConfig.copy(pauseWhenScreenIsOff = it))
                        }
                    )
                    SettingsSwitchRow(
                        title = "Pause active tests when battery is low (≤${monConfig.lowBatteryThresholdPercent}%)",
                        subtitle = "Protects device battery when charge drops to or below threshold.",
                        checked = monConfig.pauseWhenBatteryIsLow,
                        testTag = "toggle_pause_low_battery",
                        onCheckedChange = {
                            onUpdateMonitoringConfig(monConfig.copy(pauseWhenBatteryIsLow = it))
                        }
                    )
                }
            }

            // Telemetry & Display Preferences
            item {
                HanCard {
                    Text("Telemetry & Display", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Speed display unit",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpeedUnit.entries.forEach { unit ->
                            FilterChip(
                                selected = settings.speedUnit == unit,
                                onClick = { onSpeedUnitChange(unit) },
                                label = { Text(unit.label) },
                                modifier = Modifier.testTag("speed_unit_${unit.name.lowercase()}")
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Show unavailable metric rows", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Explicitly display platform fields unavailable on this device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.showUnavailableMetrics,
                            onCheckedChange = onShowUnavailableChange,
                            modifier = Modifier.testTag("toggle_show_unavailable")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Confirm before deleting records", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Ask before removing individual measurement history entries.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.confirmBeforeDelete,
                            onCheckedChange = onConfirmBeforeDeleteChange,
                            modifier = Modifier.testTag("toggle_confirm_delete")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Allow optional GPS tagging", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Off by default. Manual place names never require GPS coordinates.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.allowOptionalGpsCapture,
                            onCheckedChange = onAllowOptionalGpsChange,
                            modifier = Modifier.testTag("toggle_optional_gps")
                        )
                    }
                }
            }

            // Default Diagnostic Target
            item {
                HanCard {
                    Text("Default Diagnostic Target", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = hostInput,
                            onValueChange = { hostInput = it },
                            label = { Text("Ping Host") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_ping_host_input")
                        )
                        Button(
                            onClick = { onDefaultPingHostSave(hostInput) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("settings_save_host_button")
                        ) {
                            Text("Save")
                        }
                    }
                }
            }

            // Local Export & Import (Spec Section 14)
            item {
                HanCard {
                    Text("Local Reports & Backup", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Export versioned JSON (full backup with unavailable metadata) or RFC-4180 CSV via Android Storage Access Framework — zero broad storage permissions required.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { exportJsonLauncher.launch("han-export.json") },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_json_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export JSON")
                        }
                        OutlinedButton(
                            onClick = { exportCsvLauncher.launch("han-measurements.csv") },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_csv_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export CSV")
                        }
                    }
                    OutlinedButton(
                        onClick = { importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("import_json_button")
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import JSON Backup")
                    }
                }
            }

            // Local-Only Storage & Deletion Controls (Spec Sections 2.4 & 18)
            item {
                HanCard {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = HanThemeExtras.semanticColors.success,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.local_storage_badge),
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "Stored in atomic versioned JSON files ($placesCount places, $measurementsCount measurements). No accounts, no cloud sync. Uninstalling the app may remove local data unless you export a backup first.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { confirmDialogType = "places" },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_delete_places_button")
                    ) {
                        Text("Delete All Saved Places ($placesCount)")
                    }

                    OutlinedButton(
                        onClick = { confirmDialogType = "measurements" },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_clear_history_button")
                    ) {
                        Text("Delete All Measurements ($measurementsCount)")
                    }

                    OutlinedButton(
                        onClick = { confirmDialogType = "reset_settings" },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_reset_button")
                    ) {
                        Text("Reset Settings to Defaults")
                    }

                    OutlinedButton(
                        onClick = { confirmDialogType = "all_data" },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_delete_all_data_button")
                    ) {
                        Text("Delete All Local Data", color = MaterialTheme.colorScheme.error)
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "HAN — Host Area Network v${BuildConfig.VERSION_NAME} • Know Your Network. Wherever You Are.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                HanCompanyFooter()
            }
        }
    }

    // Import Merge vs Replace dialog
    pendingImportJson?.let { raw ->
        AlertDialog(
            onDismissRequest = { pendingImportJson = null },
            title = { Text("Import HAN JSON Backup") },
            text = { Text("Choose whether to merge imported places and measurements with your existing local data, or replace all current local records.") },
            confirmButton = {
                TextButton(onClick = {
                    onImportJson(raw, false)
                    pendingImportJson = null
                }) {
                    Text("Merge")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        onImportJson(raw, true)
                        pendingImportJson = null
                    }) {
                        Text("Replace All", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { pendingImportJson = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    // Explicit deletion confirmation dialogs
    confirmDialogType?.let { type ->
        val (title, body, confirmLabel, action) = when (type) {
            "places" -> Quad(
                "Delete all saved places?",
                "This removes all $placesCount saved places and their associated measurements locally on this device.",
                "Delete Places",
                { onDeleteAllPlaces(true) }
            )
            "measurements" -> Quad(
                "Delete all measurements?",
                "This deletes all $measurementsCount recorded measurements locally. Your saved place names will remain.",
                "Delete Measurements",
                onDeleteAllMeasurements
            )
            "reset_settings" -> Quad(
                "Reset settings?",
                "Resets theme, refresh cadence, units, and default ping host back to defaults. Places and measurements are kept.",
                "Reset",
                onResetSettings
            )
            else -> Quad(
                "Delete all local data?",
                "This permanently deletes all $placesCount saved places and all $measurementsCount measurements on this device. Export JSON first if you want a backup.",
                "Delete Everything",
                onDeleteAllLocalData
            )
        }
        AlertDialog(
            onDismissRequest = { confirmDialogType = null },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                TextButton(onClick = {
                    action()
                    confirmDialogType = null
                }) {
                    Text(confirmLabel, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDialogType = null }) { Text("Cancel") }
            }
        )
    }

    if (showDataUseNoticeDialog) {
        AlertDialog(
            onDismissRequest = { showDataUseNoticeDialog = false },
            title = { Text("Enable Scheduled Active Speed Monitoring?") },
            text = {
                Text(
                    "Scheduled active speed monitoring runs real HTTPS download, upload, and latency transfers at your chosen interval (${monConfig.activeTestIntervalMinutes}m). This consumes network data and battery. Mobile data and metered networks remain blocked unless you separately opt in."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDataUseNoticeDialog = false
                        onAcceptDataUseAndEnableActive()
                    },
                    modifier = Modifier.testTag("confirm_data_use_notice_button")
                ) {
                    Text("Accept & Enable")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDataUseNoticeDialog = false }) {
                    Text("Keep Passive Only")
                }
            }
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
