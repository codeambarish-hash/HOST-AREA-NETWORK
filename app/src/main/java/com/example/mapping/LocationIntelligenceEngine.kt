package com.example.mapping

import com.example.data.local.room.LocationMeasurementEntity
import com.example.data.local.room.SavedLocationEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Local statistical intelligence and comparison engine for saved locations.
 *
 * Rules:
 * - Separates Wi-Fi and Mobile measurements for comparisons.
 * - Preserves null when data is unavailable (never coerces missing metrics to zero).
 * - Requires at least [MIN_COMPARISON_SAMPLES] samples per side before declaring a winner.
 * - Generates only evidence-backed statements from stored Room records.
 */
object LocationIntelligenceEngine {

    const val MIN_COMPARISON_SAMPLES = 2

    fun summarizeAll(
        locations: List<SavedLocationEntity>,
        measurements: List<LocationMeasurementEntity>
    ): List<LocationStatsSummary> {
        val byId = locations.associateBy { it.id }
        val measByLoc = measurements.filter { it.locationId != null }.groupBy { it.locationId }
        return locations.map { loc ->
            summarizeLocation(
                location = loc,
                breadcrumb = LocationHierarchyHelper.buildBreadcrumb(loc, byId),
                measurements = measByLoc[loc.id].orEmpty()
            )
        }.sortedBy { it.breadcrumb.lowercase() }
    }

    fun summarizeLocation(
        location: SavedLocationEntity,
        breadcrumb: String,
        measurements: List<LocationMeasurementEntity>
    ): LocationStatsSummary {
        val sortedDesc = measurements.sortedByDescending { it.measurementTimestamp }
        val wifiRows = sortedDesc.filter { SignalHeatmapEngine.isWifiTransport(it.networkType) }
        val mobileRows = sortedDesc.filter { SignalHeatmapEngine.isMobileTransport(it.networkType) }

        val wifiRssi = wifiRows.mapNotNull { it.wifiRssi }
        val cellularDbm = mobileRows.mapNotNull { it.cellularDbm }
        val downloads = sortedDesc.mapNotNull { it.downloadSpeed }.filter { it.isFinite() }
        val uploads = sortedDesc.mapNotNull { it.uploadSpeed }.filter { it.isFinite() }
        val latencies = sortedDesc.mapNotNull { it.latency }.filter { it.isFinite() }
        val jitters = sortedDesc.mapNotNull { it.jitter }.filter { it.isFinite() }
        val failures = sortedDesc.mapNotNull { it.probeFailureRate }.filter { it.isFinite() }
        val unstableCount = sortedDesc.count {
            it.stability.equals("UNSTABLE", ignoreCase = true) ||
                it.internetAvailable == false
        }

        val dominantNetwork = sortedDesc
            .groupingBy { it.networkType }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key

        return LocationStatsSummary(
            locationId = location.id,
            locationName = location.name,
            breadcrumb = breadcrumb,
            category = LocationNodeCategory.fromKey(location.category),
            totalCount = sortedDesc.size,
            wifiCount = wifiRows.size,
            mobileCount = mobileRows.size,
            latestMeasurement = sortedDesc.firstOrNull(),
            lastTestedAt = sortedDesc.firstOrNull()?.measurementTimestamp,
            avgWifiRssi = wifiRssi.takeIf { it.isNotEmpty() }?.average(),
            bestWifiRssi = wifiRssi.maxOrNull(),
            avgCellularDbm = cellularDbm.takeIf { it.isNotEmpty() }?.average(),
            bestCellularDbm = cellularDbm.maxOrNull(),
            avgDownloadMbps = downloads.takeIf { it.isNotEmpty() }?.average(),
            bestDownloadMbps = downloads.maxOrNull(),
            avgUploadMbps = uploads.takeIf { it.isNotEmpty() }?.average(),
            bestUploadMbps = uploads.maxOrNull(),
            avgLatencyMs = latencies.takeIf { it.isNotEmpty() }?.average(),
            bestLatencyMs = latencies.minOrNull(),
            avgJitterMs = jitters.takeIf { it.isNotEmpty() }?.average(),
            avgProbeFailureRate = failures.takeIf { it.isNotEmpty() }?.average(),
            wifiRssiStdDev = stdDev(wifiRssi.map { it.toDouble() }),
            unstableCount = unstableCount,
            firstTestedAt = sortedDesc.lastOrNull()?.measurementTimestamp,
            dominantNetwork = dominantNetwork
        )
    }

