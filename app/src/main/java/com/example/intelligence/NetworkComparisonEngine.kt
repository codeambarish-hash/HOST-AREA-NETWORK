package com.example.intelligence

import com.example.data.local.MeasurementRecord
import com.example.data.local.NetworkTransport
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.SignalDiagnosticEntity
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.monitoring.NetworkEventTypes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Module 7 — Local Network Comparison Intelligence Engine.
 * Compares compatible measurement types across transports, periods, Wi-Fi networks, and saved locations.
 * Enforces sample counts, time range display, incomplete flags, and refuses to declare a winner from 1 row.
 */
object NetworkComparisonEngine {

    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val WEEK_MS = 7L * DAY_MS

    private val DROP_TYPES = setOf(
        NetworkEventTypes.CONNECTION_LOST,
        NetworkEventTypes.INTERNET_UNAVAILABLE,
        "DISCONNECTED"
    )

    fun compare(
        mode: ComparisonMode,
        speedTests: List<SpeedTestEntity>,
        diagnosticSessions: List<DiagnosticSessionEntity>,
        signalMeasurements: List<SignalMeasurementEntity>,
        signalDiagnostics: List<SignalDiagnosticEntity>,
        events: List<NetworkEventEntity>,
        placeMeasurements: List<MeasurementRecord>,
        locationIdA: String? = null,
        locationIdB: String? = null,
        wifiSsidA: String? = null,
        wifiSsidB: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): NetworkComparisonResult = when (mode) {
        ComparisonMode.WIFI_VS_MOBILE -> compareWifiVsMobile(
            speedTests, diagnosticSessions, signalMeasurements, events
        )
        ComparisonMode.TODAY_VS_YESTERDAY -> compareTimeWindows(
            mode = mode,
            labelA = "Today",
            startA = nowMillis - DAY_MS,
            endA = nowMillis + 1L,
            labelB = "Yesterday",
            startB = nowMillis - 2L * DAY_MS,
            endB = nowMillis - DAY_MS,
            speedTests = speedTests,
            diagnosticSessions = diagnosticSessions,
            events = events
        )
        ComparisonMode.WEEK_VS_LAST_WEEK -> compareTimeWindows(
            mode = mode,
            labelA = "This Week",
            startA = nowMillis - WEEK_MS,
            endA = nowMillis + 1L,
            labelB = "Last Week",
            startB = nowMillis - 2L * WEEK_MS,
            endB = nowMillis - WEEK_MS,
            speedTests = speedTests,
            diagnosticSessions = diagnosticSessions,
            events = events
        )
        ComparisonMode.CURRENT_VS_HISTORICAL -> compareTimeWindows(
            mode = mode,
            labelA = "Last 24h",
            startA = nowMillis - DAY_MS,
            endA = nowMillis + 1L,
            labelB = "Prior 30d",
            startB = nowMillis - 31L * DAY_MS,
            endB = nowMillis - DAY_MS,
            speedTests = speedTests,
            diagnosticSessions = diagnosticSessions,
            events = events
        )
        ComparisonMode.SAVED_LOCATIONS -> compareSavedLocations(
            placeMeasurements, locationIdA, locationIdB
        )
        ComparisonMode.WIFI_NETWORKS -> compareWifiNetworks(
            signalDiagnostics, wifiSsidA, wifiSsidB
        )
    }

