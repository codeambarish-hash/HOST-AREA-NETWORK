package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SubdirectoryArrowRight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.room.LocationMeasurementEntity
import com.example.data.local.room.SavedLocationEntity
import com.example.mapping.HeatmapTransportFilter
import com.example.mapping.LocationHierarchyHelper
import com.example.mapping.LocationIntelligenceEngine
import com.example.mapping.LocationNodeCategory
import com.example.mapping.Phase5UiState
import com.example.mapping.SignalHeatmapEngine
import com.example.ui.components.AddOrEditHierarchicalLocationSheet
import com.example.ui.components.DeleteHierarchicalLocationDialog
import com.example.ui.components.HanCard
import com.example.ui.components.HanMetricTile
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import java.util.Locale

/**
 * Phase 5 Hierarchical Locations, Location Intelligence & History Screen.
 * Organized into 3 focused tabs: Hierarchy, Insights, History.
 */
@Composable
fun LocationIntelligenceScreen(
    state: Phase5UiState,
    onSaveLocation: (
        editingId: Long?,
        name: String,
        parentLocationId: Long?,
        category: LocationNodeCategory,
        description: String?,
        buildingName: String?,
        floorName: String?,
        roomName: String?,
        latitude: Double?,
        longitude: Double?
    ) -> Unit,
    onDeleteLocation: (locationId: Long, deleteMeasurements: Boolean) -> Unit,
    onMeasureAtLocation: (locationId: Long) -> Unit,
    onDeleteMeasurementRecord: (recordId: Long) -> Unit,
    onOpenFloorPlan: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf<LocationNodeCategory?>(null) }

    var showLocationSheet by remember { mutableStateOf(false) }
    var editingLocation by remember { mutableStateOf<SavedLocationEntity?>(null) }
    var initialParentId by remember { mutableStateOf<Long?>(null) }
    var pendingDelete by remember { mutableStateOf<Pair<SavedLocationEntity, Int>?>(null) }

    // Comparison selectors
    var compareLocAId by remember { mutableStateOf<Long?>(null) }
    var compareLocBId by remember { mutableStateOf<Long?>(null) }
    var compareTransport by remember { mutableStateOf(HeatmapTransportFilter.WIFI) }

    // History filters
    var historyLocationFilter by remember { mutableStateOf<Long?>(null) }
    var historyTransportFilter by remember { mutableStateOf<HeatmapTransportFilter?>(null) }

    val treeNodes = remember(state.savedLocations, state.locationMeasurements, searchQuery, categoryFilter) {
        LocationHierarchyHelper.buildTree(
            locations = state.savedLocations,
            measurements = state.locationMeasurements,
            searchQuery = searchQuery,
            categoryFilter = categoryFilter
        )
    }
    val summaries = remember(state.savedLocations, state.locationMeasurements) {
        LocationIntelligenceEngine.summarizeAll(state.savedLocations, state.locationMeasurements)
    }
    val insights = remember(summaries) {
        LocationIntelligenceEngine.generateInsights(summaries)
    }

    val locA = remember(state.savedLocations, compareLocAId) {
        state.savedLocations.firstOrNull { it.id == compareLocAId } ?: state.savedLocations.getOrNull(0)
    }
    val locB = remember(state.savedLocations, compareLocBId, locA) {
        state.savedLocations.firstOrNull { it.id == compareLocBId && it.id != locA?.id }
            ?: state.savedLocations.firstOrNull { it.id != locA?.id }
    }
    val pairComparison = remember(locA, locB, state.savedLocations, state.locationMeasurements, compareTransport) {
        if (locA != null && locB != null) {
            LocationIntelligenceEngine.compareLocations(
                locationA = locA,
                locationB = locB,
                allLocations = state.savedLocations,
                allMeasurements = state.locationMeasurements,
                transport = compareTransport
            )
        } else null
    }

    val filteredHistory = remember(state.locationMeasurements, historyLocationFilter, historyTransportFilter) {
        val activeTransport = historyTransportFilter
        state.locationMeasurements.filter { m ->
            val locOk = historyLocationFilter == null || m.locationId == historyLocationFilter
            val trOk = activeTransport == null || SignalHeatmapEngine.matchesTransport(m.networkType, activeTransport)
            locOk && trOk
        }
    }
    val locationsById = remember(state.savedLocations) {
        state.savedLocations.associateBy { it.id }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Hierarchy") },
                modifier = Modifier.testTag("p5_tab_hierarchy")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Insights") },
                modifier = Modifier.testTag("p5_tab_insights")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("History") },
                modifier = Modifier.testTag("p5_tab_history")
            )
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        // Hierarchy Tab
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        editingLocation = null
                                        initialParentId = null
                                        showLocationSheet = true
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("p5_add_root_location_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add Location")
                                }
                                OutlinedButton(
                                    onClick = onOpenFloorPlan,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("p5_open_floor_plan_from_hierarchy")
                                ) {
                                    Icon(Icons.Filled.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Floor Plan")
                                }
                            }
                        }

                        item {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search buildings, floors, rooms…") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("p5_hierarchy_search")
                            )
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = categoryFilter == null,
                                    onClick = { categoryFilter = null },
                                    label = { Text("All") }
                                )
                                LocationNodeCategory.entries.forEach { cat ->
                                    FilterChip(
                                        selected = categoryFilter == cat,
                                        onClick = { categoryFilter = cat },
                                        label = { Text(cat.label) }
                                    )
                                }
                            }
                        }

                        if (treeNodes.isEmpty()) {
                            item {
                                HanCard {
                                    Text(
                                        text = "No hierarchical locations yet",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Organize places like My Home → Ground Floor → Living Room. GPS is strictly optional.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            items(treeNodes, key = { it.location.id }) { node ->
                                val cat = LocationNodeCategory.fromKey(node.location.category)
                                val indent = (node.depth * 18).coerceAtMost(72).dp
                                HanCard(modifier = Modifier.padding(start = indent)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = when (cat) {
                                                LocationNodeCategory.BUILDING -> Icons.Filled.Apartment
                                                LocationNodeCategory.FLOOR -> Icons.Filled.Layers
                                                LocationNodeCategory.ROOM -> Icons.Filled.MeetingRoom
                                                LocationNodeCategory.OUTDOOR -> Icons.Filled.Park
                                                else -> Icons.Filled.Place
                                            },
                                            contentDescription = cat.label,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = node.location.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${cat.label} • ${node.measurementCount} sample(s)" +
                                                    if (node.location.latitude != null) " • GPS tagged" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { onMeasureAtLocation(node.location.id) },
                                            enabled = !state.isRecordingMeasurement,
                                            modifier = Modifier.testTag("p5_measure_loc_${node.location.id}")
                                        ) {
                                            Icon(Icons.Filled.Speed, contentDescription = "Measure here")
                                        }
                                        IconButton(
                                            onClick = {
                                                editingLocation = null
                                                initialParentId = node.location.id
                                                showLocationSheet = true
                                            },
                                            modifier = Modifier.testTag("p5_add_child_${node.location.id}")
                                        ) {
                                            Icon(Icons.Filled.SubdirectoryArrowRight, contentDescription = "Add child location")
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = node.lastMeasuredAt?.let { "Last: ${formatTimestamp(it)}" } ?: "Not measured yet",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = {
                                                editingLocation = node.location
                                                initialParentId = node.location.parentLocationId
                                                showLocationSheet = true
                                            },
                                            modifier = Modifier.testTag("p5_edit_loc_${node.location.id}")
                                        ) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Edit location", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(
                                            onClick = { pendingDelete = node.location to node.measurementCount },
                                            modifier = Modifier.testTag("p5_delete_loc_${node.location.id}")
                                        ) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = "Delete location",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        // Insights & Comparison Tab
                        if (insights.isEmpty()) {
                            item {
                                HanCard {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Filled.Insights, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Column {
                                            Text("No location insights yet", style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                "Add saved locations and capture real measurements to see ranked insights and comparisons.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            items(insights, key = { it.id }) { item ->
                                val border = if (item.isWarning) {
                                    HanThemeExtras.semanticColors.warning.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                                HanCard(borderColor = border) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            item.locationName?.let { locName ->
                                                Text(
                                                    text = locName,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Text(
                                            text = item.metricValue,
                                            style = HanMonoStyles.Medium,
                                            color = if (item.isWarning) HanThemeExtras.semanticColors.warning else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Text(
                                        text = item.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // Pairwise Compatible Comparison
                        if (state.savedLocations.size >= 2) {
                            item {
                                HanCard {
                                    Text(
                                        text = "Compare Two Locations",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        HeatmapTransportFilter.entries.forEach { tf ->
                                            FilterChip(
                                                selected = compareTransport == tf,
                                                onClick = { compareTransport = tf },
                                                label = { Text(tf.label) }
                                            )
                                        }
                                    }

                                    Text("Location A", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        state.savedLocations.forEach { loc ->
                                            FilterChip(
                                                selected = locA?.id == loc.id,
                                                onClick = { compareLocAId = loc.id },
                                                label = { Text(loc.name) }
                                            )
                                        }
                                    }

                                    Text("Location B", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        state.savedLocations.filter { it.id != locA?.id }.forEach { loc ->
                                            FilterChip(
                                                selected = locB?.id == loc.id,
                                                onClick = { compareLocBId = loc.id },
                                                label = { Text(loc.name) }
                                            )
                                        }
                                    }

                                    pairComparison?.let { cmp ->
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            HanMetricTile(modifier = Modifier.weight(1f)) {
                                                Text(cmp.locationA.locationName, style = MaterialTheme.typography.labelLarge)
                                                Text("${cmp.sampleCountA} ${cmp.transport.label} sample(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(cmp.dateRangeLabelA, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            HanMetricTile(modifier = Modifier.weight(1f)) {
                                                Text(cmp.locationB.locationName, style = MaterialTheme.typography.labelLarge)
                                                Text("${cmp.sampleCountB} ${cmp.transport.label} sample(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(cmp.dateRangeLabelB, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }

                                        if (cmp.warningNote != null) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = HanThemeExtras.semanticColors.warningContainer,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(10.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Warning,
                                                        contentDescription = null,
                                                        tint = HanThemeExtras.semanticColors.onWarningContainer,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Text(
                                                        text = cmp.warningNote,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = HanThemeExtras.semanticColors.onWarningContainer
                                                    )
                                                }
                                            }
                                        } else {
                                            cmp.summaryStatements.forEach { stmt ->
                                                Text(
                                                    text = "• $stmt",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        // Location History Tab
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = historyTransportFilter == null,
                                    onClick = { historyTransportFilter = null },
                                    label = { Text("All Networks") }
                                )
                                HeatmapTransportFilter.entries.forEach { tf ->
                                    FilterChip(
                                        selected = historyTransportFilter == tf,
                                        onClick = { historyTransportFilter = tf },
                                        label = { Text(tf.label) }
                                    )
                                }
                            }
                        }
                        if (state.savedLocations.isNotEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = historyLocationFilter == null,
                                        onClick = { historyLocationFilter = null },
                                        label = { Text("All Locations") }
                                    )
                                    state.savedLocations.forEach { loc ->
                                        FilterChip(
                                            selected = historyLocationFilter == loc.id,
                                            onClick = { historyLocationFilter = loc.id },
                                            label = { Text(loc.name) }
                                        )
                                    }
                                }
                            }
                        }

                        if (filteredHistory.isEmpty()) {
                            item {
                                HanCard {
                                    Text("No location measurements recorded", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Tap the speedometer icon next to any location in Hierarchy or on a Floor Plan marker to log a real measurement.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            items(filteredHistory, key = { it.id }) { row ->
                                LocationHistoryRecordCard(
                                    record = row,
                                    locationName = row.locationId?.let { locationsById[it]?.name } ?: "Preserved (location removed)",
                                    onDelete = { onDeleteMeasurementRecord(row.id) }
                                )
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    if (showLocationSheet) {
        AddOrEditHierarchicalLocationSheet(
            editing = editingLocation,
            initialParentId = initialParentId,
            allLocations = state.savedLocations,
            onDismiss = { showLocationSheet = false },
            onSave = { editId, name, parentId, cat, desc, bld, flr, rm, lat, lon ->
                onSaveLocation(editId, name, parentId, cat, desc, bld, flr, rm, lat, lon)
                showLocationSheet = false
            }
        )
    }

    pendingDelete?.let { (loc, count) ->
        DeleteHierarchicalLocationDialog(
            location = loc,
            measurementCount = count,
            onDismiss = { pendingDelete = null },
            onConfirmDelete = { deleteMeas ->
                onDeleteLocation(loc.id, deleteMeas)
                pendingDelete = null
            }
        )
    }
}

@Composable
private fun LocationHistoryRecordCard(
    record: LocationMeasurementEntity,
    locationName: String,
    onDelete: () -> Unit
) {
    HanCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = locationName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${record.networkType} • ${formatTimestamp(record.measurementTimestamp)} • ${record.measurementMethod}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("p5_delete_record_${record.id}")
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Delete record",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        val metrics = buildList {
            record.wifiRssi?.let { add("Wi-Fi RSSI" to "$it dBm") }
            record.cellularDbm?.let { add((record.cellularMetricLabel ?: "Cellular") to "$it dBm") }
            record.downloadSpeed?.let { add("Download" to String.format(Locale.US, "%.1f Mbps", it)) }
            record.uploadSpeed?.let { add("Upload" to String.format(Locale.US, "%.1f Mbps", it)) }
            record.latency?.let { add("Latency" to String.format(Locale.US, "%.1f ms", it)) }
            record.jitter?.let { add("Jitter" to String.format(Locale.US, "%.1f ms", it)) }
            record.probeFailureRate?.let { add("Probe Fail" to String.format(Locale.US, "%.1f%%", it)) }
        }

        if (metrics.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                metrics.forEach { (label, valStr) ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(valStr, style = HanMonoStyles.Small, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        } else {
            Text(
                text = "Signal metrics unavailable at capture time.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
