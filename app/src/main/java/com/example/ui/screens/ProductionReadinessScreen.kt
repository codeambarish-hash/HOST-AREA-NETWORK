package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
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
import com.example.production.AuditStatus
import com.example.production.Phase10ProductionUiState
import com.example.production.RetentionSettings
import com.example.production.RetentionWindow
import com.example.ui.components.HanCard
import com.example.ui.components.KeyValueMetricRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductionReadinessScreen(
    state: Phase10ProductionUiState,
    onUpdateRetention: ((RetentionSettings) -> RetentionSettings) -> Unit,
    onRefreshAll: () -> Unit,
    onApplyRecommendedBatteryIntervals: () -> Unit,
    onRunDbIntegrityCheck: () -> Unit,
    onCleanupExpiredData: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showCleanupConfirm by remember { mutableStateOf(false) }

    val tabs = listOf("Security", "Battery", "Data", "Audit")

    if (showCleanupConfirm) {
        AlertDialog(
            onDismissRequest = { showCleanupConfirm = false },
            title = { Text("Clean Expired Records?") },
            text = {
                Text(
                    "This deletes time-series monitoring, signal, alert, usage, and health report rows older than ${state.retentionSettings.retentionWindow.label}. Saved Locations and Floor Plans are preserved."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCleanupConfirm = false
                        onCleanupExpiredData()
                    },
                    modifier = Modifier.testTag("confirm_cleanup_expired_data")
                ) {
                    Text("Clean Now", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCleanupConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(title, maxLines = 1) },
                    modifier = Modifier.testTag("production_tab_${title.lowercase(Locale.US)}")
                )
            }
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 960.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        // Security & Privacy Tab
                        item {
                            HanCard(modifier = Modifier.testTag("security_overview_card")) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Security,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Security & Privacy Posture",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        val passed = state.securityChecks.count { it.passed }
                                        Text(
                                            text = "$passed / ${state.securityChecks.size} checks passed",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onRefreshAll,
                                        modifier = Modifier.testTag("security_recheck_button")
                                    ) {
                                        Text("Recheck")
                                    }
                                }
                            }
                        }

                        items(state.securityChecks, key = { it.id }) { check ->
                            HanCard(modifier = Modifier.testTag("security_check_${check.id}")) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (check.passed) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = if (check.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = check.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = check.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            HanCard(modifier = Modifier.testTag("privacy_controls_card")) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Redact identifiers on export",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "Masks IP addresses and MAC/BSSID values when exporting diagnostic reports.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = state.retentionSettings.redactIdentifiersOnExport,
                                        onCheckedChange = { checked ->
                                            onUpdateRetention { it.copy(redactIdentifiersOnExport = checked) }
                                        },
                                        modifier = Modifier.testTag("toggle_redact_exports")
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        // Battery Optimization Tab
                        val bat = state.batteryStatus
                        item {
                            HanCard(modifier = Modifier.testTag("battery_status_card")) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.BatterySaver,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Adaptive Battery Policy",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                KeyValueMetricRow(
                                    "Battery Level",
                                    bat.batteryPercent?.let { "$it%" } ?: "Unavailable"
                                )
                                KeyValueMetricRow("Charging", if (bat.isCharging) "Yes" else "No")
                                KeyValueMetricRow("Android Battery Saver", if (bat.isPowerSaveMode) "Active" else "Off")
                                KeyValueMetricRow("Recommended Profile", bat.modeLabel)
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                KeyValueMetricRow("Foreground Interval", "${bat.recommendedForegroundSec}s")
                                KeyValueMetricRow("Background Interval", "${bat.recommendedBackgroundSec}s")
                                KeyValueMetricRow("Periodic Check", "${bat.recommendedWorkIntervalMin}m")
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = bat.explanation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = onApplyRecommendedBatteryIntervals,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("apply_battery_intervals_button")
                                ) {
                                    Text("Apply Recommended Intervals")
                                }
                            }
                        }

                        item {
                            HanCard(modifier = Modifier.testTag("battery_preferences_card")) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Adaptive battery throttling",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "Automatically stretch recommended intervals when battery is low or Battery Saver is on.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = state.retentionSettings.adaptiveBatteryEnabled,
                                        onCheckedChange = { checked ->
                                            onUpdateRetention { it.copy(adaptiveBatteryEnabled = checked) }
                                        },
                                        modifier = Modifier.testTag("toggle_adaptive_battery")
                                    )
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Pause heavy probes on low battery",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "Avoids intensive active probes when unplugged below 15%.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = state.retentionSettings.pauseHeavyProbesOnLowBattery,
                                        onCheckedChange = { checked ->
                                            onUpdateRetention { it.copy(pauseHeavyProbesOnLowBattery = checked) }
                                        },
                                        modifier = Modifier.testTag("toggle_pause_heavy_low_battery")
                                    )
                                }
                            }
                        }
                    }

                    2 -> {
                        // Data Retention & Integrity Tab
                        val db = state.dbReport
                        val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
                        item {
                            HanCard(modifier = Modifier.testTag("retention_policy_card")) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Storage,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Historical Data Retention",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    RetentionWindow.entries.forEach { window ->
                                        FilterChip(
                                            selected = state.retentionSettings.retentionWindow == window,
                                            onClick = {
                                                onUpdateRetention { it.copy(retentionWindow = window) }
                                            },
                                            label = { Text(window.label) },
                                            modifier = Modifier.testTag("retention_chip_${window.name.lowercase(Locale.US)}")
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Auto-cleanup expired rows",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "When off, HAN never removes history without your confirmation.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = state.retentionSettings.autoCleanupEnabled,
                                        onCheckedChange = { checked ->
                                            onUpdateRetention { it.copy(autoCleanupEnabled = checked) }
                                        },
                                        modifier = Modifier.testTag("toggle_auto_cleanup")
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onRunDbIntegrityCheck,
                                        enabled = !state.isCheckingDb,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("run_db_integrity_button")
                                    ) {
                                        Text(if (state.isCheckingDb) "Checking…" else "Check DB")
                                    }
                                    Button(
                                        onClick = { showCleanupConfirm = true },
                                        enabled = !state.isCleaningDb && state.retentionSettings.retentionWindow.days != null,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("cleanup_expired_data_button")
                                    ) {
                                        Icon(Icons.Filled.CleaningServices, contentDescription = null)
                                        Text(
                                            text = if (state.isCleaningDb) "Cleaning…" else "Clean Old",
                                            modifier = Modifier.padding(start = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            HanCard(modifier = Modifier.testTag("db_integrity_card")) {
                                Text(
                                    text = "Room Database Consistency (v10)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(6.dp))
                                KeyValueMetricRow("Integrity Status", db.integrityMessage)
                                KeyValueMetricRow("Total Tracked Rows", "${db.totalRows}")
                                db.lastCleanupMillis?.let {
                                    KeyValueMetricRow(
                                        "Last Cleanup",
                                        "${fmt.format(Date(it))} (${db.lastDeletedCount} removed)"
                                    )
                                }
                                db.checkedAtMillis?.let {
                                    KeyValueMetricRow("Checked At", fmt.format(Date(it)))
                                }
                                if (db.tableStats.isNotEmpty()) {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                    db.tableStats.forEach { t ->
                                        KeyValueMetricRow(t.displayName, "${t.rowCount} rows")
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        // Final Quality Audit & About Tab
                        item {
                            HanCard(modifier = Modifier.testTag("about_han_card")) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "About HAN — Host Area Network",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                KeyValueMetricRow("Version", "${state.appVersionName} (code ${state.appVersionCode})")
                                KeyValueMetricRow("Architecture", "Local-first • API-key-free • Offline Room v10")
                                KeyValueMetricRow("Platform Scope", "Android (Kotlin & Jetpack Compose)")
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Text(
                                    text = "Open-Source Libraries",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "AndroidX Core, Lifecycle, Navigation Compose, Jetpack Compose Material 3, Room, DataStore, WorkManager, Kotlin Coroutines (Apache 2.0).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Phase 1–10 Production Audit",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        items(state.phaseAudit, key = { "${it.phase}_${it.feature}" }) { entry ->
                            val (bg, fg, icon) = when (entry.status) {
                                AuditStatus.COMPLETED -> Triple(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.onPrimaryContainer,
                                    Icons.Filled.CheckCircle
                                )
                                AuditStatus.NEEDS_IMPROVEMENT -> Triple(
                                    MaterialTheme.colorScheme.tertiaryContainer,
                                    MaterialTheme.colorScheme.onTertiaryContainer,
                                    Icons.Filled.Warning
                                )
                                AuditStatus.NOT_SUPPORTED, AuditStatus.PENDING -> Triple(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                    Icons.Filled.Error
                                )
                            }
                            HanCard(modifier = Modifier.testTag("audit_entry_${entry.phase.replace(" ", "_").lowercase(Locale.US)}")) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(icon, contentDescription = null, tint = fg)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${entry.phase}: ${entry.feature}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = entry.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = bg
                                    ) {
                                        Text(
                                            text = entry.status.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = fg,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