    private fun compareWifiVsMobile(
        speedTests: List<SpeedTestEntity>,
        diagnosticSessions: List<DiagnosticSessionEntity>,
        signalMeasurements: List<SignalMeasurementEntity>,
        events: List<NetworkEventEntity>
    ): NetworkComparisonResult {
        val isWifi: (String?) -> Boolean = { it?.contains("Wi-Fi", true) == true || it?.contains("WIFI", true) == true }
        val isMobile: (String?) -> Boolean = { it?.contains("Cell", true) == true || it?.contains("Mobile", true) == true }

        val wifiTests = speedTests.filter { isWifi(it.networkType) && it.testStatus.startsWith("COMPLETED", true) }
        val mobTests = speedTests.filter { isMobile(it.networkType) && it.testStatus.startsWith("COMPLETED", true) }
        val wifiDiag = diagnosticSessions.filter { isWifi(it.networkType) }
        val mobDiag = diagnosticSessions.filter { isMobile(it.networkType) }
        val wifiDrops = events.count { it.eventType in DROP_TYPES && isWifi(it.previousNetworkType ?: it.currentNetworkType) }
        val mobDrops = events.count { it.eventType in DROP_TYPES && isMobile(it.previousNetworkType ?: it.currentNetworkType) }
        val wifiSig = signalMeasurements.filter { isWifi(it.networkType) }.mapNotNull { it.wifiRssi?.toDouble() }
        val mobSig = signalMeasurements.filter { isMobile(it.networkType) }.mapNotNull { (it.lteRsrp ?: it.nrSsRsrp ?: it.signalDbm)?.toDouble() }

        val rows = listOf(
            buildRow("Avg Download", "Mbps",
                wifiTests.mapNotNull { it.downloadAverageMbps },
                mobTests.mapNotNull { it.downloadAverageMbps },
                higherIsBetter = true),
            buildRow("Avg Upload", "Mbps",
                wifiTests.mapNotNull { it.uploadAverageMbps },
                mobTests.mapNotNull { it.uploadAverageMbps },
                higherIsBetter = true),
            buildRow("Avg Latency", "ms",
                wifiDiag.mapNotNull { it.averageLatency },
                mobDiag.mapNotNull { it.averageLatency },
                higherIsBetter = false),
            buildRow("Avg Jitter", "ms",
                wifiDiag.mapNotNull { it.averageJitter },
                mobDiag.mapNotNull { it.averageJitter },
                higherIsBetter = false),
            // Separate notice: RSSI vs RSRP/dBm shown cleanly only as informational reference
            ComparisonMetricRow("Signal (Wi-Fi / Cell)", "dBm",
                wifiSig.takeIf { it.isNotEmpty() }?.average(),
                mobSig.takeIf { it.isNotEmpty() }?.average(),
                wifiSig.size, mobSig.size, true, null),
            ComparisonMetricRow("Interruptions", "drops",
                wifiDrops.toDouble(), mobDrops.toDouble(),
                wifiDrops, mobDrops, false,
                if (wifiDrops + mobDrops >= 3 && wifiDrops != mobDrops) (if (wifiDrops < mobDrops) "A" else "B") else null)
        )

        val countA = wifiTests.size + wifiDiag.size
        val countB = mobTests.size + mobDiag.size
        val allTs = (wifiTests + mobTests).map { it.timestamp } + (wifiDiag + mobDiag).map { it.timestamp }
        val incomplete = countA < 2 || countB < 2
        val summary = buildSummary("Wi-Fi", "Mobile Data", rows, countA, countB, incomplete)

        return NetworkComparisonResult(
            mode = ComparisonMode.WIFI_VS_MOBILE,
            labelA = "Wi-Fi",
            labelB = "Mobile Data",
            sampleCountA = countA,
            sampleCountB = countB,
            timeRangeLabel = formatRange(allTs),
            rows = rows,
            summary = summary,
            isIncomplete = incomplete
        )
    }

