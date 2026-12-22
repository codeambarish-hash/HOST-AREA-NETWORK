package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.alerts.AlertCategory
import com.example.alerts.AlertRuleSettings
import com.example.alerts.AlertSensitivity
import com.example.alerts.Phase7AlertsUiState
import com.example.alerts.QuietHoursEvaluator
import com.example.alerts.WidgetDisplayPreferences
import com.example.ui.components.EmptyAlertsCard
import com.example.ui.components.FeedbackType
import com.example.ui.components.HanCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.HomeScreenWidgetsCard
import com.example.ui.components.NetworkAlertCard
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartAlertsScreen(
    uiState: Phase7AlertsUiState,
    onRunAlertCheckNow: () -> Unit,
    onUpdateRules: ((AlertRuleSettings) -> AlertRuleSettings) -> Unit,
    onUpdateWidgetPrefs: ((WidgetDisplayPreferences) -> WidgetDisplayPreferences) -> Unit,
    onResolveAlert: (Long) -> Unit,
    onDeleteAlert: (Long) -> Unit,
    onClearAlertHistory: () -> Unit,
    onSelectHistoryCategory: (AlertCategory?) -> Unit,
    onToggleShowOnlyActive: (Boolean) -> Unit,
    onRefreshWidgetsNow: () -> Unit,
    onPermissionResult: (Boolean) -> Unit,
    onShowFeedback: (String, FeedbackType) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onPermissionResult(granted)
        onShowFeedback(
            if (granted) "Notifications enabled" else "Permission denied",
            if (granted) FeedbackType.SUCCESS else FeedbackType.WARNING
        )
    }

    val tabs = listOf("Overview", "History", "Rules", "Widgets")
    val rules = uiState.rules

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title, maxLines = 1) },
                        modifier = Modifier.testTag("alerts_tab_${title.lowercase(Locale.US)}")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        if (!uiState.hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            item {
                                HanCard(modifier = Modifier.testTag("alerts_permission_card")) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.NotificationsOff,
                                            contentDescription = null,
                                            tint = HanThemeExtras.semanticColors.warning
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "Notification permission needed",
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                            )
                                            Text(
                                                "Allow notifications so HAN can alert you when internet drops or recovers in the background.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("alerts_request_permission_btn")
                                    ) {
                                        Text("Allow Notifications")
                                    }
                                }
                            }
                        }

                        // Summary & Monitoring Controls card
                        item {
                            HanCard(modifier = Modifier.testTag("alerts_overview_status_card")) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (rules.alertsMasterEnabled) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                                            contentDescription = null,
                                            tint = if (uiState.activeAlerts.isNotEmpty()) MaterialTheme.colorScheme.error else HanThemeExtras.semanticColors.success
                                        )
                                        Column {
                                            Text(
                                                text = if (uiState.activeAlerts.isEmpty()) "All Clear" else "${uiState.activeAlerts.size} Active Alert(s)",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                            )
                                            Text(
                                                text = when {
                                                    rules.monitoringPaused -> "Background monitoring paused"
                                                    rules.backgroundMonitoringEnabled && rules.batteryConsciousMode ->
                                                        "Battery-conscious checks every ${rules.backgroundCheckIntervalMinutes} min"
                                                    rules.backgroundMonitoringEnabled ->
                                                        if (uiState.isBackgroundServiceRunning) "Continuous foreground service active" else "Background monitoring enabled"
                                                    else -> "Background monitoring off (foreground only)"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (uiState.isQuietHoursActiveNow) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
                                    ) {
                                        Text(
                                            text = if (uiState.isQuietHoursActiveNow) "Quiet Hours" else rules.sensitivity.label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (uiState.isQuietHoursActiveNow) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                uiState.lastBackgroundCheckMillis?.takeIf { it > 0L }?.let { ts ->
                                    Text(
                                        text = "Last check: ${formatShortTime(ts)}",
                                        style = HanMonoStyles.Small,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onRunAlertCheckNow,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("alerts_check_now_btn")
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text("Check Now")
                                    }
                                    OutlinedButton(
                                        onClick = { onUpdateRules { it.copy(monitoringPaused = !it.monitoringPaused) } },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("alerts_pause_resume_btn")
                                    ) {
                                        Icon(
                                            if (rules.monitoringPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text(if (rules.monitoringPaused) "Resume" else "Pause")
                                    }
                                }
                            }
                        }

                        // Quick links to Rules / Widgets
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { selectedTab = 2 },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("alerts_open_rules_shortcut")
                                ) {
                                    Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Alert Rules")
                                }
                                OutlinedButton(
                                    onClick = { selectedTab = 3 },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("alerts_open_widgets_shortcut")
                                ) {
                                    Icon(Icons.Filled.Widgets, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Widgets")
                                }
                            }
                        }

                        if (uiState.activeAlerts.isEmpty()) {
                            item {
                                EmptyAlertsCard(
                                    title = "No ongoing network alerts",
                                    subtitle = "HAN evaluates real connectivity, signal, DNS, latency, and drop history locally without fabricated alarms."
                                )
                            }
                        } else {
                            items(uiState.activeAlerts, key = { "active_${it.id}" }) { alert ->
                                NetworkAlertCard(
                                    alert = alert,
                                    onResolve = onResolveAlert,
                                    onDelete = onDeleteAlert
                                )
                            }
                        }
                    }

                    1 -> {
                        // History filters
                        item {
                            HanCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Alert & Notification History",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    TextButton(
                                        onClick = { showClearConfirm = true },
                                        enabled = uiState.alertHistory.isNotEmpty(),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("alerts_clear_history_btn")
                                    ) {
                                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.size(4.dp))
                                        Text("Clear")
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = uiState.selectedHistoryCategory == null && !uiState.showOnlyActiveInHistory,
                                        onClick = {
                                            onSelectHistoryCategory(null)
                                            onToggleShowOnlyActive(false)
                                        },
                                        label = { Text("All") },
                                        modifier = Modifier.testTag("alerts_filter_all")
                                    )
                                    FilterChip(
                                        selected = uiState.showOnlyActiveInHistory,
                                        onClick = { onToggleShowOnlyActive(!uiState.showOnlyActiveInHistory) },
                                        label = { Text("Active only") },
                                        modifier = Modifier.testTag("alerts_filter_active")
                                    )
                                    AlertCategory.entries.forEach { cat ->
                                        FilterChip(
                                            selected = uiState.selectedHistoryCategory == cat,
                                            onClick = {
                                                onSelectHistoryCategory(if (uiState.selectedHistoryCategory == cat) null else cat)
                                            },
                                            label = { Text(cat.label) },
                                            modifier = Modifier.testTag("alerts_filter_${cat.storageKey.lowercase(Locale.US)}")
                                        )
                                    }
                                }
                            }
                        }

                        val filtered = uiState.alertHistory.filter { row ->
                            val matchesCat = uiState.selectedHistoryCategory == null || row.category == uiState.selectedHistoryCategory.storageKey
                            val matchesActive = !uiState.showOnlyActiveInHistory || row.status == "ACTIVE"
                            matchesCat && matchesActive
                        }

                        if (filtered.isEmpty()) {
                            item {
                                EmptyAlertsCard(
                                    title = "No matching alerts recorded",
                                    subtitle = "Detected network problems, recoveries, and quiet-hours suppressed events will appear here."
                                )
                            }
                        } else {
                            items(filtered, key = { "hist_${it.id}" }) { alert ->
                                NetworkAlertCard(
                                    alert = alert,
                                    onResolve = if (alert.status == "ACTIVE") onResolveAlert else null,
                                    onDelete = onDeleteAlert
                                )
                            }
                        }
                    }

                    2 -> {
                        // Alert Rules, Quiet Hours & Background Monitoring Settings
                        item {
                            HanCard(modifier = Modifier.testTag("alerts_rules_master_card")) {
                                SettingSwitchRow(
                                    title = "Smart Alerts Enabled",
                                    subtitle = "Master switch for all local network alerts",
                                    checked = rules.alertsMasterEnabled,
                                    testTag = "alerts_master_switch",
                                    onCheckedChange = { enabled -> onUpdateRules { it.copy(alertsMasterEnabled = enabled) } }
                                )
                                HorizontalDivider()
                                Text("Alert Sensitivity", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AlertSensitivity.entries.forEach { level ->
                                        FilterChip(
                                            selected = rules.sensitivity == level,
                                            onClick = { onUpdateRules { it.copy(sensitivity = level) } },
                                            label = { Text(level.label) },
                                            modifier = Modifier.testTag("alerts_sensitivity_${level.storageKey.lowercase(Locale.US)}")
                                        )
                                    }
                                }
                                Text(
                                    text = "Weak Wi-Fi ≤ ${rules.sensitivity.weakWifiThresholdDbm} dBm • High latency ≥ ${rules.sensitivity.highLatencyMs.toInt()} ms • Drops ≥ ${rules.sensitivity.dropCountThreshold}",
                                    style = HanMonoStyles.Small,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                HorizontalDivider()
                                Text("Minimum Issue Duration", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(0, 10, 30, 60, 120).forEach { sec ->
                                        FilterChip(
                                            selected = rules.minIssueDurationSec == sec,
                                            onClick = { onUpdateRules { it.copy(minIssueDurationSec = sec) } },
                                            label = { Text(if (sec == 0) "Instant" else "${sec}s") },
                                            modifier = Modifier.testTag("alerts_duration_$sec")
                                        )
                                    }
                                }
                                Text("Alert Cooldown", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(5, 10, 15, 30, 60).forEach { min ->
                                        FilterChip(
                                            selected = rules.cooldownMinutes == min,
                                            onClick = { onUpdateRules { it.copy(cooldownMinutes = min) } },
                                            label = { Text("${min}m") },
                                            modifier = Modifier.testTag("alerts_cooldown_$min")
                                        )
                                    }
                                }
                            }
                        }

                        // Categories & Network Types
                        item {
                            HanCard(modifier = Modifier.testTag("alerts_categories_card")) {
                                Text("Alert Categories", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                                AlertCategory.entries.forEach { cat ->
                                    val enabled = cat in rules.enabledCategories
                                    SettingSwitchRow(
                                        title = cat.label,
                                        subtitle = cat.description,
                                        checked = enabled,
                                        testTag = "alerts_cat_${cat.storageKey.lowercase(Locale.US)}",
                                        onCheckedChange = { checked ->
                                            onUpdateRules { current ->
                                                val nextSet = if (checked) current.enabledCategories + cat else current.enabledCategories - cat
                                                current.copy(enabledCategories = nextSet)
                                            }
                                        }
                                    )
                                }
                                HorizontalDivider()
                                Text("Monitored Network Types", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = rules.monitorWifi,
                                        onClick = { onUpdateRules { it.copy(monitorWifi = !it.monitorWifi) } },
                                        label = { Text("Wi-Fi") },
                                        modifier = Modifier.testTag("alerts_mon_wifi")
                                    )
                                    FilterChip(
                                        selected = rules.monitorMobile,
                                        onClick = { onUpdateRules { it.copy(monitorMobile = !it.monitorMobile) } },
                                        label = { Text("Mobile") },
                                        modifier = Modifier.testTag("alerts_mon_mobile")
                                    )
                                    FilterChip(
                                        selected = rules.monitorEthernet,
                                        onClick = { onUpdateRules { it.copy(monitorEthernet = !it.monitorEthernet) } },
                                        label = { Text("Ethernet") },
                                        modifier = Modifier.testTag("alerts_mon_ethernet")
                                    )
                                }
                            }
                        }

                        // Notification Delivery & Quiet Hours
                        item {
                            HanCard(modifier = Modifier.testTag("alerts_quiet_hours_card")) {
                                Text("Delivery & Quiet Hours", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                                SettingSwitchRow(
                                    title = "Sound",
                                    subtitle = "Play alert tone for new issues",
                                    checked = rules.soundEnabled,
                                    testTag = "alerts_sound_switch",
                                    onCheckedChange = { v -> onUpdateRules { it.copy(soundEnabled = v) } }
                                )
                                SettingSwitchRow(
                                    title = "Vibration",
                                    subtitle = "Vibrate on alert notifications",
                                    checked = rules.vibrationEnabled,
                                    testTag = "alerts_vibration_switch",
                                    onCheckedChange = { v -> onUpdateRules { it.copy(vibrationEnabled = v) } }
                                )
                                SettingSwitchRow(
                                    title = "Show Details on Lock Screen",
                                    subtitle = "Turn off to keep alert details private",
                                    checked = rules.lockScreenPublic,
                                    testTag = "alerts_lockscreen_switch",
                                    onCheckedChange = { v -> onUpdateRules { it.copy(lockScreenPublic = v) } }
                                )
                                HorizontalDivider()
                                SettingSwitchRow(
                                    title = "Quiet Hours",
                                    subtitle = "Suppress notifications from ${QuietHoursEvaluator.formatTime(rules.quietStartHour, rules.quietStartMinute)} to ${QuietHoursEvaluator.formatTime(rules.quietEndHour, rules.quietEndMinute)} (monitoring stays active)",
                                    checked = rules.quietHoursEnabled,
                                    testTag = "alerts_quiet_switch",
                                    onCheckedChange = { v -> onUpdateRules { it.copy(quietHoursEnabled = v) } }
                                )
                                if (rules.quietHoursEnabled) {
                                    Text("Start Time", style = MaterialTheme.typography.labelLarge)
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(21, 22, 23, 0).forEach { hr ->
                                            FilterChip(
                                                selected = rules.quietStartHour == hr,
                                                onClick = { onUpdateRules { it.copy(quietStartHour = hr, quietStartMinute = 0) } },
                                                label = { Text(QuietHoursEvaluator.formatTime(hr, 0)) },
                                                modifier = Modifier.testTag("quiet_start_$hr")
                                            )
                                        }
                                    }
                                    Text("End Time", style = MaterialTheme.typography.labelLarge)
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(6, 7, 8, 9).forEach { hr ->
                                            FilterChip(
                                                selected = rules.quietEndHour == hr,
                                                onClick = { onUpdateRules { it.copy(quietEndHour = hr, quietEndMinute = 0) } },
                                                label = { Text(QuietHoursEvaluator.formatTime(hr, 0)) },
                                                modifier = Modifier.testTag("quiet_end_$hr")
                                            )
                                        }
                                    }
                                    SettingSwitchRow(
                                        title = "Allow Critical Alerts",
                                        subtitle = "Notify for internet-down events even during quiet hours",
                                        checked = rules.allowCriticalDuringQuietHours,
                                        testTag = "quiet_allow_critical_switch",
                                        onCheckedChange = { v -> onUpdateRules { it.copy(allowCriticalDuringQuietHours = v) } }
                                    )
                                }
                            }
                        }

                        // Background Monitoring Settings
                        item {
                            HanCard(modifier = Modifier.testTag("alerts_bg_monitoring_card")) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Filled.BatterySaver, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                    Text("Background Monitoring", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                                }
                                SettingSwitchRow(
                                    title = "Monitor in Background",
                                    subtitle = "Run scheduled alert checks when HAN is closed (restored after reboot if enabled)",
                                    checked = rules.backgroundMonitoringEnabled,
                                    testTag = "bg_monitoring_switch",
                                    onCheckedChange = { v -> onUpdateRules { it.copy(backgroundMonitoringEnabled = v) } }
                                )
                                SettingSwitchRow(
                                    title = "Battery-Conscious Mode",
                                    subtitle = "Use WorkManager periodic checks instead of a persistent foreground service",
                                    checked = rules.batteryConsciousMode,
                                    testTag = "bg_battery_conscious_switch",
                                    onCheckedChange = { v -> onUpdateRules { it.copy(batteryConsciousMode = v) } }
                                )
                                Text("Check Interval (WorkManager)", style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(15, 30, 60).forEach { min ->
                                        FilterChip(
                                            selected = rules.backgroundCheckIntervalMinutes == min,
                                            onClick = { onUpdateRules { it.copy(backgroundCheckIntervalMinutes = min) } },
                                            label = { Text("${min} min") },
                                            modifier = Modifier.testTag("bg_interval_$min")
                                        )
                                    }
                                }
                                Text(
                                    text = "Android battery optimization and manufacturer policies may delay background execution.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    3 -> {
                        // Widget Configuration & Preview Tab
                        item {
                            HanCard(modifier = Modifier.testTag("alerts_widget_config_card")) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Widget Display Preferences",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        Text(
                                            "Android widgets refresh via WorkManager or taps (not 1-second polling) to save battery.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onRefreshWidgetsNow,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("widget_refresh_all_btn")
                                    ) {
                                        Text("Refresh")
                                    }
                                }
                                SettingSwitchRow(
                                    title = "Label Traffic Source",
                                    subtitle = "Explicitly distinguish \"Device traffic\" from \"Speed test\" averages",
                                    checked = uiState.widgetPrefs.showTrafficSourceLabel,
                                    testTag = "widget_pref_source_label",
                                    onCheckedChange = { v -> onUpdateWidgetPrefs { it.copy(showTrafficSourceLabel = v) } }
                                )
                                SettingSwitchRow(
                                    title = "Show Upload on Speedometer",
                                    subtitle = "Display secondary upload rate below the circular gauge",
                                    checked = uiState.widgetPrefs.showUploadOnSpeedometer,
                                    testTag = "widget_pref_speedo_upload",
                                    onCheckedChange = { v -> onUpdateWidgetPrefs { it.copy(showUploadOnSpeedometer = v) } }
                                )
                                SettingSwitchRow(
                                    title = "Show Signal on Compact Widget",
                                    subtitle = "Display dBm signal instead of network name on 3×1 widget",
                                    checked = uiState.widgetPrefs.showSignalOnCompact,
                                    testTag = "widget_pref_compact_signal",
                                    onCheckedChange = { v -> onUpdateWidgetPrefs { it.copy(showSignalOnCompact = v) } }
                                )
                                SettingSwitchRow(
                                    title = "Show Timestamp on Compact Widget",
                                    subtitle = "Always show last updated time on compact widget",
                                    checked = uiState.widgetPrefs.showTimestampOnCompact,
                                    testTag = "widget_pref_compact_ts",
                                    onCheckedChange = { v -> onUpdateWidgetPrefs { it.copy(showTimestampOnCompact = v) } }
                                )
                            }
                        }

                        item {
                            HomeScreenWidgetsCard(onShowFeedback = onShowFeedback)
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    HanCompanyFooter()
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null) },
            title = { Text("Clear alert history?") },
            text = { Text("This deletes all saved alert and notification records from local Room storage. Other monitoring data is preserved.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAlertHistory()
                    },
                    modifier = Modifier.testTag("alerts_clear_confirm_btn")
                ) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

private fun formatShortTime(millis: Long): String {
    return SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(millis))
}
