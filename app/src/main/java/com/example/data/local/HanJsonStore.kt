package com.example.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Local-first JSON file persistence engine (no SQLite/Room, no cloud).
 *
 * Layout inside `rootDir` (typically `files/han-data/`):
 * - places.json
 * - measurements.json
 * - schema.json
 * - backups/last-valid-backup.json
 * - exports/
 *
 * Guarantees:
 * - Single-mutex serialized writes
 * - Validate-before-commit atomic write via `.tmp` + fsync + rename
 * - Automatic backup preservation and corruption recovery
 * - Append-only measurement history (retests never overwrite prior measurements)
 */
class HanJsonStore(private val rootDir: File) {

    private val mutex = Mutex()

    private val placesFile = File(rootDir, "places.json")
    private val measurementsFile = File(rootDir, "measurements.json")
    private val schemaFile = File(rootDir, "schema.json")
    private val backupsDir = File(rootDir, "backups")
    private val lastValidBackupFile = File(backupsDir, "last-valid-backup.json")
    private val exportsDir = File(rootDir, "exports")

    private val _places = MutableStateFlow<List<SignalPlace>>(emptyList())
    val placesFlow: Flow<List<SignalPlace>> = _places.asStateFlow()

    private val _measurements = MutableStateFlow<List<MeasurementRecord>>(emptyList())
    val measurementsFlow: Flow<List<MeasurementRecord>> = _measurements.asStateFlow()

    private val _recoveryWarning = MutableStateFlow<String?>(null)
    val recoveryWarningFlow: Flow<String?> = _recoveryWarning.asStateFlow()

    suspend fun initialize() = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureDirectories()
            var recoveredFromBackup = false
            var unrecoverableCorruption = false

            val loadedPlaces = readPlacesFile(placesFile)
            val loadedMeasurements = readMeasurementsFile(measurementsFile)

            if (loadedPlaces == null || loadedMeasurements == null) {
                val backup = readCombinedBackup(lastValidBackupFile)
                if (backup != null) {
                    _places.value = backup.first
                    _measurements.value = backup.second
                    writePlacesAtomicInternal(backup.first)
                    writeMeasurementsAtomicInternal(backup.second)
                    recoveredFromBackup = true
                } else {
                    if (placesFile.exists() || measurementsFile.exists()) {
                        unrecoverableCorruption = true
                    }
                    _places.value = loadedPlaces ?: emptyList()
                    _measurements.value = loadedMeasurements ?: emptyList()
                    writePlacesAtomicInternal(_places.value)
                    writeMeasurementsAtomicInternal(_measurements.value)
                }
            } else {
                _places.value = loadedPlaces
                _measurements.value = loadedMeasurements
            }

            writeSchemaMetadataInternal()