    /**
     * Compares two saved locations strictly on compatible measurements of [transport].
     * Refuses to declare a winner if either side has fewer than [MIN_COMPARISON_SAMPLES] samples.
     */
    fun compareLocations(
        locationA: SavedLocationEntity,
        locationB: SavedLocationEntity,
        allLocations: List<SavedLocationEntity>,
        allMeasurements: List<LocationMeasurementEntity>,
        transport: HeatmapTransportFilter
    ): LocationPairComparison {
        val byId = allLocations.associateBy { it.id }
        val measA = allMeasurements.filter {
            it.locationId == locationA.id && SignalHeatmapEngine.matchesTransport(it.networkType, transport)
        }
        val measB = allMeasurements.filter {
            it.locationId == locationB.id && SignalHeatmapEngine.matchesTransport(it.networkType, transport)
        }
        val summaryA = summarizeLocation(locationA, LocationHierarchyHelper.buildBreadcrumb(locationA, byId), measA)
        val summaryB = summarizeLocation(locationB, LocationHierarchyHelper.buildBreadcrumb(locationB, byId), measB)

        val sufficient = measA.size >= MIN_COMPARISON_SAMPLES && measB.size >= MIN_COMPARISON_SAMPLES
        val statements = mutableListOf<String>()

        if (!sufficient) {
            return LocationPairComparison(
                locationA = summaryA,
                locationB = summaryB,
                transport = transport,
                sampleCountA = measA.size,
                sampleCountB = measB.size,
                dateRangeLabelA = formatDateRange(summaryA.firstTestedAt, summaryA.lastTestedAt),
                dateRangeLabelB = formatDateRange(summaryB.firstTestedAt, summaryB.lastTestedAt),
                hasSufficientSamples = false,
                summaryStatements = emptyList(),
                warningNote = "Need at least $MIN_COMPARISON_SAMPLES ${transport.label} samples per location before declaring a winner (${summaryA.locationName}: ${measA.size}, ${summaryB.locationName}: ${measB.size})."
            )
        }

        if (transport == HeatmapTransportFilter.WIFI) {
            compareHigherBetter(
                label = "Wi-Fi signal",
                a = summaryA.avgWifiRssi,
                b = summaryB.avgWifiRssi,
                nameA = summaryA.locationName,
                nameB = summaryB.locationName,
                minDiff = 2.0,
                unit = "dBm"
            )?.let { statements.add(it) }
        } else {
            compareHigherBetter(
                label = "Cellular signal",
                a = summaryA.avgCellularDbm,
                b = summaryB.avgCellularDbm,
                nameA = summaryA.locationName,
                nameB = summaryB.locationName,
                minDiff = 2.0,
                unit = "dBm"
            )?.let { statements.add(it) }
        }

        compareHigherBetter(
            label = "average download",
            a = summaryA.avgDownloadMbps,
            b = summaryB.avgDownloadMbps,
            nameA = summaryA.locationName,
            nameB = summaryB.locationName,
            minDiff = 2.0,
            unit = "Mbps"
        )?.let { statements.add(it) }

        compareHigherBetter(
            label = "average upload",
            a = summaryA.avgUploadMbps,
            b = summaryB.avgUploadMbps,
            nameA = summaryA.locationName,
            nameB = summaryB.locationName,
            minDiff = 1.5,
            unit = "Mbps"
        )?.let { statements.add(it) }

        compareLowerBetter(
            label = "average latency",
            a = summaryA.avgLatencyMs,
            b = summaryB.avgLatencyMs,
            nameA = summaryA.locationName,
            nameB = summaryB.locationName,
            minDiff = 4.0,
            unit = "ms"
        )?.let { statements.add(it) }

        compareLowerBetter(
            label = "average jitter",
            a = summaryA.avgJitterMs,
            b = summaryB.avgJitterMs,
            nameA = summaryA.locationName,
            nameB = summaryB.locationName,
            minDiff = 2.0,
            unit = "ms"
        )?.let { statements.add(it) }

        if (statements.isEmpty()) {
            statements.add("Measured ${transport.label} performance is similar or overlapping metrics are missing between ${summaryA.locationName} and ${summaryB.locationName}.")
        }

        return LocationPairComparison(
            locationA = summaryA,
            locationB = summaryB,
            transport = transport,
            sampleCountA = measA.size,
            sampleCountB = measB.size,
            dateRangeLabelA = formatDateRange(summaryA.firstTestedAt, summaryA.lastTestedAt),
            dateRangeLabelB = formatDateRange(summaryB.firstTestedAt, summaryB.lastTestedAt),
            hasSufficientSamples = true,
            summaryStatements = statements,
            warningNote = null
        )
    }

