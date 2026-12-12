package com.example.data

import com.example.data.local.MeasurementRecord
import com.example.data.local.NetworkTransport
import com.example.data.local.PlaceAggregates
import com.example.data.local.SignalPlace
import com.example.data.local.StabilityLevel
import java.util.Locale

data class MetricWinner(
    val metricTitle: String,
    val winnerNames: List<String>,
    val detailText: String,
    val compatible: Boolean = true,
    val incompatibilityReason: String? = null
)

data class LocationComparisonReport(
    val comparedPlaces: List<PlaceAggregates>,
    val bestWifi: MetricWinner,
    val fastestDownload: MetricWinner,
    val fastestUpload: MetricWinner,
    val lowestLatency: MetricWinner,
    val bestCellular: MetricWinner,
    val highestStability: MetricWinner
)

/**
 * Pure domain calculations for per-place aggregates (latest, best, average, trend)
 * and compatibility-aware multi-place comparison (Spec Sections 11.5, 11.6, 12.2, 12.3).
 */
object PlaceAnalytics {

    fun buildPlaceAggregates(
        place: SignalPlace,
        allMeasurements: List<MeasurementRecord>
    ): PlaceAggregates {
        val placeMeasurements = allMeasurements
            .filter { it.placeId == place.id }
            .sortedByDescending { it.capturedAtMillis }

        val latest = placeMeasurements.firstOrNull()

        // Wi-Fi RSSI (only compare Wi-Fi RSSI with Wi-Fi RSSI)
        val wifiRssis = placeMeasurements.mapNotNull { it.wifiRssiDbm }
        val latestWifi = wifiRssis.firstOrNull()
        val bestWifi = wifiRssis.maxOrNull() // least negative is strongest
        val avgWifi = wifiRssis.takeIf { it.isNotEmpty() }?.average()
        val wifiTrend = if (wifiRssis.size >= 2) wifiRssis[0] - wifiRssis[1] else null

        // Download Mbps (trend compares compatible transport only!)
        val dlRecords = placeMeasurements.filter { it.downloadMbps != null }
        val latestDlRecord = dlRecords.firstOrNull()
        val latestDl = latestDlRecord?.downloadMbps
        val bestDl = dlRecords.mapNotNull { it.downloadMbps }.maxOrNull()
        val avgDl = dlRecords.mapNotNull { it.downloadMbps }.takeIf { it.isNotEmpty() }?.average()
        val prevCompatibleDl = if (latestDlRecord != null) {
            dlRecords.drop(1).firstOrNull { it.transport == latestDlRecord.transport }?.downloadMbps
        } else null
        val dlTrend = if (latestDl != null && prevCompatibleDl != null) latestDl - prevCompatibleDl else null

        // Upload Mbps
        val ulValues = placeMeasurements.mapNotNull { it.uploadMbps }
        val latestUl = ulValues.firstOrNull()
        val bestUl = ulValues.maxOrNull()

        // Ping ms (minimum is best)
        val pingValues = placeMeasurements.mapNotNull { it.pingMs }
        val latestPing = pingValues.firstOrNull()
        val bestPing = pingValues.minOrNull()
        val avgPing = pingValues.takeIf { it.isNotEmpty() }?.average()

        // Cellular (strictly track which metric type is present: NR SS-RSRP vs LTE RSRP vs Generic)
        val latestCellRecord = placeMeasurements.firstOrNull {
            it.nrSsRsrpDbm != null || it.lteRsrpDbm != null || it.cellularGenericDbm != null
        }
        val (cellDbm, cellMetricLabel) = when {
            latestCellRecord?.nrSsRsrpDbm != null -> latestCellRecord.nrSsRsrpDbm to "5G NR SS-RSRP"
            latestCellRecord?.lteRsrpDbm != null -> latestCellRecord.lteRsrpDbm to "LTE RSRP"
            latestCellRecord?.cellularGenericDbm != null -> latestCellRecord.cellularGenericDbm to "Generic Cellular"
            else -> null to null
        }

        return PlaceAggregates(
            place = place,
            measurements = placeMeasurements,
            latestMeasurement = latest,
            latestWifiRssiDbm = latestWifi,
            bestWifiRssiDbm = bestWifi,
            avgWifiRssiDbm = avgWifi,
            wifiRssiTrendDbm = wifiTrend,
            latestDownloadMbps = latestDl,
            bestDownloadMbps = bestDl,
            avgDownloadMbps = avgDl,
            downloadTrendMbps = dlTrend,
            latestUploadMbps = latestUl,
            bestUploadMbps = bestUl,
            latestPingMs = latestPing,
            bestPingMs = bestPing,
            avgPingMs = avgPing,
            latestCellularType = latestCellRecord?.cellularType,
            latestCellularPrimaryDbm = cellDbm,
            latestCellularMetricLabel = cellMetricLabel
        )
    }