    private fun compareTimeWindows(
        mode: ComparisonMode,
        labelA: String,
        startA: Long,
        endA: Long,
        labelB: String,
        startB: Long,
        endB: Long,
        speedTests: List<SpeedTestEntity>,
        diagnosticSessions: List<DiagnosticSessionEntity>,
        events: List<NetworkEventEntity>
    ): NetworkComparisonResult {
        val testsA = speedTests.filter { it.timestamp in startA until endA && it.testStatus.startsWith("COMPLETED", true) }
        val testsB = speedTests.filter { it.timestamp in startB until endB && it.testStatus.startsWith("COMPLETED", true) }
        val diagA = diagnosticSessions.filter { it.timestamp in startA until endA }
        val diagB = diagnosticSessions.filter { it.timestamp in startB until endB }
        val dropsA = events.count { it.timestamp in startA until endA && it.eventType in DROP_TYPES }
        val dropsB = events.count { it.timestamp in startB until endB && it.eventType in DROP_TYPES }

        val rows = listOf(
            buildRow("Avg Download", "Mbps", testsA.mapNotNull { it.downloadAverageMbps }, testsB.mapNotNull { it.downloadAverageMbps }, true),
            buildRow("Avg Upload", "Mbps", testsA.mapNotNull { it.uploadAverageMbps }, testsB.mapNotNull { it.uploadAverageMbps }, true),
            buildRow("Avg Latency", "ms", diagA.mapNotNull { it.averageLatency }, diagB.mapNotNull { it.averageLatency }, false),
            buildRow("Avg Jitter", "ms", diagA.mapNotNull { it.averageJitter }, diagB.mapNotNull { it.averageJitter }, false),
            ComparisonMetricRow("Interruptions", "drops", dropsA.toDouble(), dropsB.toDouble(), dropsA, dropsB, false,
                if (dropsA + dropsB >= 3 && dropsA != dropsB) (if (dropsA < dropsB) "A" else "B") else null)
        )

        val countA = testsA.size + diagA.size
        val countB = testsB.size + diagB.size
        val incomplete = countA < 2 || countB < 2
        val fmt = SimpleDateFormat("MMM d", Locale.US)
        val range = "${fmt.format(Date(startB))} – ${fmt.format(Date(endA - 1L))}"

        return NetworkComparisonResult(
            mode = mode,
            labelA = labelA,
            labelB = labelB,
            sampleCountA = countA,
            sampleCountB = countB,
            timeRangeLabel = range,
            rows = rows,
            summary = buildSummary(labelA, labelB, rows, countA, countB, incomplete),
            isIncomplete = incomplete
        )
    }

    private fun compareSavedLocations(
        placeMeasurements: List<MeasurementRecord>,
        locationIdA: String?,
        locationIdB: String?
    ): NetworkComparisonResult {
        val grouped = placeMeasurements.filter { it.placeId != null }.groupBy { it.placeId ?: "" }
        val keys = grouped.keys.toList()
        val idA = locationIdA?.takeIf { it in grouped } ?: keys.getOrNull(0)
        val idB = locationIdB?.takeIf { it in grouped && it != idA } ?: keys.firstOrNull { it != idA }

        val listA = idA?.let { grouped[it] } ?: emptyList()
        val listB = idB?.let { grouped[it] } ?: emptyList()
        val labelA = listA.firstOrNull()?.placeName ?: "Place A"
        val labelB = listB.firstOrNull()?.placeName ?: "Place B"

        val rows = listOf(
            buildRow("Avg Download", "Mbps", listA.mapNotNull { it.downloadMbps }, listB.mapNotNull { it.downloadMbps }, true),
            buildRow("Avg Upload", "Mbps", listA.mapNotNull { it.uploadMbps }, listB.mapNotNull { it.uploadMbps }, true),
            buildRow("Avg Ping", "ms", listA.mapNotNull { it.pingMs }, listB.mapNotNull { it.pingMs }, false),
            buildRow("Wi-Fi RSSI", "dBm",
                listA.filter { it.transport == NetworkTransport.WIFI }.mapNotNull { it.wifiRssiDbm?.toDouble() },
                listB.filter { it.transport == NetworkTransport.WIFI }.mapNotNull { it.wifiRssiDbm?.toDouble() },
                true)
        )

        val incomplete = listA.size < 2 || listB.size < 2 || idA == null || idB == null
        val allTs = (listA + listB).map { it.capturedAtMillis }

        return NetworkComparisonResult(
            mode = ComparisonMode.SAVED_LOCATIONS,
            labelA = labelA,
            labelB = labelB,
            sampleCountA = listA.size,
            sampleCountB = listB.size,
            timeRangeLabel = formatRange(allTs),
            rows = rows,
            summary = if (idA == null || idB == null) {
                "Save measurements at two or more places to compare them."
            } else {
                buildSummary(labelA, labelB, rows, listA.size, listB.size, incomplete)
            },
            isIncomplete = incomplete
        )
    }

