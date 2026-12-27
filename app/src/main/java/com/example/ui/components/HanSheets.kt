package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.R
import com.example.data.local.CaptureMode
import com.example.data.local.MeasurementRecord
import com.example.data.local.PlaceAggregates
import com.example.data.local.PlaceCategory
import com.example.data.local.SignalPlace
import com.example.data.local.SpeedUnit
import com.example.data.telemetry.LiveNetworkSnapshot
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.classifyWifiRssi
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import android.Manifest
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.text.input.KeyboardType
import com.example.data.local.room.SavedSignalPlaceRepository
import com.example.mapping.OptionalGpsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveOrEditPlaceBottomSheet(
    snapshot: NetworkSnapshot,
    editingPlace: SignalPlace? = null,
    onDismiss: () -> Unit,
    onCreatePlace: (
        name: String,
        building: String,
        floor: String,
        category: PlaceCategory,
        notes: String,
        captureMode: CaptureMode,
        latitude: Double?,
        longitude: Double?,
        locationLabel: String,
        signalRating: Int?
    ) -> Unit,
    onEditPlace: (
        existing: SignalPlace,
        name: String,
        building: String,
        floor: String,
        category: PlaceCategory,
        notes: String,
        latitude: Double?,
        longitude: Double?,
        locationLabel: String,
        signalRating: Int?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by rememberSaveable(editingPlace?.id) { mutableStateOf(editingPlace?.name ?: "") }
    var building by rememberSaveable(editingPlace?.id) { mutableStateOf(editingPlace?.building ?: "") }
    var floor by rememberSaveable(editingPlace?.id) { mutableStateOf(editingPlace?.floor ?: "") }
    var category by rememberSaveable(editingPlace?.id) { mutableStateOf(editingPlace?.category ?: PlaceCategory.HOME) }
    var notes by rememberSaveable(editingPlace?.id) { mutableStateOf(editingPlace?.notes ?: "") }
    var locationLabel by rememberSaveable(editingPlace?.id) { mutableStateOf(editingPlace?.locationLabel ?: "") }
    var latitudeInput by rememberSaveable(editingPlace?.id) {
        mutableStateOf(editingPlace?.latitude?.let { String.format(Locale.US, "%.6f", it) } ?: "")
    }
    var longitudeInput by rememberSaveable(editingPlace?.id) {
        mutableStateOf(editingPlace?.longitude?.let { String.format(Locale.US, "%.6f", it) } ?: "")
    }
    var signalRating by rememberSaveable(editingPlace?.id) {
        mutableStateOf<Int?>(
            editingPlace?.signalRating ?: SavedSignalPlaceRepository.deriveSignalRating(
                wifiRssiDbm = snapshot.wifiRssiDbm,
                cellularDbm = snapshot.primaryCellularDbm,
                cellularMetricLabel = snapshot.primaryCellularMetricLabel,
                downloadMbps = null
            ).first
        )
    }
    var gpsStatusMessage by remember { mutableStateOf<String?>(null) }
    var isFetchingGps by remember { mutableStateOf(false) }
    var captureMode by rememberSaveable { mutableStateOf(CaptureMode.LIVE_SNAPSHOT) }

    val parsedLat = remember(latitudeInput) {
        val trimmed = latitudeInput.trim()
        if (trimmed.isEmpty()) null else trimmed.toDoubleOrNull()?.let { SavedSignalPlaceRepository.validateLatitude(it) }
    }
    val parsedLon = remember(longitudeInput) {
        val trimmed = longitudeInput.trim()
        if (trimmed.isEmpty()) null else trimmed.toDoubleOrNull()?.let { SavedSignalPlaceRepository.validateLongitude(it) }
    }
    val isLatInvalid = latitudeInput.trim().isNotEmpty() && parsedLat == null
    val isLonInvalid = longitudeInput.trim().isNotEmpty() && parsedLon == null

    fun fetchCurrentGps() {
        if (!OptionalGpsHelper.isLocationEnabled(context)) {
            gpsStatusMessage = "Location services are turned off. Enter coordinates manually or enable GPS."
            return
        }
        isFetchingGps = true
        gpsStatusMessage = "Reading one-shot location fix..."
        scope.launch {
            val reading = OptionalGpsHelper.readOneShotLastKnown(context)
            isFetchingGps = false
            if (reading != null) {
                latitudeInput = String.format(Locale.US, "%.6f", reading.latitude)
                longitudeInput = String.format(Locale.US, "%.6f", reading.longitude)
                val accText = reading.accuracyMeters?.let { " (±${it.toInt()} m)" } ?: ""
                val approxTag = if (reading.isApproximate) " • Approximate" else ""
                gpsStatusMessage = "GPS captured from ${reading.provider}$accText$approxTag"
            } else {
                gpsStatusMessage = "No recent GPS fix available on this device. Enter coordinates manually."
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchCurrentGps()
        } else {
            gpsStatusMessage = "Location permission denied. You can still enter coordinates manually."
        }
    }

    val isEdit = editingPlace != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isEdit) "Edit Signal Place" else stringResource(R.string.action_save_this_location),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Saved locally in Room database • Optional GPS",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close_sheet))
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 80) name = it },
                label = { Text("Place Name *") },
                placeholder = { Text("e.g. Room 202, Library, Bedroom") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_place_name_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = building,
                    onValueChange = { building = it },
                    label = { Text("Building (optional)") },
                    placeholder = { Text("Block B") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_place_building_input")
                )
                OutlinedTextField(
                    value = floor,
                    onValueChange = { floor = it },
                    label = { Text("Floor (optional)") },
                    placeholder = { Text("2nd") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(0.7f)
                        .testTag("save_place_floor_input")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlaceCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) },
                            modifier = Modifier.testTag("save_cat_${cat.name.lowercase()}")
                        )
                    }
                }
            }

            if (!isEdit) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Initial Capture Mode",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CaptureMode.entries.forEach { mode ->
                            FilterChip(
                                selected = captureMode == mode,
                                onClick = { captureMode = mode },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("capture_mode_${mode.name.lowercase()}")
                            )
                        }
                    }
                    Text(
                        text = captureMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Live observed preview
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Current Device Observation",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Transport: ${snapshot.activeTransport} • Wi-Fi: ${snapshot.wifiRssiDbm?.let { "$it dBm" } ?: "Unavailable"} • Mobile: ${snapshot.primaryCellularDbm?.let { "$it dBm" } ?: snapshot.cellularState.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Geographical Location (optional)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Geographical Location (optional)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                if (OptionalGpsHelper.hasAnyLocationPermission(context)) {
                                    fetchCurrentGps()
                                } else {
                                    locationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                            },
                            enabled = !isFetchingGps,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("btn_use_current_gps")
                        ) {
                            if (isFetchingGps) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.MyLocation,
                                    contentDescription = "Use current GPS coordinates",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Use GPS", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    OutlinedTextField(
                        value = locationLabel,
                        onValueChange = { if (it.length <= 120) locationLabel = it },
                        label = { Text("Location / Address Label") },
                        placeholder = { Text("e.g. Main Campus, North Gate") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_place_location_label_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = latitudeInput,
                            onValueChange = { latitudeInput = it },
                            label = { Text("Latitude") },
                            placeholder = { Text("-90 to 90") },
                            singleLine = true,
                            isError = isLatInvalid,
                            supportingText = if (isLatInvalid) {
                                { Text("Enter -90 to 90") }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_place_lat_input")
                        )
                        OutlinedTextField(
                            value = longitudeInput,
                            onValueChange = { longitudeInput = it },
                            label = { Text("Longitude") },
                            placeholder = { Text("-180 to 180") },
                            singleLine = true,
                            isError = isLonInvalid,
                            supportingText = if (isLonInvalid) {
                                { Text("Enter -180 to 180") }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_place_lon_input")
                        )
                    }

                    gpsStatusMessage?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("save_place_gps_status")
                        )
                    }
                }
            }

            // Network Signal Quality Rating (1–5 stars)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Signal Quality Rating",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = SavedSignalPlaceRepository.ratingToQualityLabel(signalRating),
                            style = MaterialTheme.typography.labelMedium,
                            color = signalRatingColor(signalRating),
                            modifier = Modifier.testTag("save_place_rating_label")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        (1..5).forEach { star ->
                            val selected = (signalRating ?: 0) >= star
                            IconButton(
                                onClick = {
                                    signalRating = if (signalRating == star) null else star
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("signal_rating_star_$star")
                            ) {
                                Icon(
                                    imageVector = if (selected) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                    contentDescription = "Rate signal $star out of 5 stars",
                                    tint = if (selected) signalRatingColor(signalRating) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = {
                                signalRating = SavedSignalPlaceRepository.deriveSignalRating(
                                    wifiRssiDbm = snapshot.wifiRssiDbm,
                                    cellularDbm = snapshot.primaryCellularDbm,
                                    cellularMetricLabel = snapshot.primaryCellularMetricLabel,
                                    downloadMbps = null
                                ).first
                            },
                            label = { Text("Auto (live signal)") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("signal_rating_auto_chip")
                        )
                        AssistChip(
                            onClick = { signalRating = null },
                            label = { Text("Clear") },
                            modifier = Modifier.testTag("signal_rating_clear_chip")
                        )
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (optional)") },
                placeholder = { Text("e.g. Near north window, concrete wall to router") },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_place_notes_input")
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = HanThemeExtras.semanticColors.success,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.local_storage_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        if (editingPlace != null) {
                            onEditPlace(
                                editingPlace,
                                name,
                                building,
                                floor,
                                category,
                                notes,
                                parsedLat,
                                parsedLon,
                                locationLabel,
                                signalRating
                            )
                        } else {
                            onCreatePlace(
                                name,
                                building,
                                floor,
                                category,
                                notes,
                                captureMode,
                                parsedLat,
                                parsedLon,
                                locationLabel,
                                signalRating
                            )
                        }
                        onDismiss()
                    },
                    enabled = name.trim().isNotEmpty() && !isLatInvalid && !isLonInvalid,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("confirm_save_location_button")
                ) {
                    Text(if (isEdit) "Save Changes" else stringResource(R.string.action_save_location))
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceDetailBottomSheet(
    aggregates: PlaceAggregates,
    speedUnit: SpeedUnit,
    onDismiss: () -> Unit,
    onRetest: (SignalPlace, CaptureMode) -> Unit,
    onEdit: (SignalPlace) -> Unit,
    onDelete: (SignalPlace, Boolean) -> Unit,
    onBuildPlaceJsonExport: suspend (String) -> String = { "" },
    onShowFeedback: (String, FeedbackType) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val place = aggregates.place
    var selectedRetestMode by remember { mutableStateOf(CaptureMode.COMPLETE_TEST) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteWithMeasurements by remember { mutableStateOf(true) }

    val exportPlaceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = runCatching {
                    val json = onBuildPlaceJsonExport(place.id)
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

    val wifiSeries = remember(aggregates.measurements) {
        aggregates.measurements.reversed().mapNotNull { it.wifiRssiDbm?.toDouble() }
    }
    val speedSeries = remember(aggregates.measurements) {
        aggregates.measurements.reversed().mapNotNull { it.downloadMbps }
    }
    val pingSeries = remember(aggregates.measurements) {
        aggregates.measurements.reversed().mapNotNull { it.pingMs }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = place.name,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val subtitle = buildString {
                        append(place.category.label)
                        place.building?.let { append(" • $it") }
                        place.floor?.let { append(" • Floor $it") }
                        append(" • ${aggregates.measurements.size} test(s)")
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = { onEdit(place) }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit place")
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close_sheet))
                    }
                }
            }

            // Stored Geographical Location & Signal Quality Rating
            val hasGeo = !place.locationLabel.isNullOrBlank() || (place.latitude != null && place.longitude != null)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            (1..5).forEach { star ->
                                Icon(
                                    imageVector = if ((place.signalRating ?: 0) >= star) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                    contentDescription = null,
                                    tint = if ((place.signalRating ?: 0) >= star) signalRatingColor(place.signalRating) else MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = place.signalQualityLabel
                                    ?: SavedSignalPlaceRepository.ratingToQualityLabel(place.signalRating),
                                style = MaterialTheme.typography.labelMedium,
                                color = signalRatingColor(place.signalRating)
                            )
                        }
                    }

                    if (hasGeo) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Column {
                                place.locationLabel?.takeIf { it.isNotBlank() }?.let { label ->
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (place.latitude != null && place.longitude != null) {
                                    Text(
                                        text = String.format(Locale.US, "%.5f, %.5f", place.latitude, place.longitude),
                                        style = HanMonoStyles.Small,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "No GPS coordinates saved for this place.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!place.notes.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = place.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Latest / Best / Average Summary Tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Wi-Fi RSSI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = aggregates.latestWifiRssiDbm?.let { "$it dBm" } ?: "Unavailable",
                        style = HanMonoStyles.Medium,
                        color = qualityForegroundColor(classifyWifiRssi(aggregates.latestWifiRssiDbm))
                    )
                    Text(
                        text = aggregates.bestWifiRssiDbm?.let { "Best $it • Avg ${aggregates.avgWifiRssiDbm?.toInt()}" } ?: "No Wi-Fi data",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HanMetricTile(modifier = Modifier.weight(1f)) {
                    Text("Download", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = aggregates.latestDownloadMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "Not tested",
                        style = HanMonoStyles.Medium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = aggregates.bestDownloadMbps?.let {
                            val trend = aggregates.downloadTrendMbps?.let { d ->
                                val sign = if (d >= 0) "+" else ""
                                " ($sign${String.format(Locale.US, "%.1f", d)})"
                            } ?: ""
                            "Best ${formatSpeedValue(it, speedUnit)}$trend"
                        } ?: "Run speed test",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (wifiSeries.size >= 2) {
                HanMetricTile(modifier = Modifier.fillMaxWidth()) {
                    Text("Wi-Fi Signal Trend (${wifiSeries.size} readings)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MiniLineHistoryChart(
                        values = wifiSeries,
                        lineColor = MaterialTheme.colorScheme.secondary,
                        contentDescriptionText = "Wi-Fi signal history chart for ${place.name}"
                    )
                }
            }

            if (speedSeries.size >= 2) {
                HanMetricTile(modifier = Modifier.fillMaxWidth()) {
                    Text("Download Speed Trend (${speedSeries.size} tests)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MiniLineHistoryChart(
                        values = speedSeries,
                        lineColor = HanThemeExtras.semanticColors.success,
                        contentDescriptionText = "Download speed history chart for ${place.name}"
                    )
                }
            }

            if (pingSeries.size >= 2) {
                HanMetricTile(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Ping Trend (${pingSeries.size} tests • Best ${aggregates.bestPingMs?.let { String.format(Locale.US, "%.1f", it) } ?: "—"} ms)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    MiniLineHistoryChart(
                        values = pingSeries,
                        lineColor = HanThemeExtras.semanticColors.warning,
                        contentDescriptionText = "Ping latency history chart for ${place.name}"
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    val safeSlug = place.name.lowercase(Locale.US)
                        .replace(Regex("[^a-z0-9]+"), "-")
                        .trim('-')
                        .ifBlank { "place" }
                    exportPlaceLauncher.launch("han-$safeSlug-report.json")
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("detail_export_place_report_button")
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Export Place Report (JSON)")
            }

            // Append-only Retest section
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Run New Test (appends without overwriting history)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CaptureMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedRetestMode == mode,
                            onClick = { selectedRetestMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("detail_delete_place_button")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = {
                        onRetest(place, selectedRetestMode)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("detail_retest_place_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Run ${selectedRetestMode.label}")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(
                text = "Measurement History (${aggregates.measurements.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (aggregates.measurements.isEmpty()) {
                Text(
                    text = "No measurements recorded for this place yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                aggregates.measurements.forEach { m ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${m.captureMode.label} • ${m.transport.label}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = formatTimestampFull(m.capturedAtMillis),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val metricsLine = buildList {
                                m.wifiRssiDbm?.let { add("Wi-Fi $it dBm") }
                                m.nrSsRsrpDbm?.let { add("5G NR $it dBm") }
                                    ?: m.lteRsrpDbm?.let { add("LTE RSRP $it dBm") }
                                    ?: m.cellularGenericDbm?.let { add("Cell $it dBm") }
                                m.downloadMbps?.let { add("Down ${formatSpeedWithUnit(it, speedUnit)}") }
                                m.uploadMbps?.let { add("Up ${formatSpeedWithUnit(it, speedUnit)}") }
                                m.pingMs?.let { add("Ping ${String.format(Locale.US, "%.1f", it)} ms") }
                            }.ifEmpty { listOf("Snapshot recorded (hardware metrics unavailable)") }
                            Text(
                                text = metricsLine.joinToString(" • "),
                                style = HanMonoStyles.Small,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Status: Wi-Fi ${m.wifiStatus.label} • Mobile ${m.cellularStatus.label} • Speed ${m.internetStatus.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete ${place.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This removes the saved place locally on this device.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = deleteWithMeasurements,
                            onCheckedChange = { deleteWithMeasurements = it }
                        )
                        Text(
                            text = "Also delete its ${aggregates.measurements.size} measurement(s)",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(place, deleteWithMeasurements)
                        onDismiss()
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeasurementDetailBottomSheet(
    record: MeasurementRecord,
    speedUnit: SpeedUnit,
    onDismiss: () -> Unit,
    onDelete: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.placeName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${record.captureMode.label} • ${record.transport.label} • ${formatTimestampFull(record.capturedAtMillis)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close_sheet))
                }
            }

            DetailSectionCard("Internet Throughput & Latency") {
                DetailRow("Status / Source", "${record.internetStatus.label} (${record.internetSource.label})")
                DetailRow("Download", record.downloadMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "Unavailable")
                DetailRow("Upload", record.uploadMbps?.let { formatSpeedWithUnit(it, speedUnit) } ?: "Unavailable")
                DetailRow("Median Ping", record.pingMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "Unavailable")
                DetailRow("Jitter", record.jitterMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "Unavailable")
                DetailRow("Packet Loss", record.packetLossPercent?.let { "${String.format(Locale.US, "%.1f", it)}%" } ?: "Unavailable")
                DetailRow("Stability", record.stability.label)
                record.endpointLabel?.let { DetailRow("Test Endpoint", it) }
                record.testDurationMs?.let { DetailRow("Duration", "${String.format(Locale.US, "%.1f", it / 1000.0)} s") }
            }

            DetailSectionCard("Wi-Fi Telemetry") {
                DetailRow("Status / Source", "${record.wifiStatus.label} (${record.wifiSource.label})")
                DetailRow("SSID", record.wifiSsid ?: "Unavailable")
                DetailRow("RSSI", record.wifiRssiDbm?.let { "$it dBm" } ?: "Unavailable")
                DetailRow("Band / Channel", listOfNotNull(record.wifiBand, record.wifiChannel?.let { "Ch $it" }).joinToString(" • ").ifEmpty { "Unavailable" })
                DetailRow("Frequency", record.wifiFrequencyMhz?.let { "$it MHz" } ?: "Unavailable")
                DetailRow("Standard / Link", listOfNotNull(record.wifiStandard, record.wifiLinkSpeedMbps?.let { "$it Mbps" }).joinToString(" • ").ifEmpty { "Unavailable" })
            }

            DetailSectionCard("Cellular Radio Telemetry") {
                DetailRow("Status / Source", "${record.cellularStatus.label} (${record.cellularSource.label})")
                DetailRow("Operator / Type", listOfNotNull(record.cellularOperator, record.cellularType).joinToString(" • ").ifEmpty { "Unavailable" })
                DetailRow("5G NR SS-RSRP / RSRQ / SINR", listOfNotNull(
                    record.nrSsRsrpDbm?.let { "$it dBm" },
                    record.nrSsRsrqDb?.let { "$it dB" },
                    record.nrSsSinrDb?.let { "$it dB" }
                ).joinToString(" / ").ifEmpty { "Unavailable" })
                DetailRow("LTE RSRP / RSRQ / RSSNR", listOfNotNull(
                    record.lteRsrpDbm?.let { "$it dBm" },
                    record.lteRsrqDb?.let { "$it dB" },
                    record.lteRssnrDb?.let { "$it dB" }
                ).joinToString(" / ").ifEmpty { "Unavailable" })
                DetailRow("Generic Cellular dBm", record.cellularGenericDbm?.let { "$it dBm" } ?: "Unavailable")
            }

            DetailSectionCard("Environment & Audit Metadata") {
                DetailRow(
                    "Validated Internet",
                    when (record.validatedInternet) {
                        true -> "Yes"
                        false -> "No"
                        null -> "Unavailable"
                    }
                )
                DetailRow(
                    "Metered Connection",
                    when (record.isMetered) {
                        true -> "Yes"
                        false -> "No"
                        null -> "Unavailable"
                    }
                )
                DetailRow("Record ID", record.id.take(12))
                if (record.deviceSummary.isNotBlank()) {
                    DetailRow("Device", record.deviceSummary)
                }
                if (record.availabilityNotes.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Availability notes: ${record.availabilityNotes.joinToString(" ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(
                    onClick = {
                        onDelete(record.id)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("measurement_detail_delete_button")
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete Record", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun DetailSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            content()
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.45f)
        )
        Text(
            text = value,
            style = HanMonoStyles.Small,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.55f)
        )
    }
}

/**
 * Spec Section 26.11: Save the current live monitoring snapshot to an existing saved place
 * or create a new named place. Preserves the actual captured timestamp, statuses, and sources,
 * and disables save when no actual observations exist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveCurrentMeasurementBottomSheet(
    liveSnapshot: LiveNetworkSnapshot,
    existingPlaces: List<SignalPlace>,
    speedUnit: SpeedUnit,
    onDismiss: () -> Unit,
    onSaveToExistingPlace: (SignalPlace) -> Unit,
    onSaveToNewPlace: (
        name: String,
        building: String,
        floor: String,
        category: PlaceCategory,
        notes: String
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var useExisting by rememberSaveable(existingPlaces.isNotEmpty()) {
        mutableStateOf(existingPlaces.isNotEmpty())
    }
    var selectedPlaceId by rememberSaveable(existingPlaces.size) {
        mutableStateOf(existingPlaces.firstOrNull()?.id)
    }
    var newName by rememberSaveable { mutableStateOf("") }
    var building by rememberSaveable { mutableStateOf("") }
    var floor by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(PlaceCategory.HOME) }
    var notes by rememberSaveable { mutableStateOf("") }

    val selectedPlace = existingPlaces.firstOrNull { it.id == selectedPlaceId }
    val canSave = liveSnapshot.hasAnyActualObservation && if (useExisting) {
        selectedPlace != null
    } else {
        newName.trim().isNotEmpty()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Save Current Measurement",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Appends observed live metrics locally without overwriting earlier tests.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close_sheet))
                }
            }

            // Live observation summary card
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Captured ${formatTimestampFull(liveSnapshot.capturedAtMillis)} • ${liveSnapshot.network.activeTransport}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Passive APIs — Wi-Fi: ${liveSnapshot.network.wifiRssiDbm?.let { "$it dBm" } ?: "Unavailable"} • Cellular: ${liveSnapshot.network.primaryCellularDbm?.let { "$it dBm" } ?: liveSnapshot.network.cellularState.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val speedLine = buildList {
                        liveSnapshot.lastActualDownloadMbps?.let { add("Down ${formatSpeedWithUnit(it, speedUnit)}") }
                        liveSnapshot.lastActualUploadMbps?.let { add("Up ${formatSpeedWithUnit(it, speedUnit)}") }
                        liveSnapshot.lastActualPingMs?.let { add("Ping ${String.format(Locale.US, "%.1f", it)} ms") }
                    }.joinToString(" • ")
                    Text(
                        text = if (speedLine.isNotEmpty()) {
                            "Active HTTP Test — $speedLine"
                        } else {
                            "Active HTTP Test — Not measured (missing fields stay Unavailable, never 0)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (existingPlaces.isNotEmpty()) {
                    FilterChip(
                        selected = useExisting,
                        onClick = { useExisting = true },
                        label = { Text("Existing Place (${existingPlaces.size})") },
                        modifier = Modifier.testTag("save_live_tab_existing")
                    )
                }
                FilterChip(
                    selected = !useExisting,
                    onClick = { useExisting = false },
                    label = { Text("New Place") },
                    modifier = Modifier.testTag("save_live_tab_new")
                )
            }

            if (useExisting && existingPlaces.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Choose a saved place",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        existingPlaces.forEach { place ->
                            FilterChip(
                                selected = selectedPlaceId == place.id,
                                onClick = { selectedPlaceId = place.id },
                                label = { Text(place.name) }
                            )
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { if (it.length <= 80) newName = it },
                    label = { Text("New Place Name *") },
                    placeholder = { Text("e.g. Conference Room A, Living Room") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_live_new_place_name")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = building,
                        onValueChange = { building = it },
                        label = { Text("Building") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = floor,
                        onValueChange = { floor = it },
                        label = { Text("Floor") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(0.7f)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlaceCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!liveSnapshot.hasAnyActualObservation) {
                Text(
                    text = "Waiting for an actual network observation before saving.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        if (useExisting && selectedPlace != null) {
                            onSaveToExistingPlace(selectedPlace)
                            onDismiss()
                        } else if (!useExisting && newName.trim().isNotEmpty()) {
                            onSaveToNewPlace(newName, building, floor, category, notes)
                            onDismiss()
                        }
                    },
                    enabled = canSave,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("confirm_save_live_measurement_button")
                ) {
                    Text("Save Snapshot")
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
