package com.example.data.local.room

import com.example.data.local.PlaceCategory
import com.example.data.local.SignalPlace
import com.example.data.telemetry.SignalQuality
import com.example.data.telemetry.classifyDownloadSpeed
import com.example.data.telemetry.classifyRsrpDbm
import com.example.data.telemetry.classifyWifiRssi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room-backed Repository for Saved Signal Places, storing geographical locations
 * (optional validated latitude/longitude + location label) and corresponding
 * network signal quality ratings (1–5 stars + quality label) strictly on-device.
 */
class SavedSignalPlaceRepository(
    private val dao: SavedSignalPlaceDao
) {
    val allEntities: Flow<List<SavedSignalPlaceEntity>> = dao.observeAll()

    val allPlaces: Flow<List<SignalPlace>> = dao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    fun observeByCategory(category: PlaceCategory): Flow<List<SignalPlace>> =
        dao.observeByCategory(category.name).map { list -> list.map { it.toDomain() } }

    fun observeByMinRating(minRating: Int): Flow<List<SignalPlace>> =
        dao.observeByMinRating(minRating.coerceIn(1, 5)).map { list -> list.map { it.toDomain() } }

    suspend fun getAllSnapshot(): List<SignalPlace> =
        dao.getAllSnapshot().map { it.toDomain() }

    suspend fun getById(id: String): SignalPlace? =
        dao.getById(id)?.toDomain()

    /**
     * Safely migrates any legacy JSON-stored places into Room once using IGNORE conflict
     * strategy so existing Room edits or ratings are never overwritten.
     */
    suspend fun migrateFromJsonIfNeeded(legacyPlaces: List<SignalPlace>) {
        if (legacyPlaces.isEmpty()) return
        dao.insertAllIgnore(legacyPlaces.map { it.toEntity() })
    }

    suspend fun savePlace(place: SignalPlace): SignalPlace {
        val now = System.currentTimeMillis()
        val normalizedRating = normalizeRating(place.signalRating)
        val existing = dao.getById(place.id)
        val normalized = place.copy(
            latitude = validateLatitude(place.latitude),
            longitude = validateLongitude(place.longitude),
            locationLabel = place.locationLabel?.trim()?.takeIf { it.isNotEmpty() },
            signalRating = normalizedRating,
            signalQualityLabel = ratingToQualityLabel(normalizedRating),
            createdAtMillis = existing?.createdAtMillis ?: place.createdAtMillis,
            updatedAtMillis = now
        )
        dao.insert(
            normalized.toEntity(
                lastWifiRssiDbm = existing?.lastWifiRssiDbm,
                lastCellularDbm = existing?.lastCellularDbm,
                lastDownloadMbps = existing?.lastDownloadMbps,
                lastTransport = existing?.lastTransport
            )
        )
        return normalized
    }

    suspend fun updatePlace(place: SignalPlace): SignalPlace = savePlace(place)

    suspend fun updateRating(placeId: String, rating: Int?) {
        val normalized = normalizeRating(rating)
        dao.updateRating(
            id = placeId,
            signalRating = normalized,
            signalQualityLabel = ratingToQualityLabel(normalized),
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    /**
     * Updates the cached real-world signal snapshot on a Room place after a measurement.
     * Preserves an explicit user-assigned star rating unless [overwriteUserRating] is true
     * or the place has not been rated yet.
     */
    suspend fun updateFromMeasurement(
        placeId: String,
        wifiRssiDbm: Int?,
        cellularDbm: Int?,
        cellularMetricLabel: String?,
        downloadMbps: Double?,
        transportLabel: String?,
        overwriteUserRating: Boolean = false
    ) {
        val existing = dao.getById(placeId) ?: return
        val (derivedRating, derivedLabel) = deriveSignalRating(
            wifiRssiDbm = wifiRssiDbm,
            cellularDbm = cellularDbm,
            cellularMetricLabel = cellularMetricLabel,
            downloadMbps = downloadMbps
        )
        val finalRating = if (overwriteUserRating || existing.signalRating == null) {
            derivedRating ?: existing.signalRating
        } else {
            existing.signalRating
        }
        val finalLabel = if (finalRating != null) {
            ratingToQualityLabel(finalRating)
        } else {
            derivedLabel
        }
        dao.updateSignalSnapshot(
            id = placeId,
            signalRating = finalRating,
            signalQualityLabel = finalLabel,
            wifiRssiDbm = wifiRssiDbm ?: existing.lastWifiRssiDbm,
            cellularDbm = cellularDbm ?: existing.lastCellularDbm,
            downloadMbps = downloadMbps ?: existing.lastDownloadMbps,
            transport = transportLabel ?: existing.lastTransport,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    suspend fun importPlaces(places: List<SignalPlace>, replaceExisting: Boolean) {
        if (replaceExisting) {
            dao.deleteAll()
        }
        places.forEach { savePlace(it) }
    }

    suspend fun deleteById(id: String) = dao.deleteById(id)

    suspend fun deleteAll() = dao.deleteAll()

    suspend fun count(): Int = dao.count()

    companion object {
        fun normalizeRating(rating: Int?): Int? =
            rating?.takeIf { it in 1..5 }

        fun validateLatitude(value: Double?): Double? =
            value?.takeIf { it.isFinite() && it in -90.0..90.0 }

        fun validateLongitude(value: Double?): Double? =
            value?.takeIf { it.isFinite() && it in -180.0..180.0 }

        fun ratingToQualityLabel(rating: Int?): String = when (rating) {
            5 -> SignalQuality.EXCELLENT.label
            4 -> SignalQuality.GOOD.label
            3 -> SignalQuality.FAIR.label
            2 -> SignalQuality.WEAK.label
            1 -> SignalQuality.POOR.label
            else -> "Unrated"
        }

        fun qualityToRating(quality: SignalQuality): Int? = when (quality) {
            SignalQuality.EXCELLENT -> 5
            SignalQuality.GOOD -> 4
            SignalQuality.FAIR -> 3
            SignalQuality.WEAK -> 2
            SignalQuality.POOR -> 1
            SignalQuality.UNAVAILABLE -> null
        }

        /**
         * Derives an honest 1–5 signal quality rating from actual measured telemetry.
         * Returns `(null, "Unrated")` whenever no real signal or speed reading exists.
         */
        fun deriveSignalRating(
            wifiRssiDbm: Int?,
            cellularDbm: Int? = null,
            cellularMetricLabel: String? = null,
            downloadMbps: Double? = null
        ): Pair<Int?, String> {
            val qualities = mutableListOf<SignalQuality>()
            if (wifiRssiDbm != null) {
                qualities.add(classifyWifiRssi(wifiRssiDbm))
            }
            if (cellularDbm != null && cellularMetricLabel?.contains("RSRP", ignoreCase = true) == true) {
                qualities.add(classifyRsrpDbm(cellularDbm))
            }
            if (downloadMbps != null) {
                qualities.add(classifyDownloadSpeed(downloadMbps))
            }
            val ratings = qualities.mapNotNull { qualityToRating(it) }
            if (ratings.isEmpty()) return null to "Unrated"
            val avg = kotlin.math.round(ratings.average()).toInt().coerceIn(1, 5)
            return avg to ratingToQualityLabel(avg)
        }

        fun SavedSignalPlaceEntity.toDomain(): SignalPlace = SignalPlace(
            id = id,
            name = name,
            building = building,
            floor = floor,
            category = PlaceCategory.fromString(category),
            description = description,
            notes = notes,
            latitude = latitude,
            longitude = longitude,
            locationLabel = locationLabel,
            signalRating = normalizeRating(signalRating),
            signalQualityLabel = signalQualityLabel,
            createdAtMillis = createdAtMillis,
            updatedAtMillis = updatedAtMillis
        )

        fun SignalPlace.toEntity(
            lastWifiRssiDbm: Int? = null,
            lastCellularDbm: Int? = null,
            lastDownloadMbps: Double? = null,
            lastTransport: String? = null
        ): SavedSignalPlaceEntity {
            val safeRating = normalizeRating(signalRating)
            return SavedSignalPlaceEntity(
                id = id,
                name = name.trim().take(80),
                building = building?.trim()?.takeIf { it.isNotEmpty() },
                floor = floor?.trim()?.takeIf { it.isNotEmpty() },
                category = category.name,
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                latitude = validateLatitude(latitude),
                longitude = validateLongitude(longitude),
                locationLabel = locationLabel?.trim()?.takeIf { it.isNotEmpty() },
                signalRating = safeRating,
                signalQualityLabel = signalQualityLabel?.takeIf { it.isNotBlank() } ?: ratingToQualityLabel(safeRating),
                lastWifiRssiDbm = lastWifiRssiDbm,
                lastCellularDbm = lastCellularDbm,
                lastDownloadMbps = lastDownloadMbps,
                lastTransport = lastTransport,
                createdAtMillis = createdAtMillis,
                updatedAtMillis = updatedAtMillis
            )
        }
    }
}
