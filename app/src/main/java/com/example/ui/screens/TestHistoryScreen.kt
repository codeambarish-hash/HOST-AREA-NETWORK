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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.local.CaptureMode
import com.example.data.local.MeasurementRecord
import com.example.data.local.NetworkTransport
import com.example.data.local.SignalPlace
import com.example.data.local.SpeedUnit
import com.example.ui.components.HanCard
import com.example.ui.components.HanMetricTile
import com.example.ui.components.MeasurementDetailBottomSheet
import com.example.ui.components.formatSpeedValue
import com.example.ui.components.formatSpeedWithUnit
import com.example.ui.components.formatTimestampFull
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import com.example.ui.viewmodel.DateRangeFilter
import com.example.ui.viewmodel.HistorySortOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun TestHistoryScreen(
    history: List<MeasurementRecord>,
    totalCount: Int,
    places: List<SignalPlace>,
    searchQuery: String,
    transportFilter: NetworkTransport?,
    dateRange: DateRangeFilter,
    captureModeFilter: CaptureMode?,
    placeFilter: String?,
    sortOption: HistorySortOption,
    speedUnit: SpeedUnit,
    confirmBeforeDelete: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectTransport: (NetworkTransport?) -> Unit,
    onSelectDateRange: (DateRangeFilter) -> Unit,
    onSelectCaptureMode: (CaptureMode?) -> Unit,
    onSelectPlace: (String?) -> Unit,
    onSelectSort: (HistorySortOption) -> Unit,
    onDeleteItem: (String) -> Unit,
    onClearAll: () -> Unit,
    onBuildJsonExport: suspend () -> String,
    onBuildCsvExport: () -> String,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var inspectedRecord by remember { mutableStateOf<MeasurementRecord?>(null) }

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
                        } ?: error("Could not open JSON destination")
                    }
                }
                if (res.isSuccess) onShowMessage("Exported HAN JSON backup")
                else onShowMessage("JSON export failed: ${res.exceptionOrNull()?.message}")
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
                        } ?: error("Could not open CSV destination")
                    }
                }
                if (res.isSuccess) onShowMessage("Exported HAN CSV report")
                else onShowMessage("CSV export failed: ${res.exceptionOrNull()?.message}")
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Search & Filter controls
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search by place, SSID, or operator…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search history") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("history_search_input")
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Date range & Transport filters
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DateRangeFilter.entries.forEach { range ->
                            FilterChip(
                                selected = dateRange == range,
                                onClick = { onSelectDateRange(range) },
                                label = { Text(range.label) },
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
                        FilterChip(
                            selected = transportFilter == null,
                            onClick = { onSelectTransport(null) },
                            label = { Text("All Transports") }
                        )
                        listOf(NetworkTransport.WIFI, NetworkTransport.CELLULAR, NetworkTransport.ETHERNET).forEach { t ->
                            FilterChip(
                                selected = transportFilter == t,
                                onClick = { onSelectTransport(t) },
                                label = { Text(t.label) }
                            )
                        }
                    }

                    // Capture mode filter
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = captureModeFilter == null,
                            onClick = { onSelectCaptureMode(null) },
                            label = { Text("All Modes") }
                        )
                        CaptureMode.entries.forEach { mode ->
                            FilterChip(
                                selected = captureModeFilter == mode,
                                onClick = { onSelectCaptureMode(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    // Place filter when places exist
                    if (places.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = placeFilter == null,
                                onClick = { onSelectPlace(null) },
                                label = { Text("All Places") }
                            )
                            places.forEach { place ->
                                FilterChip(
                                    selected = placeFilter == place.id,
                                    onClick = { onSelectPlace(place.id) },
                                    label = { Text(place.name) }
                                )
                            }
                        }
                    }

                    // Sort chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistorySortOption.entries.forEach { opt ->
                            FilterChip(
                                selected = sortOption == opt,
                                onClick = { onSelectSort(opt) },
                                label = { Text("Sort: ${opt.label}") }
                            )
                        }
                    }
                }
            }

            if (history.isNotEmpty()) {
                item {
                    val dlValues = history.mapNotNull { it.downloadMbps }
                    val ulValues = history.mapNotNull { it.uploadMbps }
                    val pingValues = history.mapNotNull { it.pingMs }
                    HanCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Local History (${history.size} of $totalCount)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            TextButton(
                                onClick = { showClearAllDialog = true },
                                modifier = Modifier.testTag("clear_history_button")
                            ) {
                                Text("Delete All", color = MaterialTheme.colorScheme.error)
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
                                onClick = { exportJsonLauncher.launch("han-export.json") },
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
                                onClick = { exportCsvLauncher.launch("han-measurements.csv") },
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

                items(items = history, key = { it.id }) { item ->
                    HanCard(
                        modifier = Modifier
                            .testTag("history_item_${item.id}")
                            .clickable { inspectedRecord = item }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.placeName,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                val networkLine = buildList {
                                    add(item.transport.label)
                                    add(item.captureMode.label)
                                    item.wifiSsid?.let { add(it) }
                                    item.wifiRssiDbm?.let { add("Wi-Fi $it dBm") }
                                    item.nrSsRsrpDbm?.let { add("5G NR $it dBm") }
                                        ?: item.lteRsrpDbm?.let { add("LTE RSRP $it dBm") }
                                        ?: item.cellularGenericDbm?.let { add("Cell $it dBm") }
                                }.joinToString(" • ")
                                Text(
                                    text = networkLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${formatTimestampFull(item.capturedAtMillis)} • Tap for full telemetry",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (confirmBeforeDelete) {
                                        pendingDeleteId = item.id
                                    } else {
                                        onDeleteItem(item.id)
                                    }
                                },
                                modifier = Modifier.testTag("delete_history_${item.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Delete measurement",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HanMetricTile(modifier = Modifier.weight(1f)) {
                                Text("Down", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = item.downloadMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "Unavailable",
                                    style = HanMonoStyles.Small
                                )
                            }
                            HanMetricTile(modifier = Modifier.weight(1f)) {
                                Text("Up", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = item.uploadMbps?.let { "${formatSpeedValue(it, speedUnit)} ${speedUnit.label}" } ?: "Unavailable",
                                    style = HanMonoStyles.Small
                                )
                            }
                            HanMetricTile(modifier = Modifier.weight(1f)) {
                                Text("Ping", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = item.pingMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "Unavailable",
                                    style = HanMonoStyles.Small
                                )
                            }
                        }
                    }
                }
            } else {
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
                            Text("No measurements found", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Run a speed test or save a snapshot from Dashboard, Wi-Fi, Mobile, or Places to record measurements locally.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    inspectedRecord?.let { rec ->
        MeasurementDetailBottomSheet(
            record = rec,
            speedUnit = speedUnit,
            onDismiss = { inspectedRecord = null },
            onDelete = { id ->
                onDeleteItem(id)
                inspectedRecord = null
            }
        )
    }

    pendingDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Delete measurement?") },
            text = { Text("This permanently removes this measurement record from local device storage.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteItem(id)
                    pendingDeleteId = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) { Text("Cancel") }
            }
        )
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            title = { Text("Delete all measurements?") },
            text = { Text("This deletes all $totalCount measurement records locally. Your saved place labels will remain.") },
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