            _recoveryWarning.value = when {
                recoveredFromBackup ->
                    "Local data was automatically recovered from your last valid backup. Consider exporting a backup in Settings."
                unrecoverableCorruption ->
                    "A corrupted local file could not be restored, so HAN started with a clean local store."
                else -> null
            }
        }
    }

    fun dismissRecoveryWarning() {
        _recoveryWarning.value = null
    }

    fun currentPlaces(): List<SignalPlace> = _places.value
    fun currentMeasurements(): List<MeasurementRecord> = _measurements.value

    suspend fun savePlace(place: SignalPlace): SignalPlace = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cleanedName = place.name.trim().take(80)
            require(cleanedName.isNotEmpty()) { "Place name is required." }
            val normalized = place.copy(
                name = cleanedName,
                building = place.building?.trim()?.takeIf { it.isNotEmpty() },
                floor = place.floor?.trim()?.takeIf { it.isNotEmpty() },
                description = place.description?.trim()?.takeIf { it.isNotEmpty() },
                notes = place.notes?.trim()?.takeIf { it.isNotEmpty() },
                updatedAtMillis = System.currentTimeMillis()
            )
            val updated = listOf(normalized) + _places.value.filterNot { it.id == normalized.id }
            persistSnapshotInternal(updated, _measurements.value)
            normalized
        }
    }

    suspend fun updatePlace(place: SignalPlace): SignalPlace = savePlace(place)

    suspend fun deletePlace(placeId: String, deleteAssociatedMeasurements: Boolean) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val updatedPlaces = _places.value.filterNot { it.id == placeId }
                val updatedMeasurements = if (deleteAssociatedMeasurements) {
                    _measurements.value.filterNot { it.placeId == placeId }
                } else {
                    _measurements.value.map { m ->
                        if (m.placeId == placeId) m.copy(placeId = null) else m
                    }
                }
                persistSnapshotInternal(updatedPlaces, updatedMeasurements)
            }
        }

    /**
     * Strictly append-only measurement persistence: never overwrites existing records.
     */
    suspend fun appendMeasurement(record: MeasurementRecord): MeasurementRecord =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val existingIds = _measurements.value.asSequence().map { it.id }.toSet()
                val uniqueRecord = if (record.id in existingIds) {
                    record.copy(id = java.util.UUID.randomUUID().toString())
                } else {
                    record
                }
                val updatedMeasurements = (listOf(uniqueRecord) + _measurements.value)
                    .sortedByDescending { it.capturedAtMillis }
                val updatedPlaces = if (uniqueRecord.placeId != null) {
                    _places.value.map { p ->
                        if (p.id == uniqueRecord.placeId) {
                            p.copy(updatedAtMillis = maxOf(p.updatedAtMillis, uniqueRecord.capturedAtMillis))
                        } else p
                    }
                } else {
                    _places.value
                }
                persistSnapshotInternal(updatedPlaces, updatedMeasurements)
                uniqueRecord
            }
        }

    suspend fun deleteMeasurement(measurementId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val updated = _measurements.value.filterNot { it.id == measurementId }
            persistSnapshotInternal(_places.value, updated)
        }
    }

    suspend fun deleteAllPlaces(deleteMeasurementsToo: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val updatedMeasurements = if (deleteMeasurementsToo) {
                emptyList()
            } else {
                _measurements.value.map { it.copy(placeId = null) }
            }
            persistSnapshotInternal(emptyList(), updatedMeasurements)
        }
    }

    suspend fun deleteAllMeasurements() = withContext(Dispatchers.IO) {
        mutex.withLock {
            persistSnapshotInternal(_places.value, emptyList())
        }
    }

    suspend fun deleteAllLocalData() = withContext(Dispatchers.IO) {
        mutex.withLock {
            persistSnapshotInternal(emptyList(), emptyList())
        }
    }

    suspend fun importData(
        places: List<SignalPlace>,
        measurements: List<MeasurementRecord>,
        replaceExisting: Boolean
    ): ImportResultSummary = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (replaceExisting) {
                val sortedMeasurements = measurements.sortedByDescending { it.capturedAtMillis }
                persistSnapshotInternal(places, sortedMeasurements)
                ImportResultSummary(
                    importedPlaces = places.size,
                    importedMeasurements = sortedMeasurements.size,
                    skippedRecords = 0,
                    modeLabel = "Replaced local data"
                )
            } else {
                val existingPlaceIds = _places.value.map { it.id }.toSet()
                val newPlaces = places.filter { it.id !in existingPlaceIds }
                val existingMeasIds = _measurements.value.map { it.id }.toSet()
                val newMeasurements = measurements.filter { it.id !in existingMeasIds }
                val mergedPlaces = (_places.value + newPlaces)
                    .sortedByDescending { it.updatedAtMillis }
                val mergedMeasurements = (_measurements.value + newMeasurements)
                    .sortedByDescending { it.capturedAtMillis }
                persistSnapshotInternal(mergedPlaces, mergedMeasurements)
                val skipped = (places.size - newPlaces.size) + (measurements.size - newMeasurements.size)
                ImportResultSummary(
                    importedPlaces = newPlaces.size,
                    importedMeasurements = newMeasurements.size,
                    skippedRecords = skipped,
                    modeLabel = "Merged with local data"
                )
            }
        }
    }

    private fun ensureDirectories() {
        if (!rootDir.exists()) rootDir.mkdirs()
        if (!backupsDir.exists()) backupsDir.mkdirs()
        if (!exportsDir.exists()) exportsDir.mkdirs()
    }

    private fun persistSnapshotInternal(
        places: List<SignalPlace>,
        measurements: List<MeasurementRecord>
    ) {
        ensureDirectories()
        writePlacesAtomicInternal(places)
        writeMeasurementsAtomicInternal(measurements)
        writeCombinedBackupAtomicInternal(places, measurements)
        writeSchemaMetadataInternal()
        _places.value = places
        _measurements.value = measurements
    }

    private fun writePlacesAtomicInternal(places: List<SignalPlace>) {
        val envelope = JSONObject().apply {
            put("schemaVersion", HAN_SCHEMA_VERSION)
            put("updatedAtMillis", System.currentTimeMillis())
            put("places", JSONArray().apply {
                places.forEach { put(HanJsonCodec.placeToJson(it)) }
            })
        }
        writeValidatedJsonAtomic(placesFile, envelope.toString(2))
    }

    private fun writeMeasurementsAtomicInternal(measurements: List<MeasurementRecord>) {
        val envelope = JSONObject().apply {
            put("schemaVersion", HAN_SCHEMA_VERSION)
            put("updatedAtMillis", System.currentTimeMillis())
            put("measurements", JSONArray().apply {
                measurements.forEach { put(HanJsonCodec.measurementToJson(it)) }
            })
        }
        writeValidatedJsonAtomic(measurementsFile, envelope.toString(2))
    }

    private fun writeCombinedBackupAtomicInternal(
        places: List<SignalPlace>,
        measurements: List<MeasurementRecord>
    ) {
        val envelope = JSONObject().apply {
            put("format", "han-backup")
            put("schemaVersion", HAN_SCHEMA_VERSION)
            put("savedAtMillis", System.currentTimeMillis())
            put("places", JSONArray().apply {
                places.forEach { put(HanJsonCodec.placeToJson(it)) }
            })
            put("measurements", JSONArray().apply {
                measurements.forEach { put(HanJsonCodec.measurementToJson(it)) }
            })
        }
        writeValidatedJsonAtomic(lastValidBackupFile, envelope.toString(2))
    }

    private fun writeSchemaMetadataInternal() {
        val schema = JSONObject().apply {
            put("schemaVersion", HAN_SCHEMA_VERSION)
            put("format", "han-local-store")
            put("updatedAtMillis", System.currentTimeMillis())
        }
        writeValidatedJsonAtomic(schemaFile, schema.toString(2))
    }

    private fun writeValidatedJsonAtomic(targetFile: File, serializedJson: String) {
        // Step 1: Parse back before writing to guarantee valid JSON
        JSONObject(serializedJson)

        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        FileOutputStream(tmpFile).use { fos ->
            fos.write(serializedJson.toByteArray(Charsets.UTF_8))
            fos.flush()
            runCatching { fos.fd.sync() }
        }
        if (targetFile.exists()) {
            if (!tmpFile.renameTo(targetFile)) {
                targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
            }
        } else {
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
        }
    }

    private fun readPlacesFile(file: File): List<SignalPlace>? {
        if (!file.exists()) return emptyList()
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val version = root.optInt("schemaVersion", 1)
            if (version > HAN_SCHEMA_VERSION) error("Unsupported schema version $version")
            val array = root.optJSONArray("places") ?: JSONArray()
            buildList {
                for (i in 0 until array.length()) {
                    HanJsonCodec.placeFromJson(array.getJSONObject(i))?.let { add(it) }
                }
            }.sortedByDescending { it.updatedAtMillis }
        }.getOrNull()
    }

    private fun readMeasurementsFile(file: File): List<MeasurementRecord>? {
        if (!file.exists()) return emptyList()
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val version = root.optInt("schemaVersion", 1)
            if (version > HAN_SCHEMA_VERSION) error("Unsupported schema version $version")
            val array = root.optJSONArray("measurements") ?: JSONArray()
            buildList {
                for (i in 0 until array.length()) {
                    HanJsonCodec.measurementFromJson(array.getJSONObject(i))?.let { add(it) }
                }
            }.sortedByDescending { it.capturedAtMillis }
        }.getOrNull()
    }

    private fun readCombinedBackup(file: File): Pair<List<SignalPlace>, List<MeasurementRecord>>? {
        if (!file.exists()) return null
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val placesArr = root.optJSONArray("places") ?: JSONArray()
            val measArr = root.optJSONArray("measurements") ?: JSONArray()
            val places = buildList {
                for (i in 0 until placesArr.length()) {
                    HanJsonCodec.placeFromJson(placesArr.getJSONObject(i))?.let { add(it) }
                }
            }.sortedByDescending { it.updatedAtMillis }
            val measurements = buildList {
                for (i in 0 until measArr.length()) {
                    HanJsonCodec.measurementFromJson(measArr.getJSONObject(i))?.let { add(it) }
                }
            }.sortedByDescending { it.capturedAtMillis }
            places to measurements
        }.getOrNull()
    }
}

