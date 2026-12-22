package com.example.mapping

import android.net.Uri
import com.example.data.local.NetworkTransport
import com.example.data.local.room.FloorPlanDao
import com.example.data.local.room.FloorPlanEntity
import com.example.data.local.room.LocationMeasurementDao
import com.example.data.local.room.LocationMeasurementEntity
import com.example.data.local.room.MeasurementPointDao
import com.example.data.local.room.MeasurementPointEntity
import com.example.data.local.room.SavedLocationDao
import com.example.data.local.room.SavedLocationEntity
import com.example.data.telemetry.NetworkSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Local offline repository for Phase 5 Smart Signal Mapping & Location Intelligence.
 * All writes and image I/O execute on Dispatchers.IO. Zero cloud/network dependencies.
 */
class SignalMappingRepository(
    private val savedLocationDao: SavedLocationDao,
    private val floorPlanDao: FloorPlanDao,
    private val measurementPointDao: MeasurementPointDao,
    private val locationMeasurementDao: LocationMeasurementDao,
    val imageStorage: FloorPlanImageStorage
) {
    fun observeLocations(): Flow<List<SavedLocationEntity>> = savedLocationDao.observeAll()
    fun observeFloorPlans(): Flow<List<FloorPlanEntity>> = floorPlanDao.observeAll()
    fun observeMeasurementPoints(): Flow<List<MeasurementPointEntity>> = measurementPointDao.observeAll()
    fun observeMeasurements(limit: Int = 500): Flow<List<LocationMeasurementEntity>> =
        locationMeasurementDao.observeRecent(limit)

    suspend fun saveLocation(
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
    ): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Location name is required" }

        val all = savedLocationDao.getAllSnapshot()
        val safeParentId = if (LocationHierarchyHelper.isValidParent(editingId, parentLocationId, all)) {
            parentLocationId
        } else {
            null
        }
        val now = System.currentTimeMillis()

        if (editingId == null) {
            savedLocationDao.insert(
                SavedLocationEntity(
                    name = cleanName,
                    parentLocationId = safeParentId,
                    category = category.storageKey,
                    description = description?.trim()?.takeIf { it.isNotEmpty() },
                    buildingName = buildingName?.trim()?.takeIf { it.isNotEmpty() },
                    floorName = floorName?.trim()?.takeIf { it.isNotEmpty() },
                    roomName = roomName?.trim()?.takeIf { it.isNotEmpty() },
                    latitude = latitude,
                    longitude = longitude,
                    createdAt = now,
                    updatedAt = now
                )
            )
        } else {
            val existing = savedLocationDao.getById(editingId)
            val createdAt = existing?.createdAt ?: now
            savedLocationDao.update(
                SavedLocationEntity(
                    id = editingId,
                    name = cleanName,
                    parentLocationId = safeParentId,
                    category = category.storageKey,
                    description = description?.trim()?.takeIf { it.isNotEmpty() },
                    buildingName = buildingName?.trim()?.takeIf { it.isNotEmpty() },
                    floorName = floorName?.trim()?.takeIf { it.isNotEmpty() },
                    roomName = roomName?.trim()?.takeIf { it.isNotEmpty() },
                    latitude = latitude,
                    longitude = longitude,
                    createdAt = createdAt,
                    updatedAt = now
                )
            )
            editingId
        }
    }

    /**
     * Deletes a location safely:
     * - Reparents direct child locations to the deleted location's parent so no hierarchy is silently lost.
     * - Clears floor-plan building and marker location references.
     * - Explicitly preserves (detaches) or deletes associated measurements based on user choice.
     */
    suspend fun deleteLocation(locationId: Long, deleteMeasurements: Boolean) =
        withContext(Dispatchers.IO) {
            val existing = savedLocationDao.getById(locationId) ?: return@withContext
            savedLocationDao.reparentChildren(oldParentId = locationId, newParentId = existing.parentLocationId)
            floorPlanDao.clearBuildingRef(locationId)
            measurementPointDao.clearLocationRef(locationId)
            if (deleteMeasurements) {
                locationMeasurementDao.deleteByLocation(locationId)
            } else {
                locationMeasurementDao.detachFromLocation(locationId)
            }
            savedLocationDao.deleteById(locationId)
        }

    suspend fun createFloorPlan(
        name: String,
        floorName: String,
        buildingLocationId: Long?,
        imageUri: Uri?
    ): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim().ifBlank { floorName.trim().ifBlank { "Floor Plan" } }
        val cleanFloor = floorName.trim().ifBlank { "Ground Floor" }
        val savedPath = imageUri?.let { imageStorage.importFromUri(it) }
        val now = System.currentTimeMillis()
        floorPlanDao.insert(
            FloorPlanEntity(
                buildingLocationId = buildingLocationId,
                floorName = cleanFloor,
                name = cleanName,
                imagePath = savedPath,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun renameFloorPlan(plan: FloorPlanEntity, newName: String, newFloorName: String, buildingLocationId: Long?) =
        withContext(Dispatchers.IO) {
            floorPlanDao.update(
                plan.copy(
                    name = newName.trim().ifBlank { plan.name },
                    floorName = newFloorName.trim().ifBlank { plan.floorName },
                    buildingLocationId = buildingLocationId,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

    suspend fun replaceFloorPlanImage(plan: FloorPlanEntity, newImageUri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            val newPath = imageStorage.importFromUri(newImageUri) ?: return@withContext false
            val oldPath = plan.imagePath
            floorPlanDao.update(plan.copy(imagePath = newPath, updatedAt = System.currentTimeMillis()))
            if (oldPath != null && oldPath != newPath) {
                imageStorage.deleteImage(oldPath)
            }
            true
        }

    suspend fun deleteFloorPlan(plan: FloorPlanEntity) = withContext(Dispatchers.IO) {
        measurementPointDao.deleteByFloorPlan(plan.id)
        floorPlanDao.deleteById(plan.id)
        imageStorage.deleteImage(plan.imagePath)
    }

    suspend fun addMeasurementPoint(
        floorPlanId: Long,
        locationId: Long?,
        label: String,
        normalizedX: Float,
        normalizedY: Float
    ): Long = withContext(Dispatchers.IO) {
        measurementPointDao.insert(
            MeasurementPointEntity(
                floorPlanId = floorPlanId,
                locationId = locationId,
                label = label.trim().ifBlank { "Test Point" },
                normalizedX = normalizedX.coerceIn(0.02f, 0.98f),
                normalizedY = normalizedY.coerceIn(0.02f, 0.98f),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun moveMeasurementPoint(point: MeasurementPointEntity, normalizedX: Float, normalizedY: Float) =
        withContext(Dispatchers.IO) {
            measurementPointDao.update(
                point.copy(
                    normalizedX = normalizedX.coerceIn(0.02f, 0.98f),
                    normalizedY = normalizedY.coerceIn(0.02f, 0.98f)
                )
            )
        }

    suspend fun updateMeasurementPointLink(point: MeasurementPointEntity, locationId: Long?, label: String) =
        withContext(Dispatchers.IO) {
            measurementPointDao.update(
                point.copy(
                    locationId = locationId,
                    label = label.trim().ifBlank { point.label }
                )
            )
        }

    suspend fun deleteMeasurementPoint(pointId: Long) = withContext(Dispatchers.IO) {
        measurementPointDao.deleteById(pointId)
    }

    /**
     * Records a genuine, append-only location measurement from live Android telemetry
     * and optional latest measured diagnostics/speed values. Unavailable metrics stay null.
     */
    suspend fun recordMeasurement(
        locationId: Long,
        snapshot: NetworkSnapshot,
        downloadMbps: Double? = null,
        uploadMbps: Double? = null,
        latencyMs: Double? = null,
        jitterMs: Double? = null,
        probeFailureRate: Double? = null,
        measurementMethod: String = "Live Snapshot",
        sourceDiagnosticId: Long? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): Long = withContext(Dispatchers.IO) {
        val networkTypeLabel = when (snapshot.transport) {
            NetworkTransport.WIFI -> "Wi-Fi"
            NetworkTransport.CELLULAR -> "Mobile"
            NetworkTransport.ETHERNET -> "Ethernet"
            NetworkTransport.VPN -> "VPN"
            NetworkTransport.BLUETOOTH -> "Bluetooth"
            NetworkTransport.NONE -> "Offline"
            NetworkTransport.UNKNOWN -> "Unknown"
        }

        val stabilityLabel = when {
            !snapshot.isOnline -> "UNSTABLE"
            probeFailureRate != null && probeFailureRate > 5.0 -> "UNSTABLE"
            jitterMs != null && jitterMs > 40.0 -> "UNSTABLE"
            jitterMs != null && jitterMs >= 18.0 -> "VARIABLE"
            snapshot.isValidated -> "STABLE"
            else -> "VARIABLE"
        }

        locationMeasurementDao.insert(
            LocationMeasurementEntity(
                locationId = locationId,
                measurementTimestamp = System.currentTimeMillis(),
                networkType = networkTypeLabel,
                downloadSpeed = downloadMbps,
                uploadSpeed = uploadMbps,
                latency = latencyMs,
                jitter = jitterMs,
                probeFailureRate = probeFailureRate,
                wifiRssi = if (snapshot.wifiConnected) snapshot.wifiRssiDbm else null,
                wifiFrequency = if (snapshot.wifiConnected) snapshot.wifiFrequencyMhz else null,
                wifiChannel = if (snapshot.wifiConnected) snapshot.wifiChannel else null,
                cellularDbm = snapshot.primaryCellularDbm,
                cellularMetricLabel = if (snapshot.primaryCellularDbm != null) snapshot.primaryCellularMetricLabel else null,
                stability = stabilityLabel,
                internetAvailable = if (snapshot.isOnline) snapshot.isValidated else false,
                measurementMethod = measurementMethod,
                sourceDiagnosticId = sourceDiagnosticId,
                latitude = latitude,
                longitude = longitude
            )
        )
    }

    suspend fun deleteMeasurementRecord(id: Long) = withContext(Dispatchers.IO) {
        locationMeasurementDao.deleteById(id)
    }
}