    /**
     * Generates ranked local insights across saved locations strictly from real measurements.
     */
    fun generateInsights(summaries: List<LocationStatsSummary>): List<LocationInsightItem> {
        if (summaries.isEmpty()) return emptyList()
        val insights = mutableListOf<LocationInsightItem>()

        val wifiRanked = summaries.filter { it.avgWifiRssi != null && it.wifiCount >= 1 }
        wifiRanked.maxByOrNull { it.avgWifiRssi ?: Double.NEGATIVE_INFINITY }?.let { best ->
            insights.add(
                LocationInsightItem(
                    id = "strongest_wifi",
                    title = "Strongest Wi-Fi Signal",
                    locationName = best.breadcrumb,
                    metricValue = "${Math.round(best.avgWifiRssi ?: 0.0)} dBm",
                    detail = "Average across ${best.wifiCount} Wi-Fi sample(s).",
                    sampleCount = best.wifiCount
                )
            )
        }
        if (wifiRanked.size >= 2) {
            wifiRanked.minByOrNull { it.avgWifiRssi ?: Double.POSITIVE_INFINITY }?.let { weakest ->
                insights.add(
                    LocationInsightItem(
                        id = "weakest_wifi",
                        title = "Weakest Wi-Fi Signal",
                        locationName = weakest.breadcrumb,
                        metricValue = "${Math.round(weakest.avgWifiRssi ?: 0.0)} dBm",
                        detail = "Consider investigating coverage or router placement (${weakest.wifiCount} sample(s)).",
                        sampleCount = weakest.wifiCount,
                        isWarning = (weakest.avgWifiRssi ?: 0.0) < -70.0
                    )
                )
            }
        }

        summaries.filter { it.avgDownloadMbps != null }.maxByOrNull { it.avgDownloadMbps ?: 0.0 }?.let { best ->
            insights.add(
                LocationInsightItem(
                    id = "best_download",
                    title = "Best Download Performance",
                    locationName = best.breadcrumb,
                    metricValue = String.format(Locale.US, "%.1f Mbps", best.avgDownloadMbps ?: 0.0),
                    detail = "Based on ${best.totalCount} saved measurement(s).",
                    sampleCount = best.totalCount
                )
            )
        }

        summaries.filter { it.avgUploadMbps != null }.maxByOrNull { it.avgUploadMbps ?: 0.0 }?.let { best ->
            insights.add(
                LocationInsightItem(
                    id = "best_upload",
                    title = "Best Upload Performance",
                    locationName = best.breadcrumb,
                    metricValue = String.format(Locale.US, "%.1f Mbps", best.avgUploadMbps ?: 0.0),
                    detail = "Based on ${best.totalCount} saved measurement(s).",
                    sampleCount = best.totalCount
                )
            )
        }

        summaries.filter { it.avgLatencyMs != null }.minByOrNull { it.avgLatencyMs ?: Double.MAX_VALUE }?.let { best ->
            insights.add(
                LocationInsightItem(
                    id = "lowest_latency",
                    title = "Lowest Latency",
                    locationName = best.breadcrumb,
                    metricValue = String.format(Locale.US, "%.1f ms", best.avgLatencyMs ?: 0.0),
                    detail = "Most responsive average round-trip time.",
                    sampleCount = best.totalCount
                )
            )
        }

        summaries.filter { it.avgJitterMs != null }.maxByOrNull { it.avgJitterMs ?: 0.0 }?.let { worst ->
            if ((worst.avgJitterMs ?: 0.0) >= 15.0) {
                insights.add(
                    LocationInsightItem(
                        id = "highest_jitter",
                        title = "Highest Jitter",
                        locationName = worst.breadcrumb,
                        metricValue = String.format(Locale.US, "%.1f ms", worst.avgJitterMs ?: 0.0),
                        detail = "Higher response-time variance detected here.",
                        sampleCount = worst.totalCount,
                        isWarning = true
                    )
                )
            }
        }

        summaries.filter { it.wifiRssiStdDev != null && it.wifiCount >= 3 }
            .maxByOrNull { it.wifiRssiStdDev ?: 0.0 }
            ?.let { volatile ->
                if ((volatile.wifiRssiStdDev ?: 0.0) >= 5.0) {
                    insights.add(
                        LocationInsightItem(
                            id = "inconsistent_wifi",
                            title = "Inconsistent Wi-Fi Signal",
                            locationName = volatile.breadcrumb,
                            metricValue = String.format(Locale.US, "±%.1f dB", volatile.wifiRssiStdDev ?: 0.0),
                            detail = "Signal fluctuates significantly across ${volatile.wifiCount} samples.",
                            sampleCount = volatile.wifiCount,
                            isWarning = true
                        )
                    )
                }
            }

        summaries.filter { it.unstableCount > 0 }
            .maxByOrNull { it.unstableCount }
            ?.let { drops ->
                insights.add(
                    LocationInsightItem(
                        id = "frequent_issues",
                        title = "Most Recorded Interruptions",
                        locationName = drops.breadcrumb,
                        metricValue = "${drops.unstableCount} event(s)",
                        detail = "Unstable or offline measurements logged at this location.",
                        sampleCount = drops.totalCount,
                        isWarning = true
                    )
                )
            }

        val insufficient = summaries.filter { it.totalCount < MIN_COMPARISON_SAMPLES }
        if (insufficient.isNotEmpty()) {
            insights.add(
                LocationInsightItem(
                    id = "insufficient_locations",
                    title = "Needs More Measurements",
                    locationName = "${insufficient.size} location(s)",
                    metricValue = "< $MIN_COMPARISON_SAMPLES samples",
                    detail = insufficient.take(3).joinToString(", ") { it.locationName } +
                        if (insufficient.size > 3) "…" else "",
                    sampleCount = insufficient.size
                )
            )
        }

        return insights
    }

