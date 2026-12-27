package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PinDrop
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.LocationComparisonReport
import com.example.data.MetricWinner
import com.example.data.local.CaptureMode
import com.example.data.local.NetworkTransport
import com.example.data.local.PlaceAggregates
import com.example.data.local.PlaceCategory
import com.example.data.local.SignalPlace
import com.example.data.local.SpeedUnit
import com.example.data.telemetry.SignalQuality
import com.example.data.telemetry.classifyRsrpDbm
import com.example.data.telemetry.classifyWifiRssi
import com.example.data.telemetry.rssiToProgress
import com.example.ui.components.HanCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.HanMetricTile
import com.example.ui.components.SignalProgressBar
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatSpeedValue
import com.example.ui.components.formatSpeedWithUnit
import com.example.ui.components.formatTimestamp
import com.example.ui.components.qualityForegroundColor
import com.example.data.local.room.SavedSignalPlaceRepository
import com.example.ui.components.CompactDetailRow
import com.example.ui.components.ExpandableRow
import com.example.ui.components.InlineStatusIndicator
import com.example.ui.components.signalRatingColor
import com.example.ui.theme.HanMonoStyles
import com.example.ui.viewmodel.DateRangeFilter
import com.example.ui.viewmodel.SignalRatingFilter
import java.util.Locale