object HanJsonCodec {

    fun placeToJson(place: SignalPlace): JSONObject = JSONObject().apply {
        put("id", place.id)
        put("name", place.name)
        putNullable("building", place.building)
        putNullable("floor", place.floor)
        put("category", place.category.name)
        putNullable("description", place.description)
        putNullable("notes", place.notes)
        putNullable("latitude", place.latitude)
        putNullable("longitude", place.longitude)
        putNullable("locationLabel", place.locationLabel)
        putNullable("signalRating", place.signalRating)
        putNullable("signalQualityLabel", place.signalQualityLabel)
        put("createdAtMillis", place.createdAtMillis)
        put("updatedAtMillis", place.updatedAtMillis)
        put("schemaVersion", place.schemaVersion)
    }

    fun placeFromJson(obj: JSONObject): SignalPlace? {
        val name = obj.optString("name", "").trim()
        if (name.isEmpty()) return null
        val id = obj.optString("id", "").trim().ifEmpty { java.util.UUID.randomUUID().toString() }
        val now = System.currentTimeMillis()
        val rawRating = if (obj.has("signalRating") && !obj.isNull("signalRating")) {
            obj.optInt("signalRating", -1).takeIf { it in 1..5 }
        } else null
        return SignalPlace(
            id = id,
            name = name.take(80),
            building = obj.optNullableString("building"),
            floor = obj.optNullableString("floor"),
            category = PlaceCategory.fromString(obj.optNullableString("category")),
            description = obj.optNullableString("description"),
            notes = obj.optNullableString("notes"),
            latitude = obj.optNullableDouble("latitude"),
            longitude = obj.optNullableDouble("longitude"),
            locationLabel = obj.optNullableString("locationLabel"),
            signalRating = rawRating,
            signalQualityLabel = obj.optNullableString("signalQualityLabel"),
            createdAtMillis = obj.optLong("createdAtMillis", now),
            updatedAtMillis = obj.optLong("updatedAtMillis", now),
            schemaVersion = obj.optInt("schemaVersion", HAN_SCHEMA_VERSION)
        )
    }

