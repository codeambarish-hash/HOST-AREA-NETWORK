package com.example.ui.components

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.room.FloorPlanEntity
import com.example.data.local.room.SavedLocationEntity
import com.example.mapping.HeatmapMetric
import com.example.mapping.LocationHierarchyHelper
import com.example.mapping.LocationNodeCategory
import com.example.mapping.OptionalGpsHelper
import com.example.mapping.ResolvedHeatmapMarker
import com.example.mapping.SignalGrade
import com.example.mapping.SignalHeatmapEngine
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun signalGradeColor(grade: SignalGrade): Color {
    val semantic = HanThemeExtras.semanticColors
    return when (grade) {
        SignalGrade.STRONG -> semantic.success
        SignalGrade.GOOD -> MaterialTheme.colorScheme.primary
        SignalGrade.MODERATE -> semantic.warning
        SignalGrade.WEAK -> MaterialTheme.colorScheme.tertiary
        SignalGrade.VERY_WEAK -> semantic.error
        SignalGrade.NO_MEASUREMENT -> MaterialTheme.colorScheme.outline
    }
}

@Composable
fun SignalGradeChip(
    grade: SignalGrade,
    modifier: Modifier = Modifier
) {
    val c = signalGradeColor(grade)
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = c.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, c.copy(alpha = 0.45f))
    ) {
        Text(
            text = grade.label,
            style = MaterialTheme.typography.labelSmall,
            color = c,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/**
 * Add or Edit hierarchical saved location sheet with strictly optional one-shot GPS tagging.
 * Manual creation always works without location permission.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddOrEditHierarchicalLocationSheet(
    editing: SavedLocationEntity?,
    initialParentId: Long?,
    allLocations: List<SavedLocationEntity>,
    onDismiss: () -> Unit,
    onSave: (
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
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var category by remember(editing) {
        mutableStateOf(editing?.let { LocationNodeCategory.fromKey(it.category) } ?: LocationNodeCategory.ROOM)
    }
    var parentId by remember(editing, initialParentId) {
        mutableStateOf(editing?.parentLocationId ?: initialParentId)
    }
    var description by remember(editing) { mutableStateOf(editing?.description.orEmpty()) }
    var buildingName by remember(editing) { mutableStateOf(editing?.buildingName.orEmpty()) }
    var floorName by remember(editing) { mutableStateOf(editing?.floorName.orEmpty()) }
    var roomName by remember(editing) { mutableStateOf(editing?.roomName.orEmpty()) }
    var latText by remember(editing) { mutableStateOf(editing?.latitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()) }
    var lonText by remember(editing) { mutableStateOf(editing?.longitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()) }
    var gpsStatus by remember { mutableStateOf<String?>(null) }
    var showGpsRationale by remember { mutableStateOf(false) }

    val parentOptions = remember(allLocations, editing) {
        LocationHierarchyHelper.validParentOptions(allLocations, editing?.id)
    }

    fun captureOneShotGps() {
        scope.launch {
            if (!OptionalGpsHelper.isLocationEnabled(context)) {
                gpsStatus = "Location services are turned off. Enter coordinates manually or leave blank."
                return@launch
            }
            val reading = OptionalGpsHelper.readOneShotLastKnown(context)
            if (reading != null) {
                latText = String.format(Locale.US, "%.6f", reading.latitude)
                lonText = String.format(Locale.US, "%.6f", reading.longitude)
                val accuracy = reading.accuracyMeters?.let { "±${Math.round(it)} m" } ?: ""
                val kind = if (reading.isApproximate) "Approximate" else "Precise"
                gpsStatus = "$kind fix captured $accuracy (one-shot, no background tracking)."
            } else {
                gpsStatus = "No recent GPS fix available right now. Manual entry remains available."
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            captureOneShotGps()
        } else {
            gpsStatus = "Location permission declined. Manual saved locations work without GPS."
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (editing == null) "Add Saved Location" else "Edit Location",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Location name *") },
                placeholder = { Text("e.g., Living Room, Ground Floor, My Home") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("p5_loc_name_input")
            )

            Text(
                text = "Category",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LocationNodeCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat.label) },
                        modifier = Modifier.testTag("p5_loc_cat_${cat.storageKey.lowercase()}")
                    )
                }
            }

            if (parentOptions.isNotEmpty()) {
                Text(
                    text = "Parent location (optional hierarchy)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = parentId == null,
                        onClick = { parentId = null },
                        label = { Text("Top level") },
                        modifier = Modifier.testTag("p5_loc_parent_none")
                    )
                    parentOptions.forEach { opt ->
                        FilterChip(
                            selected = parentId == opt.id,
                            onClick = { parentId = opt.id },
                            label = { Text(opt.name) },
                            modifier = Modifier.testTag("p5_loc_parent_${opt.id}")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = buildingName,
                    onValueChange = { buildingName = it },
                    label = { Text("Building") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = floorName,
                    onValueChange = { floorName = it },
                    label = { Text("Floor") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = roomName,
                onValueChange = { roomName = it },
                label = { Text("Room / area label (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Description / notes (optional)") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Optional GPS Coordinates",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "One-shot foreground tag only. Never tracked in background.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (OptionalGpsHelper.hasAnyLocationPermission(context)) {
                            captureOneShotGps()
                        } else {
                            showGpsRationale = true
                        }
                    },
                    modifier = Modifier.testTag("p5_capture_gps_button")
                ) {
                    Icon(Icons.Filled.GpsFixed, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tag GPS")
                }
            }

            if (gpsStatus != null) {
                Text(
                    text = gpsStatus.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = latText,
                    onValueChange = { latText = it },
                    label = { Text("Latitude") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = lonText,
                    onValueChange = { lonText = it },
                    label = { Text("Longitude") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("p5_loc_cancel_button")
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val lat = latText.trim().toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                        val lon = lonText.trim().toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                        onSave(
                            editing?.id,
                            name.trim(),
                            parentId,
                            category,
                            description.ifBlank { null },
                            buildingName.ifBlank { null },
                            floorName.ifBlank { null },
                            roomName.ifBlank { null },
                            if (lat != null && lon != null) lat else null,
                            if (lat != null && lon != null) lon else null
                        )
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("p5_loc_save_button")
                ) {
                    Text(if (editing == null) "Save Location" else "Update")
                }
            }
        }
    }

    if (showGpsRationale) {
        AlertDialog(
            onDismissRequest = { showGpsRationale = false },
            title = { Text("Optional Location Tagging") },
            text = {
                Text(
                    "HAN can tag this saved place with a single foreground GPS reading (approximate or precise). " +
                        "Coordinates stay strictly local on your device and HAN never tracks you in the background."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showGpsRationale = false
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    },
                    modifier = Modifier.testTag("p5_gps_rationale_allow")
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showGpsRationale = false },
                    modifier = Modifier.testTag("p5_gps_rationale_cancel")
                ) {
                    Text("Not now")
                }
            }
        )
    }
}

/**
 * Safe deletion dialog giving the user an explicit choice to preserve or delete measurement history.
 */
@Composable
fun DeleteHierarchicalLocationDialog(
    location: SavedLocationEntity,
    measurementCount: Int,
    onDismiss: () -> Unit,
    onConfirmDelete: (deleteMeasurements: Boolean) -> Unit
) {
    var deleteMeasurements by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete \"${location.name}\"?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Any nested child locations will move up one level in the hierarchy. Floor-plan links to this location will be cleared.",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (measurementCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { deleteMeasurements = !deleteMeasurements }
                            .padding(vertical = 4.dp)
                    ) {
                        Checkbox(
                            checked = deleteMeasurements,
                            onCheckedChange = { deleteMeasurements = it },
                            modifier = Modifier.testTag("p5_delete_measurements_checkbox")
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (deleteMeasurements) {
                                "Also permanently delete $measurementCount measurement record(s)"
                            } else {
                                "Preserve $measurementCount historical measurement record(s) (recommended)"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmDelete(deleteMeasurements) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("p5_confirm_delete_location")
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Create or rename a local floor plan. Uses Android Photo Picker (zero storage permission).
 */
@Composable
fun FloorPlanEditorDialog(
    editing: FloorPlanEntity?,
    buildings: List<SavedLocationEntity>,
    onDismiss: () -> Unit,
    onCreate: (name: String, floorName: String, buildingId: Long?, imageUri: Uri?) -> Unit,
    onRename: (plan: FloorPlanEntity, newName: String, newFloorName: String, buildingId: Long?) -> Unit
) {
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var floorName by remember(editing) { mutableStateOf(editing?.floorName.orEmpty().ifBlank { "Ground Floor" }) }
    var buildingId by remember(editing) { mutableStateOf(editing?.buildingLocationId) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) pickedUri = uri
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "Add Floor Plan" else "Edit Floor Plan") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Plan name *") },
                    placeholder = { Text("e.g., Main Floor Blueprint") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("p5_fp_name_input")
                )
                OutlinedTextField(
                    value = floorName,
                    onValueChange = { floorName = it },
                    label = { Text("Floor label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (buildings.isNotEmpty()) {
                    Text(
                        text = "Associated building (optional)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = buildingId == null,
                            onClick = { buildingId = null },
                            label = { Text("None") }
                        )
                        buildings.forEach { b ->
                            FilterChip(
                                selected = buildingId == b.id,
                                onClick = { buildingId = b.id },
                                label = { Text(b.name) }
                            )
                        }
                    }
                }
                if (editing == null) {
                    OutlinedButton(
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("p5_fp_pick_image_button")
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (pickedUri != null) "Image selected (tap to change)" else "Import Image (optional)")
                    }
                    Text(
                        text = "Leave blank to use a crisp architectural grid blueprint. Images stay strictly in app-private storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim().ifBlank { floorName.trim().ifBlank { "Floor Plan" } }
                    if (editing == null) {
                        onCreate(cleanName, floorName.trim().ifBlank { "Ground Floor" }, buildingId, pickedUri)
                    } else {
                        onRename(editing, cleanName, floorName.trim().ifBlank { "Ground Floor" }, buildingId)
                    }
                },
                enabled = name.isNotBlank() || floorName.isNotBlank(),
                modifier = Modifier.testTag("p5_fp_save_button")
            ) {
                Text(if (editing == null) "Create" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Dialog for picking/creating a marker label & linking to a saved location when placing a marker.
 */
@Composable
fun AddMarkerDialog(
    locations: List<SavedLocationEntity>,
    onDismiss: () -> Unit,
    onConfirm: (locationId: Long?, label: String) -> Unit
) {
    var label by remember { mutableStateOf("Test Point") }
    var selectedLocId by remember { mutableStateOf<Long?>(locations.firstOrNull()?.id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Measurement Marker") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Marker label") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("p5_marker_label_input")
                )
                Text(
                    text = "Link to saved location",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (locations.isEmpty()) {
                    Text(
                        text = "No saved locations yet. You can add this marker unlinked and link it later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    locations.forEach { loc ->
                        val selected = selectedLocId == loc.id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedLocId = loc.id
                                    label = loc.name
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Place,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = loc.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = LocationNodeCategory.fromKey(loc.category).label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedLocId, label.trim().ifBlank { "Test Point" }) },
                modifier = Modifier.testTag("p5_marker_add_confirm")
            ) {
                Text("Place Marker")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Bottom sheet displaying real measured details for a tapped floor-plan marker.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkerDetailBottomSheet(
    marker: ResolvedHeatmapMarker,
    metric: HeatmapMetric,
    isMoving: Boolean,
    isRecording: Boolean,
    onDismiss: () -> Unit,
    onMeasureNow: (locationId: Long) -> Unit,
    onToggleMove: () -> Unit,
    onDelete: (pointId: Long) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = marker.point.label,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = marker.location?.let { "Linked: ${it.name}" } ?: "Not linked to a saved location",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SignalGradeChip(grade = marker.grade)
            }

            HanMetricTile(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = metric.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = SignalHeatmapEngine.formatMetricValue(metric, marker.metricValue),
                    style = HanMonoStyles.Large.copy(color = signalGradeColor(marker.grade))
                )
                Text(
                    text = if (marker.sampleCount > 0) {
                        "${marker.sampleCount} real sample(s) • Last: ${marker.lastTimestamp?.let { formatTimestamp(it) } ?: "Unknown"}"
                    } else {
                        "No measured data for this metric yet"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                marker.measurementMethod?.let { method ->
                    Text(
                        text = "Method: $method",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (marker.location != null) {
                Button(
                    onClick = { onMeasureNow(marker.location.id) },
                    enabled = !isRecording,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("p5_marker_measure_now")
                ) {
                    Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isRecording) "Recording…" else "Measure Live Snapshot Here")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onToggleMove()
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("p5_marker_move_button")
                ) {
                    Icon(Icons.Filled.OpenWith, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isMoving) "Stop Moving" else "Move Marker")
                }
                OutlinedButton(
                    onClick = {
                        onDelete(marker.point.id)
                        onDismiss()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("p5_marker_delete_button")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete")
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}
