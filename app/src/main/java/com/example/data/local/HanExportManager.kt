package com.example.data.local

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Local report export (versioned JSON + RFC-4180 CSV) and validated JSON import.
 * Preserves unavailable states as empty/null — never converts missing metrics to zero.
 */
object HanExportManager {

    const val EXPORT_FORMAT = "han-export"

    private val CSV_HEADERS = listOf(
        "measurement_id",
        "place_id",
        "place_name",
        "captured_at",
        "capture_mode",
        "transport",
        "wifi_rssi_dbm",
        "wifi_frequency_mhz",
        "wifi_channel",
        "cellular_type",
        "generic_cellular_dbm",
        "lte_rsrp_dbm",
        "nr_ss_rsrp_dbm",
        "download_mbps",
        "upload_mbps",
        "ping_ms",
        "jitter_ms",
        "packet_loss_percent"
    )

    fun formatIsoUtc(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(millis))
    }

    fun buildJsonExport(
        places: List<SignalPlace>,
        measurements: List<MeasurementRecord>,
        settings: HanSettings
    ): String {
        val root = JSONObject().apply {
            put("format", EXPORT_FORMAT)
            put("schemaVersion", HAN_SCHEMA_VERSION)
            put("exportedAt", formatIsoUtc(System.currentTimeMillis()))
            put("places", JSONArray().apply {
                places.forEach { put(HanJsonCodec.placeToJson(it)) }
            })
            put("measurements", JSONArray().apply {
                measurements.forEach { put(HanJsonCodec.measurementToJson(it)) }
            })
            put("settings", JSONObject().apply {
                put("themeMode", settings.themeMode.name)
                put("refreshIntervalSec", settings.refreshIntervalSec)
                put("speedUnit", settings.speedUnit.name)
                put("showUnavailableMetrics", settings.showUnavailableMetrics)
                put("confirmBeforeDelete", settings.confirmBeforeDelete)
                put("defaultPingHost", settings.defaultPingHost)
            })
        }
        return root.toString(2)
    }

    fun buildCsvExport(measurements: List<MeasurementRecord>): String {
        val sb = StringBuilder()
        sb.appendLine(CSV_HEADERS.joinToString(","))
        measurements.forEach { m ->
            val row = listOf(
                m.id,
                m.placeId.orEmpty(),
                m.placeName,
                formatIsoUtc(m.capturedAtMillis),
                m.captureMode.name,
                m.transport.name,
                m.wifiRssiDbm?.toString().orEmpty(),
                m.wifiFrequencyMhz?.toString().orEmpty(),
                m.wifiChannel?.toString().orEmpty(),
                m.cellularType.orEmpty(),
                m.cellularGenericDbm?.toString().orEmpty(),
                m.lteRsrpDbm?.toString().orEmpty(),
                m.nrSsRsrpDbm?.toString().orEmpty(),
                m.downloadMbps?.let { formatRawNumber(it) }.orEmpty(),
                m.uploadMbps?.let { formatRawNumber(it) }.orEmpty(),
                m.pingMs?.let { formatRawNumber(it) }.orEmpty(),
                m.jitterMs?.let { formatRawNumber(it) }.orEmpty(),
                m.packetLossPercent?.let { formatRawNumber(it) }.orEmpty()
            )
            sb.appendLine(row.joinToString(",") { escapeCsvCell(it) })
        }
        return sb.toString()
    }

    data class ParsedImportPayload(
        val places: List<SignalPlace>,
        val measurements: List<MeasurementRecord>,
        val skippedMalformed: Int
    )

    fun parseImportJson(rawJson: String): Result<ParsedImportPayload> = runCatching {
        val root = JSONObject(rawJson)
        val format = root.optString("format", "")
        if (format.isNotEmpty() && format != EXPORT_FORMAT && format != "han-backup") {
            error("Unsupported export format: $format")
        }
        val schemaVersion = root.optInt("schemaVersion", 1)
        if (schemaVersion < 1 || schemaVersion > HAN_SCHEMA_VERSION) {
            error("Unsupported schema version: $schemaVersion")
        }

        var skipped = 0
        val placesArr = root.optJSONArray("places") ?: JSONArray()
        val places = mutableListOf<SignalPlace>()
        for (i in 0 until placesArr.length()) {
            val obj = placesArr.optJSONObject(i)
            val parsed = obj?.let { HanJsonCodec.placeFromJson(it) }
            if (parsed != null) places.add(parsed) else skipped++
        }

        val measArr = root.optJSONArray("measurements") ?: JSONArray()
        val measurements = mutableListOf<MeasurementRecord>()
        for (i in 0 until measArr.length()) {
            val obj = measArr.optJSONObject(i)
            val parsed = obj?.let { HanJsonCodec.measurementFromJson(it) }
            if (parsed != null) measurements.add(parsed) else skipped++
        }

        ParsedImportPayload(
            places = places,
            measurements = measurements,
            skippedMalformed = skipped
        )
    }

    fun escapeCsvCell(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        if (!needsQuotes) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }

    private fun formatRawNumber(value: Double): String =
        String.format(Locale.US, "%.3f", value).trimEnd('0').trimEnd('.')
}
