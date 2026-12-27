package com.example.data.local

import java.util.UUID

const val HAN_SCHEMA_VERSION = 1

enum class MetricStatus(val label: String) {
    ACTUAL("Measured"),
    ESTIMATED("Estimated"),
    UNAVAILABLE("Unavailable"),
    PERMISSION_DENIED("Permission required"),
    NOT_APPLICABLE("Not applicable"),
    SAMPLE("Sample")
}

enum class MetricSource(val label: String) {
    ANDROID_WIFI_API("Android Wi-Fi API"),
    ANDROID_TELEPHONY_API("Android Telephony API"),
    CONNECTIVITY_API("Android Connectivity API"),
    SPEED_TEST_ENGINE("HTTPS Speed Test"),
    DIAGNOSTIC_ENGINE("Diagnostic Probes"),
    USER_INPUT("User Input"),
    SAMPLE_DATA("Sample Data")
}

enum class PlaceCategory(val label: String) {
    HOME("Home"),
    COLLEGE("College"),
    OFFICE("Office"),
    PUBLIC_PLACE("Public Place"),
    OTHER("Other");

    companion object {
        fun fromString(value: String?): PlaceCategory {
            if (value.isNullOrBlank()) return OTHER
            return entries.firstOrNull {
                it.name.equals(value, ignoreCase = true) ||
                    it.label.equals(value, ignoreCase = true)
            } ?: OTHER
        }
    }
}

enum class CaptureMode(val label: String, val description: String) {
    COMPLETE_TEST("Complete Test", "Wi-Fi, cellular, and internet speed test"),
    LIVE_SNAPSHOT("Current Snapshot", "Save live Wi-Fi & cellular telemetry without speed test"),
    WIFI_ONLY("Wi-Fi Only", "Capture Wi-Fi signal and link metrics"),
    CELLULAR_ONLY("Mobile Only", "Capture cellular radio metrics"),
    INTERNET_ONLY("Speed Test Only", "Run ping, download, and upload test");

    companion object {
        fun fromString(value: String?): CaptureMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: LIVE_SNAPSHOT
    }
}

enum class NetworkTransport(val label: String) {
    WIFI("Wi-Fi"),
    CELLULAR("Cellular"),
    ETHERNET("Ethernet"),
    VPN("VPN"),
    BLUETOOTH("Bluetooth"),
    NONE("Offline"),
    UNKNOWN("Unknown");

    companion object {
        fun fromString(value: String?): NetworkTransport =
            entries.firstOrNull {
                it.name.equals(value, ignoreCase = true) ||
                    it.label.equals(value, ignoreCase = true)
            } ?: UNKNOWN
    }
}

enum class StabilityLevel(val label: String) {
    STABLE("Stable"),
    VARIABLE("Variable"),
    UNSTABLE("Unstable"),
    UNKNOWN("Unknown");

    companion object {
        fun fromString(value: String?): StabilityLevel =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: UNKNOWN
    }
}

data class SignalPlace(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val building: String? = null,
    val floor: String? = null,
    val category: PlaceCategory = PlaceCategory.OTHER,
    val description: String? = null,
    val notes: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationLabel: String? = null,
    val signalRating: Int? = null,
    val signalQualityLabel: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val schemaVersion: Int = HAN_SCHEMA_VERSION
)

data class MeasurementRecord(
    val id: String = UUID.randomUUID().toString(),
    val placeId: String? = null,
    val placeName: String = "Unassigned Measurement",
    val capturedAtMillis: Long = System.currentTimeMillis(),
    val captureMode: CaptureMode = CaptureMode.LIVE_SNAPSHOT,
    val transport: NetworkTransport = NetworkTransport.UNKNOWN,
    val hasInternetCapability: Boolean? = null,
    val validatedInternet: Boolean? = null,
    val isMetered: Boolean? = null,
    val networkLabel: String? = null,
    // Wi-Fi fields (null when unavailable — never coerced to 0)
    val wifiConnected: Boolean? = null,
    val wifiSsid: String? = null,
    val wifiRssiDbm: Int? = null,
    val wifiFrequencyMhz: Int? = null,
    val wifiChannel: Int? = null,
    val wifiBand: String? = null,
    val wifiStandard: String? = null,
    val wifiLinkSpeedMbps: Int? = null,
    val wifiStatus: MetricStatus = MetricStatus.UNAVAILABLE,
    val wifiSource: MetricSource = MetricSource.ANDROID_WIFI_API,
    // Cellular fields (strictly separated: generic dBm vs LTE RSRP vs NR SS-RSRP)
    val cellularConnected: Boolean? = null,
    val cellularOperator: String? = null,
    val cellularSimSlot: Int? = null,
    val cellularType: String? = null,
    val cellularGenericDbm: Int? = null,
    val lteRsrpDbm: Int? = null,
    val lteRsrqDb: Int? = null,
    val lteRssnrDb: Int? = null,
    val nrSsRsrpDbm: Int? = null,
    val nrSsRsrqDb: Int? = null,
    val nrSsSinrDb: Int? = null,
    val cellularStatus: MetricStatus = MetricStatus.UNAVAILABLE,
    val cellularSource: MetricSource = MetricSource.ANDROID_TELEPHONY_API,
    // Internet speed fields (null when not measured or unavailable)
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val pingMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPercent: Double? = null,
    val testDurationMs: Long? = null,
    val endpointLabel: String? = null,
    val internetStatus: MetricStatus = MetricStatus.UNAVAILABLE,
    val internetSource: MetricSource = MetricSource.SPEED_TEST_ENGINE,
    // Diagnostics & metadata
    val stability: StabilityLevel = StabilityLevel.UNKNOWN,
    val deviceSummary: String = "",
    val availabilityNotes: List<String> = emptyList(),
    val schemaVersion: Int = HAN_SCHEMA_VERSION
)

data class PlaceAggregates(
    val place: SignalPlace,
    val measurements: List<MeasurementRecord>,
    val latestMeasurement: MeasurementRecord?,
    val latestWifiRssiDbm: Int?,
    val bestWifiRssiDbm: Int?,
    val avgWifiRssiDbm: Double?,
    val wifiRssiTrendDbm: Int?,
    val latestDownloadMbps: Double?,
    val bestDownloadMbps: Double?,
    val avgDownloadMbps: Double?,
    val downloadTrendMbps: Double?,
    val latestUploadMbps: Double?,
    val bestUploadMbps: Double?,
    val latestPingMs: Double?,
    val bestPingMs: Double?,
    val avgPingMs: Double?,
    val latestCellularType: String?,
    val latestCellularPrimaryDbm: Int?,
    val latestCellularMetricLabel: String?
)

data class ImportResultSummary(
    val importedPlaces: Int,
    val importedMeasurements: Int,
    val skippedRecords: Int,
    val modeLabel: String
)
