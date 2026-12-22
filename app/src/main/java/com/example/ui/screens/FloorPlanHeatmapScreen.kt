package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.local.room.FloorPlanEntity
import com.example.data.local.room.MeasurementPointEntity
import com.example.data.local.room.SavedLocationEntity
import com.example.mapping.FloorPlanImageStorage
import com.example.mapping.HeatmapMetric
import com.example.mapping.HeatmapTransportFilter
import com.example.mapping.LocationNodeCategory
import com.example.mapping.Phase5UiState
import com.example.mapping.ResolvedHeatmapMarker
import com.example.mapping.SignalGrade
import com.example.mapping.SignalHeatmapEngine
import com.example.ui.components.AddMarkerDialog
import com.example.ui.components.FloorPlanEditorDialog
import com.example.ui.components.HanCard
import com.example.ui.components.MarkerDetailBottomSheet
import com.example.ui.components.signalGradeColor
import com.example.ui.theme.HanThemeExtras
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Phase 5 Interactive Floor Plan & Signal Heatmap Screen.
 * 100% local rendering, zero map API keys, zero cloud image storage.
 * Falls back cleanly to a crisp architectural blueprint grid when no image is attached or missing.
 */
@Composable
fun FloorPlanHeatmapScreen(
    state: Phase5UiState,
    imageStorage: FloorPlanImageStorage,
    onSelectFloorPlan: (Long) -> Unit,
    onCreateFloorPlan: (name: String, floorName: String, buildingId: Long?, imageUri: Uri?) -> Unit,
    onRenameFloorPlan: (plan: FloorPlanEntity, newName: String, newFloorName: String, buildingId: Long?) -> Unit,
    onReplaceFloorPlanImage: (plan: FloorPlanEntity, uri: Uri) -> Unit,
    onDeleteFloorPlan: (plan: FloorPlanEntity) -> Unit,
    onAddMarker: (floorPlanId: Long, locationId: Long?, label: String, nx: Float, ny: Float) -> Unit,
    onMoveMarker: (point: MeasurementPointEntity, nx: Float, ny: Float) -> Unit,
    onDeleteMarker: (pointId: Long) -> Unit,
    onMeasureAtLocation: (locationId: Long) -> Unit,
    onSelectMetric: (HeatmapMetric) -> Unit,
    onSelectTransport: (HeatmapTransportFilter) -> Unit,
    onToggleInterpolation: (Boolean) -> Unit,
    onOpenHierarchy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activePlan = remember(state.floorPlans, state.selectedFloorPlanId) {
        state.floorPlans.firstOrNull { it.id == state.selectedFloorPlanId } ?: state.floorPlans.firstOrNull()
    }
    val buildings = remember(state.savedLocations) {
        state.savedLocations.filter {
            LocationNodeCategory.fromKey(it.category) == LocationNodeCategory.BUILDING
        }
    }
    val planPoints = remember(state.measurementPoints, activePlan) {
        if (activePlan == null) emptyList()
        else state.measurementPoints.filter { it.floorPlanId == activePlan.id }
    }
    val resolvedMarkers = remember(planPoints, state.savedLocations, state.locationMeasurements, state.selectedMetric, state.selectedTransport) {
        SignalHeatmapEngine.resolveMarkers(
            points = planPoints,
            locations = state.savedLocations,
            measurements = state.locationMeasurements,
            metric = state.selectedMetric,
            transport = state.selectedTransport
        )
    }
    val measuredMarkerCount = remember(resolvedMarkers) {
        resolvedMarkers.count { it.sampleCount > 0 && it.normalizedScore != null }
    }
    val idwCells = remember(resolvedMarkers, state.showEstimatedInterpolation) {
        if (state.showEstimatedInterpolation) SignalHeatmapEngine.computeIdwField(resolvedMarkers)
        else emptyList()
    }

    var loadedBitmap by remember(activePlan?.imagePath) { mutableStateOf<Bitmap?>(null) }
    var imageMissing by remember(activePlan?.imagePath) { mutableStateOf(false) }

    LaunchedEffect(activePlan?.imagePath) {
        val path = activePlan?.imagePath
        if (path.isNullOrBlank()) {
            loadedBitmap = null
            imageMissing = false
        } else {
            val bmp = imageStorage.loadDownsampled(path)
            loadedBitmap = bmp
            imageMissing = (bmp == null)
        }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingPlan by remember { mutableStateOf<FloorPlanEntity?>(null) }
    var pendingDeletePlan by remember { mutableStateOf<FloorPlanEntity?>(null) }
    var addMarkerMode by remember { mutableStateOf(false) }
    var pendingMarkerCoords by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var movingMarkerId by remember { mutableStateOf<Long?>(null) }
    var selectedMarker by remember { mutableStateOf<ResolvedHeatmapMarker?>(null) }

    // Zoom & pan state
    var scale by remember(activePlan?.id) { mutableFloatStateOf(1f) }
    var offsetX by remember(activePlan?.id) { mutableFloatStateOf(0f) }
    var offsetY by remember(activePlan?.id) { mutableFloatStateOf(0f) }

    val replaceImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && activePlan != null) {
            onReplaceFloorPlanImage(activePlan, uri)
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
            // Top Floor Plan Selector
            item {
                HanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Local Floor Plans",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Offline mapping • Zero API keys",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { showCreateDialog = true },
                            modifier = Modifier.testTag("p5_add_floor_plan_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New Plan")
                        }
                    }

                    if (state.floorPlans.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            state.floorPlans.forEach { plan ->
                                FilterChip(
                                    selected = activePlan?.id == plan.id,
                                    onClick = { onSelectFloorPlan(plan.id) },
                                    label = { Text("${plan.name} (${plan.floorName})") },
                                    leadingIcon = {
                                        Icon(
                                            if (plan.imagePath != null) Icons.Filled.Image else Icons.Filled.GridOn,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("p5_fp_chip_${plan.id}")
                                )
                            }
                        }
                    }
                }
            }

            if (activePlan == null) {
                item {
                    HanCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Layers,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "No floor plans yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Create a floor plan with an imported image or a blank architectural blueprint grid, then place real measurement markers.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { showCreateDialog = true },
                                    modifier = Modifier.testTag("p5_empty_create_fp_button")
                                ) {
                                    Text("Create Floor Plan")
                                }
                                OutlinedButton(
                                    onClick = onOpenHierarchy,
                                    modifier = Modifier.testTag("p5_empty_open_hierarchy_button")
                                ) {
                                    Text("Manage Places")
                                }
                            }
                        }
                    }
                }
            } else {
                // Metric & Transport Filters
                item {
                    HanCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Heatmap Metric",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                HeatmapTransportFilter.entries.forEach { tf ->
                                    FilterChip(
                                        selected = state.selectedTransport == tf,
                                        onClick = { onSelectTransport(tf) },
                                        label = { Text(tf.label) },
                                        modifier = Modifier.testTag("p5_transport_${tf.name.lowercase()}")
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
                            HeatmapMetric.entries.forEach { metric ->
                                FilterChip(
                                    selected = state.selectedMetric == metric,
                                    onClick = { onSelectMetric(metric) },
                                    label = { Text(metric.shortLabel) },
                                    modifier = Modifier.testTag("p5_metric_${metric.name.lowercase()}")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Estimated Heatmap Overlay (IDW)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (measuredMarkerCount < SignalHeatmapEngine.MIN_POINTS_FOR_INTERPOLATION) {
                                        "Needs at least 2 measured markers for estimation"
                                    } else {
                                        "Translucent estimates between real points only"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.showEstimatedInterpolation,
                                onCheckedChange = onToggleInterpolation,
                                modifier = Modifier.testTag("p5_interpolation_switch")
                            )
                        }
                    }
                }

                // Interactive Canvas Card
                item {
                    HanCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activePlan.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        addMarkerMode -> "Tap anywhere on the floor plan to place a marker"
                                        movingMarkerId != null -> "Drag the highlighted marker or tap destination"
                                        else -> "${resolvedMarkers.size} marker(s) • $measuredMarkerCount measured"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (addMarkerMode || movingMarkerId != null) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            if (state.showEstimatedInterpolation && idwCells.isNotEmpty()) {
                                Surface(
                                    shape = CircleShape,
                                    color = HanThemeExtras.semanticColors.warningContainer
                                ) {
                                    Text(
                                        text = "Estimated",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HanThemeExtras.semanticColors.onWarningContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        if (imageMissing) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = HanThemeExtras.semanticColors.warningContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Saved image file is missing — showing architectural blueprint grid. Tap Replace Image to restore.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HanThemeExtras.semanticColors.onWarningContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        FloorPlanCanvasBox(
                            bitmap = loadedBitmap,
                            markers = resolvedMarkers,
                            idwCells = idwCells,
                            metric = state.selectedMetric,
                            addMarkerMode = addMarkerMode,
                            movingMarkerId = movingMarkerId,
                            scale = scale,
                            offsetX = offsetX,
                            offsetY = offsetY,
                            onTransform = { zoom, pan ->
                                scale = (scale * zoom).coerceIn(1f, 3.5f)
                                if (scale <= 1.01f) {
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    offsetX = (offsetX + pan.x).coerceIn(-600f, 600f)
                                    offsetY = (offsetY + pan.y).coerceIn(-500f, 500f)
                                }
                            },
                            onTapNormalized = { nx, ny ->
                                when {
                                    movingMarkerId != null -> {
                                        val moving = planPoints.firstOrNull { it.id == movingMarkerId }
                                        if (moving != null) {
                                            onMoveMarker(moving, nx, ny)
                                        }
                                        movingMarkerId = null
                                    }
                                    addMarkerMode -> {
                                        pendingMarkerCoords = nx to ny
                                        addMarkerMode = false
                                    }
                                    else -> {
                                        val nearest = resolvedMarkers.minByOrNull { m ->
                                            hypot(
                                                (m.point.normalizedX - nx).toDouble(),
                                                (m.point.normalizedY - ny).toDouble()
                                            )
                                        }
                                        if (nearest != null) {
                                            val dist = hypot(
                                                (nearest.point.normalizedX - nx).toDouble(),
                                                (nearest.point.normalizedY - ny).toDouble()
                                            )
                                            if (dist < 0.085) {
                                                selectedMarker = nearest
                                            }
                                        }
                                    }
                                }
                            }
                        )

                        // Controls Bar (Marker Mode, Zoom, Plan Actions)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = addMarkerMode,
                                onClick = {
                                    movingMarkerId = null
                                    addMarkerMode = !addMarkerMode
                                },
                                label = { Text(if (addMarkerMode) "Tap Map to Place" else "Add Marker") },
                                leadingIcon = {
                                    Icon(Icons.Filled.AddLocationAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                modifier = Modifier.testTag("p5_toggle_add_marker")
                            )
                            IconButton(
                                onClick = { scale = (scale + 0.4f).coerceAtMost(3.5f) },
                                modifier = Modifier.testTag("p5_zoom_in")
                            ) {
                                Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in")
                            }
                            IconButton(
                                onClick = {
                                    scale = (scale - 0.4f).coerceAtLeast(1f)
                                    if (scale <= 1.01f) {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                },
                                modifier = Modifier.testTag("p5_zoom_out")
                            ) {
                                Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out")
                            }
                            IconButton(
                                onClick = {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                },
                                modifier = Modifier.testTag("p5_zoom_reset")
                            ) {
                                Icon(Icons.Filled.CenterFocusStrong, contentDescription = "Reset zoom")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    replaceImagePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("p5_replace_image_button")
                            ) {
                                Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Replace Image")
                            }
                            OutlinedButton(
                                onClick = { editingPlan = activePlan },
                                modifier = Modifier.testTag("p5_rename_fp_button")
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit floor plan", modifier = Modifier.size(16.dp))
                            }
                            OutlinedButton(
                                onClick = { pendingDeletePlan = activePlan },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.testTag("p5_delete_fp_button")
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete floor plan", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Metric-Specific Legend
                item {
                    val bands = remember(state.selectedMetric) {
                        SignalHeatmapEngine.legendBandsFor(state.selectedMetric)
                    }
                    HanCard {
                        Text(
                            text = "${state.selectedMetric.label} Thresholds",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            bands.forEach { band ->
                                val c = signalGradeColor(band.grade)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, c.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(c)
                                        )
                                        Column {
                                            Text(
                                                text = band.grade.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = band.rangeLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            text = "Real markers show measured averages. Dashed or translucent regions appear only when IDW estimation is enabled with 2+ measured points.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showCreateDialog || editingPlan != null) {
        FloorPlanEditorDialog(
            editing = editingPlan,
            buildings = buildings,
            onDismiss = {
                showCreateDialog = false
                editingPlan = null
            },
            onCreate = { name, floorName, buildingId, uri ->
                onCreateFloorPlan(name, floorName, buildingId, uri)
                showCreateDialog = false
            },
            onRename = { plan, newName, newFloor, bId ->
                onRenameFloorPlan(plan, newName, newFloor, bId)
                editingPlan = null
            }
        )
    }

    pendingDeletePlan?.let { plan ->
        AlertDialog(
            onDismissRequest = { pendingDeletePlan = null },
            title = { Text("Delete \"${plan.name}\"?") },
            text = {
                Text("This removes the floor plan image and its marker pins. Saved locations and their historical measurements remain preserved.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFloorPlan(plan)
                        pendingDeletePlan = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("p5_confirm_delete_fp")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletePlan = null }) { Text("Cancel") }
            }
        )
    }

    pendingMarkerCoords?.let { (nx, ny) ->
        if (activePlan != null) {
            AddMarkerDialog(
                locations = state.savedLocations,
                onDismiss = { pendingMarkerCoords = null },
                onConfirm = { locId, label ->
                    onAddMarker(activePlan.id, locId, label, nx, ny)
                    pendingMarkerCoords = null
                }
            )
        }
    }

    selectedMarker?.let { marker ->
        // Keep marker fresh if a new measurement was just saved
        val fresh = resolvedMarkers.firstOrNull { it.point.id == marker.point.id } ?: marker
        MarkerDetailBottomSheet(
            marker = fresh,
            metric = state.selectedMetric,
            isMoving = movingMarkerId == fresh.point.id,
            isRecording = state.isRecordingMeasurement,
            onDismiss = { selectedMarker = null },
            onMeasureNow = onMeasureAtLocation,
            onToggleMove = {
                movingMarkerId = if (movingMarkerId == fresh.point.id) null else fresh.point.id
                addMarkerMode = false
            },
            onDelete = onDeleteMarker
        )
    }
}

@Composable
private fun FloorPlanCanvasBox(
    bitmap: Bitmap?,
    markers: List<ResolvedHeatmapMarker>,
    idwCells: List<com.example.mapping.IdwCell>,
    metric: HeatmapMetric,
    addMarkerMode: Boolean,
    movingMarkerId: Long?,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
    onTransform: (zoom: Float, pan: Offset) -> Unit,
    onTapNormalized: (nx: Float, ny: Float) -> Unit
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val majorGridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val semantic = HanThemeExtras.semanticColors
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val outline = MaterialTheme.colorScheme.outline
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLowest

    fun gradeColor(g: SignalGrade): Color = when (g) {
        SignalGrade.STRONG -> semantic.success
        SignalGrade.GOOD -> primary
        SignalGrade.MODERATE -> semantic.warning
        SignalGrade.WEAK -> tertiary
        SignalGrade.VERY_WEAK -> semantic.error
        SignalGrade.NO_MEASUREMENT -> outline
    }

    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.35f)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .onSizeChanged { boxSize = it }
            .pointerInput(addMarkerMode, movingMarkerId) {
                detectTransformGestures { _, pan, zoom, _ ->
                    onTransform(zoom, pan)
                }
            }
            .pointerInput(addMarkerMode, movingMarkerId, markers) {
                detectTapGestures { pos ->
                    if (boxSize.width > 0 && boxSize.height > 0) {
                        val nx = (pos.x / boxSize.width.toFloat()).coerceIn(0.02f, 0.98f)
                        val ny = (pos.y / boxSize.height.toFloat()).coerceIn(0.02f, 0.98f)
                        onTapNormalized(nx, ny)
                    }
                }
            }
            .testTag("p5_floor_plan_canvas")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY
                )
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Layer 1: Local bitmap OR crisp architectural blueprint grid
                if (bitmap != null && !bitmap.isRecycled) {
                    drawImage(
                        image = bitmap.asImageBitmap(),
                        dstSize = IntSize(w.roundToInt(), h.roundToInt())
                    )
                } else {
                    val minorCols = 16
                    val minorRows = 12
                    for (i in 0..minorCols) {
                        val x = w * (i / minorCols.toFloat())
                        drawLine(
                            color = if (i % 4 == 0) majorGridColor else gridColor,
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = if (i % 4 == 0) 2f else 1f
                        )
                    }
                    for (j in 0..minorRows) {
                        val y = h * (j / minorRows.toFloat())
                        drawLine(
                            color = if (j % 4 == 0) majorGridColor else gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = if (j % 4 == 0) 2f else 1f
                        )
                    }
                }

                // Layer 2: Optional translucent IDW estimated overlay (explicitly labeled in UI)
                if (idwCells.isNotEmpty()) {
                    val cellW = w / 20f
                    val cellH = h / 14f
                    idwCells.forEach { cell ->
                        drawRect(
                            color = gradeColor(cell.grade).copy(alpha = 0.24f),
                            topLeft = Offset(cell.normalizedX * w - cellW / 2f, cell.normalizedY * h - cellH / 2f),
                            size = Size(cellW + 1f, cellH + 1f)
                        )
                    }
                }

                // Layer 3: Real measured point halos & border rings
                markers.forEach { marker ->
                    val cx = marker.point.normalizedX * w
                    val cy = marker.point.normalizedY * h
                    val c = gradeColor(marker.grade)
                    val isMoving = movingMarkerId == marker.point.id

                    if (marker.sampleCount > 0) {
                        drawCircle(
                            color = c.copy(alpha = 0.22f),
                            radius = 34f,
                            center = Offset(cx, cy)
                        )
                    }
                    drawCircle(
                        color = surfaceColor,
                        radius = if (isMoving) 24f else 20f,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = c,
                        radius = if (isMoving) 24f else 20f,
                        center = Offset(cx, cy),
                        style = Stroke(width = if (isMoving) 5f else 3.5f)
                    )
                }
            }

            // Accessible value badges aligned directly over normalized marker coordinates
            if (boxSize.width > 0 && boxSize.height > 0) {
                markers.forEach { marker ->
                    val px = (marker.point.normalizedX * boxSize.width).roundToInt()
                    val py = (marker.point.normalizedY * boxSize.height).roundToInt()
                    val labelValue = SignalHeatmapEngine.formatShortMetric(metric, marker.metricValue)
                    val c = signalGradeColor(marker.grade)

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, c.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .padding(0.dp)
                            .graphicsLayer {
                                translationX = (px - 36).coerceIn(4, (boxSize.width - 76).coerceAtLeast(4)).toFloat()
                                translationY = (py + 18).coerceIn(4, (boxSize.height - 34).coerceAtLeast(4)).toFloat()
                            }
                    ) {
                        Text(
                            text = "${marker.point.label.take(10)}: $labelValue",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