    /**
     * Spec Sections 11.6 & 12.3:
     * - Metric-specific winners with explicit ties.
     * - Never mixes LTE RSRP with 5G NR SS-RSRP or Generic Cellular dBm.
     * - Labels transport mismatches on speed comparisons.
     */
    fun comparePlaces(places: List<PlaceAggregates>): LocationComparisonReport {
        // 1. Best Wi-Fi RSSI (highest / least negative dBm)
        val wifiCandidates = places.mapNotNull { p -> p.latestWifiRssiDbm?.let { p to it } }
        val bestWifi = if (wifiCandidates.isEmpty()) {
            MetricWinner(
                metricTitle = "Best Wi-Fi",
                winnerNames = emptyList(),
                detailText = "No places have recorded Wi-Fi RSSI yet.",
                compatible = false,
                incompatibilityReason = "Missing Wi-Fi RSSI measurements."
            )
        } else {
            val maxRssi = wifiCandidates.maxOf { it.second }
            val winners = wifiCandidates.filter { it.second == maxRssi }.map { it.first.place.name }
            MetricWinner(
                metricTitle = "Best Wi-Fi",
                winnerNames = winners,
                detailText = "${winners.joinToString(" & ")} • based on latest Wi-Fi RSSI of $maxRssi dBm"
            )
        }

        // 2. Fastest Download (checks transport compatibility!)
        val dlCandidates = places.mapNotNull { p ->
            val rec = p.measurements.firstOrNull { it.downloadMbps != null }
            rec?.downloadMbps?.let { Triple(p, it, rec.transport) }
        }
        val fastestDownload = if (dlCandidates.isEmpty()) {
            MetricWinner(
                metricTitle = "Fastest Download",
                winnerNames = emptyList(),
                detailText = "No speed tests recorded for selected places.",
                compatible = false,
                incompatibilityReason = "Run a speed test at these places first."
            )
        } else {
            val distinctTransports = dlCandidates.map { it.third }.distinct()
            if (distinctTransports.size > 1) {
                MetricWinner(
                    metricTitle = "Fastest Download",
                    winnerNames = emptyList(),
                    detailText = "Cannot compare directly",
                    compatible = false,
                    incompatibilityReason = "Selected places used different transports (${distinctTransports.joinToString(" vs ") { it.label }}). Filter by one transport."
                )
            } else {
                val maxDl = dlCandidates.maxOf { it.second }
                val winners = dlCandidates.filter { it.second == maxDl }.map { it.first.place.name }
                val transportLabel = distinctTransports.first().label
                MetricWinner(
                    metricTitle = "Fastest Download",
                    winnerNames = winners,
                    detailText = "${winners.joinToString(" & ")} • ${String.format(Locale.US, "%.1f", maxDl)} Mbps ($transportLabel)"
                )
            }
        }

        // 3. Fastest Upload
        val ulCandidates = places.mapNotNull { p ->
            val rec = p.measurements.firstOrNull { it.uploadMbps != null }
            rec?.uploadMbps?.let { Triple(p, it, rec.transport) }
        }
        val fastestUpload = if (ulCandidates.isEmpty()) {
            MetricWinner(
                metricTitle = "Fastest Upload",
                winnerNames = emptyList(),
                detailText = "No upload measurements recorded.",
                compatible = false,
                incompatibilityReason = "Missing upload measurements."
            )
        } else {
            val distinctTransports = ulCandidates.map { it.third }.distinct()
            if (distinctTransports.size > 1) {
                MetricWinner(
                    metricTitle = "Fastest Upload",
                    winnerNames = emptyList(),
                    detailText = "Cannot compare directly",
                    compatible = false,
                    incompatibilityReason = "Selected places used different transports (${distinctTransports.joinToString(" vs ") { it.label }})."
                )
            } else {
                val maxUl = ulCandidates.maxOf { it.second }
                val winners = ulCandidates.filter { it.second == maxUl }.map { it.first.place.name }
                MetricWinner(
                    metricTitle = "Fastest Upload",
                    winnerNames = winners,
                    detailText = "${winners.joinToString(" & ")} • ${String.format(Locale.US, "%.1f", maxUl)} Mbps (${distinctTransports.first().label})"
                )
            }
        }

        // 4. Lowest Latency (minimum ping ms)
        val pingCandidates = places.mapNotNull { p -> p.latestPingMs?.let { p to it } }
        val lowestLatency = if (pingCandidates.isEmpty()) {
            MetricWinner(
                metricTitle = "Lowest Latency",
                winnerNames = emptyList(),
                detailText = "No latency measurements recorded.",
                compatible = false,
                incompatibilityReason = "Missing ping measurements."
            )
        } else {
            val minPing = pingCandidates.minOf { it.second }
            val winners = pingCandidates.filter { it.second == minPing }.map { it.first.place.name }
            MetricWinner(
                metricTitle = "Lowest Latency",
                winnerNames = winners,
                detailText = "${winners.joinToString(" & ")} • ${String.format(Locale.US, "%.1f", minPing)} ms median ping"
            )
        }

        // 5. Best Cellular (ONLY compare same metric type: LTE RSRP with LTE RSRP, NR SS-RSRP with NR SS-RSRP)
        val cellCandidates = places.mapNotNull { p ->
            val dbm = p.latestCellularPrimaryDbm
            val metric = p.latestCellularMetricLabel
            if (dbm != null && metric != null) Triple(p, dbm, metric) else null
        }
        val bestCellular = if (cellCandidates.isEmpty()) {
            MetricWinner(
                metricTitle = "Best Cellular",
                winnerNames = emptyList(),
                detailText = "No cellular measurements recorded.",
                compatible = false,
                incompatibilityReason = "Missing cellular measurements."
            )
        } else {
            val metricTypes = cellCandidates.map { it.third }.distinct()
            if (metricTypes.size > 1) {
                MetricWinner(
                    metricTitle = "Best Cellular",
                    winnerNames = emptyList(),
                    detailText = "Cannot compare directly",
                    compatible = false,
                    incompatibilityReason = "Incompatible radio metrics (${metricTypes.joinToString(" vs ")})."
                )
            } else {
                val maxCell = cellCandidates.maxOf { it.second }
                val winners = cellCandidates.filter { it.second == maxCell }.map { it.first.place.name }
                MetricWinner(
                    metricTitle = "Best Cellular",
                    winnerNames = winners,
                    detailText = "${winners.joinToString(" & ")} • $maxCell dBm (${metricTypes.first()})"
                )
            }
        }

        // 6. Highest Stability (STABLE > VARIABLE > UNSTABLE)
        val stabilityRank = mapOf(
            StabilityLevel.STABLE to 3,
            StabilityLevel.VARIABLE to 2,
            StabilityLevel.UNSTABLE to 1
        )
        val stabCandidates = places.mapNotNull { p ->
            val st = p.latestMeasurement?.stability
            val rank = st?.let { stabilityRank[it] }
            if (st != null && rank != null) Triple(p, st, rank) else null
        }
        val highestStability = if (stabCandidates.isEmpty()) {
            MetricWinner(
                metricTitle = "Highest Stability",
                winnerNames = emptyList(),
                detailText = "No stability measurements recorded.",
                compatible = false,
                incompatibilityReason = "Run a speed test or diagnostics check first."
            )
        } else {
            val bestRank = stabCandidates.maxOf { it.third }
            val winners = stabCandidates.filter { it.third == bestRank }
            MetricWinner(
                metricTitle = "Highest Stability",
                winnerNames = winners.map { it.first.place.name },
                detailText = "${winners.joinToString(" & ") { it.first.place.name }} • ${winners.first().second.label}"
            )
        }

        return LocationComparisonReport(
            comparedPlaces = places,
            bestWifi = bestWifi,
            fastestDownload = fastestDownload,
            fastestUpload = fastestUpload,
            lowestLatency = lowestLatency,
            bestCellular = bestCellular,
            highestStability = highestStability
        )
    }
}
