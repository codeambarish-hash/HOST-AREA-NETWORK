package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.SpeedUnit
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SignalDiagnosticEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.data.telemetry.SignalQuality
import com.example.ui.components.CompactDetailRow
import com.example.ui.components.ExpandableRow
import com.example.ui.components.FeedbackType
import com.example.ui.components.HanCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.HanMetricTile
import com.example.ui.components.KeyValueMetricRow
import com.example.ui.components.SpeedTestPerformanceAnalyticsCard
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatSpeedValue
import com.example.ui.components.formatSpeedWithUnit
import com.example.ui.components.formatTimestampFull
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import com.example.ui.viewmodel.DateRangeFilter
import com.example.ui.viewmodel.HistoryCategoryFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestHistoryScreen(
    diagnostics: List<SignalDiagnosticEntity>,
    speedTests: List<SpeedTestEntity>,
    events: List<NetworkEventEntity>,
    totalRecordsCount: Int,
    searchQuery: String,
    dateRange: DateRangeFilter,
    customStartMillis: Long?,
    customEndMillis: Long?,
    categoryFilter: HistoryCategoryFilter,
    speedUnit: SpeedUnit,
    confirmBeforeDelete: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectDateRange: (DateRangeFilter) -> Unit,
    onSetCustomDateRange: (Long?, Long?) -> Unit,
    onSelectCategory: (HistoryCategoryFilter) -> Unit,
    onDeleteDiagnostic: (Long) -> Unit,
    onDeleteSpeedTest: (Long) -> Unit,
    onDeleteEvent: (Long) -> Unit,
    onClearAll: () -> Unit,
    onBuildJsonExport: suspend () -> String,
    onBuildCsvExport: suspend () -> String,
    onShowFeedback: (String, FeedbackType) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var inspectedDiagnostic by remember { mutableStateOf<SignalDiagnosticEntity?>(null) }
    var inspectedSpeedTest by remember { mutableStateOf<SpeedTestEntity?>(null) }
    var pendingDeleteAction by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var showCustomDateDialog by remember { mutableStateOf(false) }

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

    val showDiagnostics = categoryFilter == HistoryCategoryFilter.ALL ||
        categoryFilter == HistoryCategoryFilter.WIFI ||
        categoryFilter == HistoryCategoryFilter.MOBILE_DATA
    val showSpeedTests = categoryFilter == HistoryCategoryFilter.SPEED_TESTS ||
        categoryFilter == HistoryCategoryFilter.ALL
    val showEvents = categoryFilter == HistoryCategoryFilter.OPTIMIZATION_EVENTS ||
        categoryFilter == HistoryCategoryFilter.ALL

    val hasAnyVisible = (showDiagnostics && diagnostics.isNotEmpty()) ||
        (showSpeedTests && speedTests.isNotEmpty()) ||
        (showEvents && events.isNotEmpty())

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search SSID, operator, summary, or network…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search history") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("history_search_input")
                )
            }

            // 2. Date Range & Category Filter Chips (Today, Last 7 days, Last 30 days, Custom range, Wi-Fi, Mobile Data, Speed Tests, Optimization Events)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            DateRangeFilter.TODAY,
                            DateRangeFilter.LAST_7D,
                            DateRangeFilter.LAST_30D,
                            DateRangeFilter.CUSTOM,
                            DateRangeFilter.ALL_TIME
                        ).forEach { range ->
                            FilterChip(
                                selected = dateRange == range,
                                onClick = {
                                    if (range == DateRangeFilter.CUSTOM) {
                                        showCustomDateDialog = true
                                    } else {
                                        onSelectDateRange(range)
                                    }
                                },
                                leadingIcon = if (range == DateRangeFilter.CUSTOM) {
                                    { Icon(Icons.Filled.DateRange, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                label = {
                                    if (range == DateRangeFilter.CUSTOM && dateRange == DateRangeFilter.CUSTOM && customStartMillis != null) {
                                        Text("${formatShortDate(customStartMillis)} – ${formatShortDate(customEndMillis ?: customStartMillis)}")
                                    } else {
                                        Text(range.label)
                                    }
                                },
                                modifier = Modifier.testTag("history_range_${range.name.lowercase()}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistoryCategoryFilter.entries.forEach { cat ->
                            FilterChip(
                                selected = categoryFilter == cat,
                                onClick = { onSelectCategory(cat) },
                                label = { Text(cat.label) },
                                modifier = Modifier.testTag("history_cat_${cat.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // 3. Offline Summary + CSV/JSON Export + Delete All Bar
            item {
                val dlValues = diagnostics.mapNotNull { it.downloadSpeedMbps }
                val ulValues = diagnostics.mapNotNull { it.uploadSpeedMbps }
                val pingValues = diagnostics.mapNotNull { it.pingMs }
                HanCard(modifier = Modifier.testTag("history_summary_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "History ($totalRecordsCount)",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (totalRecordsCount > 0) {
                            TextButton(
                                onClick = { showClearAllDialog = true },
                                modifier = Modifier.testTag("clear_history_button")
                            ) {
                                Text("Delete All", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HanMetricTile(modifier = Modifier.weight(1f)) {
                            Text("Avg Down", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = dlValues.takeIf { it.isNotEmpty() }?.average()?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—",
                                style = HanMonoStyles.Small,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        HanMetricTile(modifier = Modifier.weight(1f)) {
                            Text("Avg Up", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = ulValues.takeIf { it.isNotEmpty() }?.average()?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—",
                                style = HanMonoStyles.Small,
                                color = HanThemeExtras.semanticColors.success
                            )
                        }
                        HanMetricTile(modifier = Modifier.weight(1f)) {
                            Text("Avg Ping", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = pingValues.takeIf { it.isNotEmpty() }?.average()?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "—",
                                style = HanMonoStyles.Small
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { exportJsonLauncher.launch("han-room-history.json") },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("history_export_json_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export JSON")
                        }
                        OutlinedButton(
                            onClick = { exportCsvLauncher.launch("han-room-diagnostics.csv") },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("history_export_csv_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export CSV")
                        }
                    }
                }
            }

            // 3b. Graphical Speed Test Performance Statistics (Compose Canvas)
            if (showSpeedTests) {
                item {
                    SpeedTestPerformanceAnalyticsCard(
                        speedTests = speedTests,
                        speedUnit = speedUnit
                    )
                }
            }

            if (!hasAnyVisible) {
                item {
                    HanCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Text("No matching records", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            } else {
                // 4. Signal Diagnostics Cards
                if (showDiagnostics && diagnostics.isNotEmpty()) {
                    item {
                        Text(
                            text = "Diagnostic Measurements (${diagnostics.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(items = diagnostics, key = { "diag_${it.id}" }) { record ->
                        DiagnosticHistoryCard(
                            record = record,
                            speedUnit = speedUnit,
                            onClick = { inspectedDiagnostic = record },
                            onDelete = {
                                if (confirmBeforeDelete) {
                                    pendingDeleteAction = "Delete diagnostic record?" to { onDeleteDiagnostic(record.id) }
                                } else {
                                    onDeleteDiagnostic(record.id)
                                }
                            }
                        )
                    }
                }

                // 5. Dedicated Speed Test History Cards (when viewing Speed Tests or All)
                if (showSpeedTests && speedTests.isNotEmpty()) {
                    item {
                        Text(
                            text = "Speed Test Runs (${speedTests.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(items = speedTests, key = { "speed_${it.id}" }) { test ->
                        SpeedTestHistoryCard(
                            entity = test,
                            speedUnit = speedUnit,
                            onClick = { inspectedSpeedTest = test },
                            onDelete = {
                                if (confirmBeforeDelete) {
                                    pendingDeleteAction = "Delete speed test record?" to { onDeleteSpeedTest(test.id) }
                                } else {
                                    onDeleteSpeedTest(test.id)
                                }
                            }
                        )
                    }
                }

                // 6. Optimization & Connectivity Events Cards
                if (showEvents && events.isNotEmpty()) {
                    item {
                        Text(
                            text = if (categoryFilter == HistoryCategoryFilter.OPTIMIZATION_EVENTS) {
                                "Optimization Events (${events.size})"
                            } else {
                                "Optimization & Network Events (${events.size})"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(items = events, key = { "event_${it.id}" }) { ev ->
                        NetworkEventHistoryCard(
                            event = ev,
                            onDelete = {
                                if (confirmBeforeDelete) {
                                    pendingDeleteAction = "Delete event record?" to { onDeleteEvent(ev.id) }
                                } else {
                                    onDeleteEvent(ev.id)
                                }
                            }
                        )
                    }
                }
            }

            item {
                HanCompanyFooter()
            }
        }
    }

    // Full Diagnostic Detail Bottom Sheet on tapping a record
    inspectedDiagnostic?.let { diag ->
        SignalDiagnosticDetailSheet(
            record = diag,
            speedUnit = speedUnit,
            onDismiss = { inspectedDiagnostic = null },
            onDelete = {
                onDeleteDiagnostic(diag.id)
                inspectedDiagnostic = null
            }
        )
    }

    inspectedSpeedTest?.let { test ->
        SpeedTestDetailSheet(
            entity = test,
            speedUnit = speedUnit,
            onDismiss = { inspectedSpeedTest = null },
            onDelete = {
                onDeleteSpeedTest(test.id)
                inspectedSpeedTest = null
            }
        )
    }

    // Custom Date Range Picker Dialog
    if (showCustomDateDialog) {
        val pickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = customStartMillis,
            initialSelectedEndDateMillis = customEndMillis
        )
        DatePickerDialog(
            onDismissRequest = { showCustomDateDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val start = pickerState.selectedStartDateMillis
                        // Include full end day (+24h - 1ms) so records captured on the chosen end date match
                        val end = (pickerState.selectedEndDateMillis ?: start)?.let { it + 86_399_999L }
                        onSetCustomDateRange(start, end)
                        showCustomDateDialog = false
                    }
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDateDialog = false }) { Text("Cancel") }
            }
        ) {
            DateRangePicker(
                state = pickerState,
                title = { Text("Select Custom Date Range", modifier = Modifier.padding(16.dp)) },
                modifier = Modifier.height(460.dp)
            )
        }
    }

    pendingDeleteAction?.let { (title, action) ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAction = null },
            title = { Text(title) },
            text = { Text("This permanently removes this record from the local Room Database.") },
            confirmButton = {
                TextButton(onClick = {
                    action()
                    pendingDeleteAction = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAction = null }) { Text("Cancel") }
            }
        )
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            title = { Text("Delete all diagnostic history?") },
            text = { Text("This permanently removes all $totalRecordsCount diagnostics, speed tests, and network events from Room Database on this device.") },
            confirmButton = {
                TextButton(onClick = {
                    onClearAll()
                    showClearAllDialog = false
                }) {
                    Text("Delete All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DiagnosticHistoryCard(
    record: SignalDiagnosticEntity,
    speedUnit: SpeedUnit,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val qualityEnum = parseQuality(record.signalQuality)
    val headlineMetric = record.downloadSpeedMbps?.let { formatSpeedWithUnit(it, speedUnit) }
        ?: record.wifiSignalDbm?.let { "$it dBm" }
        ?: record.cellularSignalStrength?.let { "$it dBm" }
        ?: "—"

    HanCard(
        modifier = Modifier
            .testTag("history_diag_${record.id}")
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = record.networkType,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                StatusPillBadge(label = record.signalQuality, quality = qualityEnum, showIcon = false)
            }
            Text(
                text = headlineMetric,
                style = HanMonoStyles.Small,
                color = MaterialTheme.colorScheme.secondary
            )
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_diag_${record.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Delete diagnostic",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        ExpandableRow(
            title = "Details",
            valueText = formatShortDate(record.timestamp),
            valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
            testTag = "history_diag_expand_${record.id}"
        ) {
            CompactDetailRow(label = "Recorded", value = formatTimestampFull(record.timestamp))
            record.wifiSSID?.let { CompactDetailRow(label = "SSID", value = it) }
            record.wifiSignalDbm?.let { CompactDetailRow(label = "Wi-Fi", value = "$it dBm") }
            record.cellularSignalStrength?.let { CompactDetailRow(label = "Cellular", value = "$it dBm") }
            record.cellularOperator?.let { CompactDetailRow(label = "Operator", value = it) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Download", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = record.downloadSpeedMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—",
                        style = HanMonoStyles.Small,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Upload", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = record.uploadSpeedMbps?.let { "${formatSpeedValue(it, speedUnit)} ${speedUnit.label}" } ?: "—",
                        style = HanMonoStyles.Small,
                        color = HanThemeExtras.semanticColors.success
                    )
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Ping", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = record.pingMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "—",
                        style = HanMonoStyles.Small
                    )
                }
            }
            Text(
                text = record.diagnosticSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onClick) {
                Text("Full Report", color = MaterialTheme.colorScheme.secondary)
            }
        }
    }
}

@Composable
private fun SpeedTestHistoryCard(
    entity: SpeedTestEntity,
    speedUnit: SpeedUnit,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val isSuccess = entity.testStatus.startsWith("COMPLETED", ignoreCase = true)
    HanCard(
        modifier = Modifier
            .testTag("history_speed_${entity.id}")
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Speed,
                    contentDescription = null,
                    tint = if (isSuccess) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = entity.networkType,
                    style = MaterialTheme.typography.titleSmall
                )
                StatusPillBadge(
                    label = if (isSuccess) "Done" else "Failed",
                    quality = if (isSuccess) SignalQuality.GOOD else SignalQuality.POOR,
                    showIcon = false
                )
            }
            Text(
                text = entity.downloadAverageMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—",
                style = HanMonoStyles.Small,
                color = MaterialTheme.colorScheme.secondary
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete speed test", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }

        ExpandableRow(
            title = "Details",
            valueText = formatShortDate(entity.timestamp),
            valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
            testTag = "history_speed_expand_${entity.id}"
        ) {
            CompactDetailRow(label = "Recorded", value = formatTimestampFull(entity.timestamp))
            CompactDetailRow(label = "Endpoint", value = entity.testEndpoint)
            CompactDetailRow(label = "Status", value = entity.testStatus)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Avg Down", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = entity.downloadAverageMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "Unavailable",
                        style = HanMonoStyles.Small,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Avg Up", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = entity.uploadAverageMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "Unavailable",
                        style = HanMonoStyles.Small,
                        color = HanThemeExtras.semanticColors.success
                    )
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Ping / Jitter", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "${entity.pingMs?.let { String.format(Locale.US, "%.1f", it) } ?: "—"} / ${entity.jitterMs?.let { String.format(Locale.US, "%.1f", it) } ?: "—"} ms",
                        style = HanMonoStyles.Small
                    )
                }
            }
            TextButton(onClick = onClick) {
                Text("Full Report", color = MaterialTheme.colorScheme.secondary)
            }
        }
    }
}

@Composable
private fun NetworkEventHistoryCard(
    event: NetworkEventEntity,
    onDelete: () -> Unit
) {
    HanCard(modifier = Modifier.testTag("history_event_${event.id}")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoFixHigh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = event.eventType.replace('_', ' '),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete event", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }

        ExpandableRow(
            title = "Details",
            valueText = formatShortDate(event.timestamp),
            valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
            testTag = "history_event_expand_${event.id}"
        ) {
            CompactDetailRow(label = "Recorded", value = formatTimestampFull(event.timestamp))
            if (event.previousNetworkType != null || event.currentNetworkType != null) {
                CompactDetailRow(
                    label = "Transition",
                    value = "${event.previousNetworkType ?: "—"} -> ${event.currentNetworkType ?: "—"}"
                )
            }
            Text(
                text = event.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignalDiagnosticDetailSheet(
    record: SignalDiagnosticEntity,
    speedUnit: SpeedUnit,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Diagnostic Record #${record.id}",
                    style = MaterialTheme.typography.headlineSmall
                )
                StatusPillBadge(label = record.signalQuality, quality = parseQuality(record.signalQuality))
            }
            Text(
                text = formatTimestampFull(record.timestamp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Diagnostic Summary", style = MaterialTheme.typography.labelLarge)
                    Text(record.diagnosticSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            HorizontalDivider()
            Text("Network Information", style = MaterialTheme.typography.titleSmall)
            KeyValueMetricRow("Network Type", record.networkType)
            KeyValueMetricRow("Connection Status", record.connectionStatus)
            KeyValueMetricRow("Signal Quality", record.signalQuality)

            HorizontalDivider()
            Text("Wi-Fi Telemetry", style = MaterialTheme.typography.titleSmall)
            KeyValueMetricRow("Wi-Fi SSID", record.wifiSSID ?: "Unavailable")
            KeyValueMetricRow("Wi-Fi Signal", record.wifiSignalDbm?.let { "$it dBm" } ?: "Unavailable")
            KeyValueMetricRow("Frequency", record.wifiFrequency?.let { "$it MHz" } ?: "Unavailable")
            KeyValueMetricRow("Channel", record.wifiChannel?.let { "Ch $it" } ?: "Unavailable")
            KeyValueMetricRow("Link Speed", record.wifiLinkSpeed?.let { "$it Mbps" } ?: "Unavailable")

            HorizontalDivider()
            Text("Cellular Telemetry", style = MaterialTheme.typography.titleSmall)
            KeyValueMetricRow("Operator", record.cellularOperator ?: "Unavailable")
            KeyValueMetricRow("Network Type", record.cellularNetworkType ?: "Unavailable")
            KeyValueMetricRow("Signal Strength", record.cellularSignalStrength?.let { "$it dBm" } ?: "Unavailable")
            KeyValueMetricRow("LTE RSRP", record.lteRsrp?.let { "$it dBm" } ?: "Unavailable")
            KeyValueMetricRow("LTE RSRQ", record.lteRsrq?.let { "$it dB" } ?: "Unavailable")
            KeyValueMetricRow("LTE SINR", record.lteSinr?.let { "$it dB" } ?: "Unavailable")

            HorizontalDivider()
            Text("Speed & Latency Results", style = MaterialTheme.typography.titleSmall)
            KeyValueMetricRow("Download Average", record.downloadSpeedMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "Not measured")
            KeyValueMetricRow("Upload Average", record.uploadSpeedMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "Not measured")
            KeyValueMetricRow("Ping", record.pingMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "Not measured")
            KeyValueMetricRow("Jitter", record.jitterMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "Not measured")
            KeyValueMetricRow("Packet Loss", record.packetLossPercentage?.let { "${String.format(Locale.US, "%.1f", it)}%" } ?: "Not measured")

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDelete,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Close")
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedTestDetailSheet(
    entity: SpeedTestEntity,
    speedUnit: SpeedUnit,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val isSuccess = entity.testStatus.startsWith("COMPLETED", ignoreCase = true)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Speed Test #${entity.id}",
                    style = MaterialTheme.typography.headlineSmall
                )
                StatusPillBadge(
                    label = if (isSuccess) "Completed" else "Failed",
                    quality = if (isSuccess) SignalQuality.GOOD else SignalQuality.POOR
                )
            }
            Text(
                text = formatTimestampFull(entity.timestamp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider()
            KeyValueMetricRow("Network Type", entity.networkType)
            KeyValueMetricRow("Download Average", entity.downloadAverageMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "Unavailable")
            KeyValueMetricRow("Upload Average", entity.uploadAverageMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "Unavailable")
            KeyValueMetricRow("Download Window", "${String.format(Locale.US, "%.1f", entity.downloadDurationSeconds)} s")
            KeyValueMetricRow("Upload Window", "${String.format(Locale.US, "%.1f", entity.uploadDurationSeconds)} s")
            KeyValueMetricRow("Ping", entity.pingMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "Not measured")
            KeyValueMetricRow("Jitter", entity.jitterMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "Not measured")
            KeyValueMetricRow("Endpoint", entity.testEndpoint)
            KeyValueMetricRow("Status", entity.testStatus)

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDelete,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Close")
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

private fun parseQuality(label: String): SignalQuality =
    SignalQuality.entries.firstOrNull { it.label.equals(label, ignoreCase = true) } ?: SignalQuality.UNAVAILABLE

private fun formatShortDate(millis: Long): String =
    SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(millis))