    private fun compareWifiNetworks(
        signalDiagnostics: List<SignalDiagnosticEntity>,
        ssidA: String?,
        ssidB: String?
    ): NetworkComparisonResult {
        val grouped = signalDiagnostics
            .filter { !it.wifiSSID.isNullOrBlank() && !it.wifiSSID.equals("Unknown", true) }
            .groupBy { it.wifiSSID ?: "" }
        val ssids = grouped.keys.toList()
        val pickA = ssidA?.takeIf { it in grouped } ?: ssids.getOrNull(0)
        val pickB = ssidB?.takeIf { it in grouped && it != pickA } ?: ssids.firstOrNull { it != pickA }
        val listA = pickA?.let { grouped[it] } ?: emptyList()
        val listB = pickB?.let { grouped[it] } ?: emptyList()

        val rows = listOf(
            buildRow("Wi-Fi RSSI", "dBm", listA.mapNotNull { it.wifiSignalDbm?.toDouble() }, listB.mapNotNull { it.wifiSignalDbm?.toDouble() }, true),
            buildRow("Avg Download", "Mbps", listA.mapNotNull { it.downloadSpeedMbps }, listB.mapNotNull { it.downloadSpeedMbps }, true),
            buildRow("Avg Upload", "Mbps", listA.mapNotNull { it.uploadSpeedMbps }, listB.mapNotNull { it.uploadSpeedMbps }, true),
            buildRow("Avg Ping", "ms", listA.mapNotNull { it.pingMs }, listB.mapNotNull { it.pingMs }, false)
        )
        val incomplete = listA.size < 2 || listB.size < 2 || pickA == null || pickB == null
        val allTs = (listA + listB).map { it.timestamp }
        return NetworkComparisonResult(
            mode = ComparisonMode.WIFI_NETWORKS,
            labelA = pickA ?: "Wi-Fi A",
            labelB = pickB ?: "Wi-Fi B",
            sampleCountA = listA.size,
            sampleCountB = listB.size,
            timeRangeLabel = formatRange(allTs),
            rows = rows,
            summary = if (pickA == null || pickB == null) {
                "Record diagnostics on two different Wi-Fi networks to compare them."
            } else {
                buildSummary(pickA, pickB, rows, listA.size, listB.size, incomplete)
            },
            isIncomplete = incomplete
        )
    }

    private fun buildRow(
        label: String,
        unit: String,
        valsA: List<Double>,
        valsB: List<Double>,
        higherIsBetter: Boolean
    ): ComparisonMetricRow {
        val avgA = valsA.takeIf { it.isNotEmpty() }?.average()
        val avgB = valsB.takeIf { it.isNotEmpty() }?.average()
        val winner = if (valsA.size >= 2 && valsB.size >= 2 && avgA != null && avgB != null) {
            val diff = avgA - avgB
            val rel = if (kotlin.math.abs(avgB) > 0.0) kotlin.math.abs(diff) / kotlin.math.abs(avgB) else 0.0
            when {
                rel < 0.05 -> null
                higherIsBetter && diff > 0 -> "A"
                higherIsBetter && diff < 0 -> "B"
                !higherIsBetter && diff < 0 -> "A"
                else -> "B"
            }
        } else {
            null
        }
        return ComparisonMetricRow(label, unit, avgA, avgB, valsA.size, valsB.size, higherIsBetter, winner)
    }

    private fun buildSummary(
        labelA: String,
        labelB: String,
        rows: List<ComparisonMetricRow>,
        countA: Int,
        countB: Int,
        incomplete: Boolean
    ): String {
        if (incomplete) {
            return "Incomplete comparison ($labelA: $countA, $labelB: $countB samples). Collect at least 2 records on each side before drawing conclusions."
        }
        val winsA = rows.count { it.winnerSide == "A" }
        val winsB = rows.count { it.winnerSide == "B" }
        return when {
            winsA > winsB -> "$labelA performed better on $winsA of ${winsA + winsB} comparable metrics based on saved records."
            winsB > winsA -> "$labelB performed better on $winsB of ${winsA + winsB} comparable metrics based on saved records."
            else -> "$labelA and $labelB show broadly similar performance across comparable metrics."
        }
    }

    private fun formatRange(timestamps: List<Long>): String {
        if (timestamps.isEmpty()) return "No samples yet"
        val fmt = SimpleDateFormat("MMM d", Locale.US)
        val min = timestamps.minOrNull() ?: return "No samples yet"
        val max = timestamps.maxOrNull() ?: return "No samples yet"
        val a = fmt.format(Date(min))
        val b = fmt.format(Date(max))
        return if (a == b) a else "$a – $b"
    }
}