@Composable
fun SignalPlacesScreen(
    places: List<PlaceAggregates>,
    allPlaces: List<PlaceAggregates>,
    comparisonReport: LocationComparisonReport?,
    searchQuery: String,
    selectedCategory: PlaceCategory?,
    selectedRatingFilter: SignalRatingFilter = SignalRatingFilter.ALL,
    selectedCompareIds: Set<String>,
    compareTransportFilter: NetworkTransport?,
    compareDateRange: DateRangeFilter,
    speedUnit: SpeedUnit,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (PlaceCategory?) -> Unit,
    onSelectRatingFilter: (SignalRatingFilter) -> Unit = {},
    onToggleCompareId: (String) -> Unit,
    onSelectCompareTransport: (NetworkTransport?) -> Unit,
    onSelectCompareDateRange: (DateRangeFilter) -> Unit,
    onOpenSaveSheet: () -> Unit,
    onInspectPlace: (PlaceAggregates) -> Unit,
    onEditPlace: (SignalPlace) -> Unit,
    onUpdatePlaceRating: (SignalPlace, Int?) -> Unit = { _, _ -> },
    onDeletePlace: (SignalPlace, Boolean) -> Unit,
    onRetestPlace: (SignalPlace, CaptureMode) -> Unit,
    onOpenFloorPlan: () -> Unit = {},
    onOpenLocationIntelligence: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showComparePanel by remember { mutableStateOf(false) }
    var pendingDeleteAgg by remember { mutableStateOf<PlaceAggregates?>(null) }
    var deleteWithMeasurements by remember { mutableStateOf(true) }

    val topPlace = remember(allPlaces) {
        allPlaces.maxByOrNull { it.bestDownloadMbps ?: Double.NEGATIVE_INFINITY }
            ?.takeIf { it.bestDownloadMbps != null }
            ?: allPlaces.maxByOrNull { it.bestWifiRssiDbm ?: Int.MIN_VALUE }
                ?.takeIf { it.bestWifiRssiDbm != null }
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
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenFloorPlan,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("places_open_floor_plan_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Layers,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Floor Plan", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenLocationIntelligence,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("places_open_hierarchy_insights_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Insights,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Hierarchy & Insights", maxLines = 1)
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search Room 202, Library, Bedroom…") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = stringResource(R.string.cd_search_places)
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("places_search_input")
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
                        selected = selectedCategory == null,
                        onClick = { onSelectCategory(null) },
                        label = { Text("All") },
                        modifier = Modifier.testTag("places_cat_all")
                    )
                    PlaceCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { onSelectCategory(cat) },
                            label = { Text(cat.label) },
                            modifier = Modifier.testTag("places_cat_${cat.name.lowercase()}")
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.testTag("places_room_db_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Room DB",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    SignalRatingFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = selectedRatingFilter == filter,
                            onClick = { onSelectRatingFilter(filter) },
                            label = { Text(filter.label) },
                            modifier = Modifier.testTag("places_rating_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            // Highlight & Compare Banner
            if (allPlaces.size >= 2 || topPlace != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (topPlace != null) "Top Measured Place" else "Compare Saved Places",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = if (topPlace != null) {
                                        val metric = topPlace.bestDownloadMbps?.let { formatSpeedWithUnit(it, speedUnit) }
                                            ?: topPlace.bestWifiRssiDbm?.let { "$it dBm Wi-Fi" }
                                            ?: ""
                                        "${topPlace.place.name} • $metric"
                                    } else {
                                        "Select 2–8 places to compare metrics"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (allPlaces.size >= 2) {
                                Spacer(modifier = Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = { showComparePanel = !showComparePanel },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("toggle_compare_places_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (showComparePanel) "Hide" else stringResource(R.string.action_compare))
                                }
                            }
                        }
                    }
                }
            }

            item {
                AnimatedVisibility(visible = showComparePanel && comparisonReport != null) {
                    comparisonReport?.let { report ->
                        LocationComparisonPanel(
                            report = report,
                            speedUnit = speedUnit,
                            transportFilter = compareTransportFilter,
                            dateRange = compareDateRange,
                            onSelectTransport = onSelectCompareTransport,
                            onSelectDateRange = onSelectCompareDateRange
                        )
                    }
                }
            }

            if (places.isEmpty()) {
                item {
                    HanCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PinDrop,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = if (allPlaces.isEmpty()) "No saved places yet" else "No matching signal places",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = onOpenSaveSheet,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("empty_save_place_button")
                            ) {
                                Icon(Icons.Filled.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.action_save_this_location))
                            }
                        }
                    }
                }
            } else {
                items(items = places, key = { it.place.id }) { agg ->
                    SignalPlaceCard(
                        agg = agg,
                        speedUnit = speedUnit,
                        showCompareCheck = showComparePanel,
                        isSelectedForCompare = agg.place.id in selectedCompareIds,
                        onToggleCompare = { onToggleCompareId(agg.place.id) },
                        onViewDetails = { onInspectPlace(agg) },
                        onEdit = { onEditPlace(agg.place) },
                        onUpdateRating = { rating -> onUpdatePlaceRating(agg.place, rating) },
                        onDeleteRequest = {
                            deleteWithMeasurements = true
                            pendingDeleteAgg = agg
                        },
                        onRetest = { onRetestPlace(agg.place, CaptureMode.COMPLETE_TEST) }
                    )
                }
            }

            item {
                HanCompanyFooter()
            }
        }
    }

    pendingDeleteAgg?.let { agg ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAgg = null },
            title = { Text("Delete ${agg.place.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This removes the saved place locally on this device.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = deleteWithMeasurements,
                            onCheckedChange = { deleteWithMeasurements = it }
                        )
                        Text(
                            text = "Also delete its ${agg.measurements.size} measurement(s)",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeletePlace(agg.place, deleteWithMeasurements)
                    pendingDeleteAgg = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAgg = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LocationComparisonPanel(
    report: LocationComparisonReport,
    speedUnit: SpeedUnit,
    transportFilter: NetworkTransport?,
    dateRange: DateRangeFilter,
    onSelectTransport: (NetworkTransport?) -> Unit,
    onSelectDateRange: (DateRangeFilter) -> Unit
) {
    val maxDl = (report.comparedPlaces.mapNotNull { it.latestDownloadMbps }.maxOrNull() ?: 50.0).coerceAtLeast(10.0)

    HanCard(
        borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f),
        modifier = Modifier.testTag("location_comparison_panel")
    ) {
        Text(
            text = "Compare (${report.comparedPlaces.size})",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        // Comparison filters: Transport & Date Range
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = transportFilter == null,
                onClick = { onSelectTransport(null) },
                label = { Text("All Transports") },
                modifier = Modifier.testTag("compare_transport_all")
            )
            listOf(NetworkTransport.WIFI, NetworkTransport.CELLULAR).forEach { t ->
                FilterChip(
                    selected = transportFilter == t,
                    onClick = { onSelectTransport(t) },
                    label = { Text(t.label) },
                    modifier = Modifier.testTag("compare_transport_${t.name.lowercase()}")
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DateRangeFilter.entries.filter { it != DateRangeFilter.CUSTOM }.forEach { range ->
                FilterChip(
                    selected = dateRange == range,
                    onClick = { onSelectDateRange(range) },
                    label = { Text(range.label) },
                    modifier = Modifier.testTag("compare_range_${range.name.lowercase()}")
                )
            }
        }

        // Structured Comparison Table (Spec Section 12.2)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TableHeaderCell("Place", 120)
                    TableHeaderCell("Wi-Fi", 76)
                    TableHeaderCell("Down", 82)
                    TableHeaderCell("Up", 82)
                    TableHeaderCell("Ping", 72)
                    TableHeaderCell("Mobile", 96)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                report.comparedPlaces.forEach { agg ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TableValueCell(agg.place.name, 120, bold = true)
                        TableValueCell(agg.latestWifiRssiDbm?.let { "$it dBm" } ?: "—", 76)
                        TableValueCell(agg.latestDownloadMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—", 82)
                        TableValueCell(agg.latestUploadMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "—", 82)
                        TableValueCell(agg.latestPingMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "—", 72)
                        TableValueCell(
                            agg.latestCellularPrimaryDbm?.let { "$it dBm" } ?: "—",
                            96
                        )
                    }
                }
            }
        }

        listOf(
            report.bestWifi,
            report.fastestDownload,
            report.fastestUpload,
            report.lowestLatency,
            report.bestCellular,
            report.highestStability
        ).forEach { winner ->
            WinnerRow(winner)
        }

        // Metric-specific Download bar comparison
        if (report.comparedPlaces.any { it.latestDownloadMbps != null }) {
            HanMetricTile(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Latest Download (${speedUnit.label})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                report.comparedPlaces.forEach { agg ->
                    val dl = agg.latestDownloadMbps
                    val transportTag = agg.latestMeasurement?.transport?.label ?: ""
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${agg.place.name} ($transportTag)", style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = dl?.let { formatSpeedWithUnit(it, speedUnit) } ?: "Unavailable",
                            style = HanMonoStyles.Small,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (dl != null) {
                        SignalProgressBar(
                            progress = (dl / maxDl).toFloat().coerceIn(0.08f, 1f),
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }

        // Metric-specific Wi-Fi RSSI bar comparison
        if (report.comparedPlaces.any { it.latestWifiRssiDbm != null }) {
            HanMetricTile(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Latest Wi-Fi RSSI (dBm)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                report.comparedPlaces.forEach { agg ->
                    val q = classifyWifiRssi(agg.latestWifiRssiDbm)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(agg.place.name, style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = agg.latestWifiRssiDbm?.let { "$it dBm" } ?: "Unavailable",
                            style = HanMonoStyles.Small,
                            color = qualityForegroundColor(q)
                        )
                    }
                    if (agg.latestWifiRssiDbm != null) {
                        SignalProgressBar(
                            progress = rssiToProgress(agg.latestWifiRssiDbm, -95, -35),
                            color = qualityForegroundColor(q)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun WinnerRow(winner: MetricWinner) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = winner.metricTitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
            Text(
                text = winner.detailText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            winner.incompatibilityReason?.let { reason ->
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TableHeaderCell(text: String, widthDp: Int) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.width(widthDp.dp)
    )
}

@Composable
private fun TableValueCell(text: String, widthDp: Int, bold: Boolean = false) {
    Text(
        text = text,
        style = if (bold) MaterialTheme.typography.labelMedium else HanMonoStyles.Small,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = Modifier.width(widthDp.dp)
    )
}

@Composable
private fun SignalPlaceCard(
    agg: PlaceAggregates,
    speedUnit: SpeedUnit,
    showCompareCheck: Boolean,
    isSelectedForCompare: Boolean,
    onToggleCompare: () -> Unit,
    onViewDetails: () -> Unit,
    onEdit: () -> Unit,
    onUpdateRating: (Int?) -> Unit,
    onDeleteRequest: () -> Unit,
    onRetest: () -> Unit
) {
    val place = agg.place
    val wifiQuality = classifyWifiRssi(agg.latestWifiRssiDbm)
    val cellQuality = if (agg.latestCellularMetricLabel?.contains("RSRP") == true) {
        classifyRsrpDbm(agg.latestCellularPrimaryDbm)
    } else SignalQuality.UNAVAILABLE

    val primarySignal = agg.latestWifiRssiDbm?.let { "$it dBm" }
        ?: agg.latestCellularPrimaryDbm?.let { "$it dBm" }
        ?: agg.latestDownloadMbps?.let { formatSpeedWithUnit(it, speedUnit) }
        ?: "—"

    HanCard(modifier = Modifier.testTag("place_card_${place.id}")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (showCompareCheck) {
                    Checkbox(
                        checked = isSelectedForCompare,
                        onCheckedChange = { onToggleCompare() },
                        modifier = Modifier.testTag("compare_checkbox_${place.id}")
                    )
                }
                Text(
                    text = place.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            InlineStatusIndicator(
                label = if (wifiQuality != SignalQuality.UNAVAILABLE) wifiQuality.label else "Saved",
                dotColor = qualityForegroundColor(wifiQuality)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = primarySignal,
                style = HanMonoStyles.Small,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        ExpandableRow(
            title = "Details",
            valueText = "${agg.measurements.size} test(s)",
            valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
            testTag = "place_expand_${place.id}"
        ) {
            CompactDetailRow(label = "Category", value = place.category.label)
            place.building?.let { CompactDetailRow(label = "Building", value = it) }
            place.floor?.let { CompactDetailRow(label = "Floor", value = it) }
            agg.latestMeasurement?.let {
                CompactDetailRow(label = "Updated", value = formatTimestamp(it.capturedAtMillis))
            }

            // Geographical Location line (when saved)
            val hasGeo = !place.locationLabel.isNullOrBlank() || (place.latitude != null && place.longitude != null)
            if (hasGeo) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = "Geographical location",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                    val geoText = buildString {
                        place.locationLabel?.takeIf { it.isNotBlank() }?.let { append(it) }
                        if (place.latitude != null && place.longitude != null) {
                            if (isNotEmpty()) append(" • ")
                            append(String.format(Locale.US, "%.5f, %.5f", place.latitude, place.longitude))
                        }
                    }
                    Text(
                        text = geoText,
                        style = HanMonoStyles.Small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            // Signal Quality Rating row (interactive 1–5 stars saved in Room)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("place_rating_badge_${place.id}")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Signal Quality Rating",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = place.signalQualityLabel
                                ?: SavedSignalPlaceRepository.ratingToQualityLabel(place.signalRating),
                            style = MaterialTheme.typography.labelMedium,
                            color = signalRatingColor(place.signalRating)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        (1..5).forEach { star ->
                            val active = (place.signalRating ?: 0) >= star
                            IconButton(
                                onClick = { onUpdateRating(if (place.signalRating == star) null else star) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("place_${place.id}_star_$star")
                            ) {
                                Icon(
                                    imageVector = if (active) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                    contentDescription = "Set ${place.name} rating to $star stars",
                                    tint = if (active) signalRatingColor(place.signalRating) else MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Wi-Fi & Speed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = agg.latestWifiRssiDbm?.let { "$it dBm" } ?: "Unavailable",
                        style = HanMonoStyles.Medium,
                        color = qualityForegroundColor(wifiQuality)
                    )
                    Text(
                        text = if (agg.latestDownloadMbps != null) {
                            val upStr = agg.latestUploadMbps?.let { formatSpeedValue(it, speedUnit) } ?: "—"
                            "${formatSpeedValue(agg.latestDownloadMbps, speedUnit)} / $upStr ${speedUnit.label}"
                        } else "Not tested",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text(
                        text = agg.latestCellularType?.let { "Mobile ($it)" } ?: "Mobile & Ping",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = agg.latestCellularPrimaryDbm?.let { "$it dBm" } ?: "Unavailable",
                        style = HanMonoStyles.Medium,
                        color = qualityForegroundColor(cellQuality)
                    )
                    Text(
                        text = agg.latestPingMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "—",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = onViewDetails,
                        modifier = Modifier.testTag("place_details_btn_${place.id}")
                    ) {
                        Text(stringResource(R.string.action_view_details), color = MaterialTheme.colorScheme.secondary)
                    }
                    TextButton(
                        onClick = onRetest,
                        modifier = Modifier.testTag("place_retest_btn_${place.id}")
                    ) {
                        Text("Retest", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("place_edit_btn_${place.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Edit ${place.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDeleteRequest,
                        modifier = Modifier.testTag("place_delete_btn_${place.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Delete ${place.name}",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