    fun measurementToJson(m: MeasurementRecord): JSONObject = JSONObject().apply {
        put("id", m.id)
        putNullable("placeId", m.placeId)
        put("placeName", m.placeName)
        put("capturedAtMillis", m.capturedAtMillis)
        put("captureMode", m.captureMode.name)
        put("transport", m.transport.name)
        putNullable("hasInternetCapability", m.hasInternetCapability)
        putNullable("validatedInternet", m.validatedInternet)
        putNullable("isMetered", m.isMetered)
        putNullable("networkLabel", m.networkLabel)

        putNullable("wifiConnected", m.wifiConnected)
        putNullable("wifiSsid", m.wifiSsid)
        putNullable("wifiRssiDbm", m.wifiRssiDbm)
        putNullable("wifiFrequencyMhz", m.wifiFrequencyMhz)
        putNullable("wifiChannel", m.wifiChannel)
        putNullable("wifiBand", m.wifiBand)
        putNullable("wifiStandard", m.wifiStandard)
        putNullable("wifiLinkSpeedMbps", m.wifiLinkSpeedMbps)
        put("wifiStatus", m.wifiStatus.name)
        put("wifiSource", m.wifiSource.name)

        putNullable("cellularConnected", m.cellularConnected)
        putNullable("cellularOperator", m.cellularOperator)
        putNullable("cellularSimSlot", m.cellularSimSlot)
        putNullable("cellularType", m.cellularType)
        putNullable("cellularGenericDbm", m.cellularGenericDbm)
        putNullable("lteRsrpDbm", m.lteRsrpDbm)
        putNullable("lteRsrqDb", m.lteRsrqDb)
        putNullable("lteRssnrDb", m.lteRssnrDb)
        putNullable("nrSsRsrpDbm", m.nrSsRsrpDbm)
        putNullable("nrSsRsrqDb", m.nrSsRsrqDb)
        putNullable("nrSsSinrDb", m.nrSsSinrDb)
        put("cellularStatus", m.cellularStatus.name)
        put("cellularSource", m.cellularSource.name)

        putNullable("downloadMbps", m.downloadMbps)
        putNullable("uploadMbps", m.uploadMbps)
        putNullable("pingMs", m.pingMs)
        putNullable("jitterMs", m.jitterMs)
        putNullable("packetLossPercent", m.packetLossPercent)
        putNullable("testDurationMs", m.testDurationMs)
        putNullable("endpointLabel", m.endpointLabel)
        put("internetStatus", m.internetStatus.name)
        put("internetSource", m.internetSource.name)

        put("stability", m.stability.name)
        put("deviceSummary", m.deviceSummary)
        put("availabilityNotes", JSONArray(m.availabilityNotes))
        put("schemaVersion", m.schemaVersion)
    }