    private fun compareHigherBetter(
        label: String,
        a: Double?,
        b: Double?,
        nameA: String,
        nameB: String,
        minDiff: Double,
        unit: String
    ): String? {
        if (a == null || b == null) return null
        val diff = a - b
        if (kotlin.math.abs(diff) < minDiff) return null
        return if (diff > 0) {
            "$nameA has higher $label (${formatVal(a, unit)} vs ${formatVal(b, unit)})."
        } else {
            "$nameB has higher $label (${formatVal(b, unit)} vs ${formatVal(a, unit)})."
        }
    }

    private fun compareLowerBetter(
        label: String,
        a: Double?,
        b: Double?,
        nameA: String,
        nameB: String,
        minDiff: Double,
        unit: String
    ): String? {
        if (a == null || b == null) return null
        val diff = a - b
        if (kotlin.math.abs(diff) < minDiff) return null
        return if (diff < 0) {
            "$nameA has lower $label (${formatVal(a, unit)} vs ${formatVal(b, unit)})."
        } else {
            "$nameB has lower $label (${formatVal(b, unit)} vs ${formatVal(a, unit)})."
        }
    }

    private fun formatVal(v: Double, unit: String): String =
        if (unit == "dBm") "${Math.round(v)} dBm" else String.format(Locale.US, "%.1f %s", v, unit)

    private fun stdDev(values: List<Double>): Double? {
        if (values.size < 2) return null
        val mean = values.average()
        val variance = values.sumOf { (it - mean).pow(2.0) } / values.size.toDouble()
        return sqrt(variance)
    }

    fun formatDateRange(firstMillis: Long?, lastMillis: Long?): String {
        if (firstMillis == null || lastMillis == null) return "No dates"
        val fmt = SimpleDateFormat("MMM d", Locale.getDefault())
        val f = fmt.format(Date(firstMillis))
        val l = fmt.format(Date(lastMillis))
        return if (f == l) f else "$f - $l"
    }
}