    fun measurementFromJson(obj: JSONObject): MeasurementRecord? {
        val id = obj.optString("id", "").trim().ifEmpty { return null }
        val capturedAt = obj.optLong("capturedAtMillis", -1L)
        if (capturedAt <= 0L) return null
        val notesArr = obj.optJSONArray("availabilityNotes")
        val notes = buildList {
            if (notesArr != null) {
                for (i in 0 until notesArr.length()) {
                    notesArr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }
        return MeasurementRecord(
            id = id,
            placeId = obj.optNullableString("placeId"),
            placeName = obj.optString("placeName", "Unassigned Measurement"),
            capturedAtMillis = capturedAt,
            captureMode = CaptureMode.fromString(obj.optNullableString("captureMode")),
            transport = NetworkTransport.fromString(obj.optNullableString("transport")),
            hasInternetCapability = obj.optNullableBoolean("hasInternetCapability"),
            validatedInternet = obj.optNullableBoolean("validatedInternet"),
            isMetered = obj.optNullableBoolean("isMetered"),
            networkLabel = obj.optNullableString("networkLabel"),
            wifiConnected = obj.optNullableBoolean("wifiConnected"),
            wifiSsid = obj.optNullableString("wifiSsid"),
            wifiRssiDbm = obj.optNullableInt("wifiRssiDbm"),
            wifiFrequencyMhz = obj.optNullableInt("wifiFrequencyMhz"),
            wifiChannel = obj.optNullableInt("wifiChannel"),
            wifiBand = obj.optNullableString("wifiBand"),
            wifiStandard = obj.optNullableString("wifiStandard"),
            wifiLinkSpeedMbps = obj.optNullableInt("wifiLinkSpeedMbps"),
            wifiStatus = parseEnum(obj.optNullableString("wifiStatus"), MetricStatus.UNAVAILABLE),
            wifiSource = parseEnum(obj.optNullableString("wifiSource"), MetricSource.ANDROID_WIFI_API),
            cellularConnected = obj.optNullableBoolean("cellularConnected"),
            cellularOperator = obj.optNullableString("cellularOperator"),
            cellularSimSlot = obj.optNullableInt("cellularSimSlot"),
            cellularType = obj.optNullableString("cellularType"),
            cellularGenericDbm = obj.optNullableInt("cellularGenericDbm"),
            lteRsrpDbm = obj.optNullableInt("lteRsrpDbm"),
            lteRsrqDb = obj.optNullableInt("lteRsrqDb"),
            lteRssnrDb = obj.optNullableInt("lteRssnrDb"),
            nrSsRsrpDbm = obj.optNullableInt("nrSsRsrpDbm"),
            nrSsRsrqDb = obj.optNullableInt("nrSsRsrqDb"),
            nrSsSinrDb = obj.optNullableInt("nrSsSinrDb"),
            cellularStatus = parseEnum(obj.optNullableString("cellularStatus"), MetricStatus.UNAVAILABLE),
            cellularSource = parseEnum(obj.optNullableString("cellularSource"), MetricSource.ANDROID_TELEPHONY_API),
            downloadMbps = obj.optNullableDouble("downloadMbps"),
            uploadMbps = obj.optNullableDouble("uploadMbps"),
            pingMs = obj.optNullableDouble("pingMs"),
            jitterMs = obj.optNullableDouble("jitterMs"),
            packetLossPercent = obj.optNullableDouble("packetLossPercent"),
            testDurationMs = obj.optNullableLong("testDurationMs"),
            endpointLabel = obj.optNullableString("endpointLabel"),
            internetStatus = parseEnum(obj.optNullableString("internetStatus"), MetricStatus.UNAVAILABLE),
            internetSource = parseEnum(obj.optNullableString("internetSource"), MetricSource.SPEED_TEST_ENGINE),
            stability = StabilityLevel.fromString(obj.optNullableString("stability")),
            deviceSummary = obj.optString("deviceSummary", ""),
            availabilityNotes = notes,
            schemaVersion = obj.optInt("schemaVersion", HAN_SCHEMA_VERSION)
        )
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    private fun JSONObject.putNullable(key: String, value: Any?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key, "").takeIf { it.isNotEmpty() }
    }

    private fun JSONObject.optNullableInt(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return runCatching { getInt(key) }.getOrNull()
    }

    private fun JSONObject.optNullableLong(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return runCatching { getLong(key) }.getOrNull()
    }

    private fun JSONObject.optNullableDouble(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        return runCatching { getDouble(key) }.getOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }
    }

    private fun JSONObject.optNullableBoolean(key: String): Boolean? {
        if (!has(key) || isNull(key)) return null
        return runCatching { getBoolean(key) }.getOrNull()
    }
}
