package com.example

import com.example.data.local.room.LocationMeasurementEntity
import com.example.data.local.room.MeasurementPointEntity
import com.example.data.local.room.SavedLocationEntity
import com.example.mapping.HeatmapMetric
import com.example.mapping.HeatmapTransportFilter
import com.example.mapping.LocationHierarchyHelper
import com.example.mapping.LocationIntelligenceEngine
import com.example.mapping.SignalGrade
import com.example.mapping.SignalHeatmapEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HanPhase5MappingTest {

    private fun loc(
        id: Long,
        name: String,
        parentId: Long? = null,
        category: String = "ROOM"
    ) = SavedLocationEntity(
        id = id,
        name = name,
        parentLocationId = parentId,
        category = category,
        createdAt = 1000L,
        updatedAt = 1000L
    )

    private fun meas(
        id: Long,
        locId: Long?,
        networkType: String = "Wi-Fi",
        wifiRssi: Int? = null,
        cellularDbm: Int? = null,
        download: Double? = null,
        upload: Double? = null,
        latency: Double? = null,
        jitter: Double? = null,
        stability: String? = "STABLE",
        timestamp: Long = 10_000L
    ) = LocationMeasurementEntity(
        id = id,
        locationId = locId,
        measurementTimestamp = timestamp,
        networkType = networkType,
        downloadSpeed = download,
        uploadSpeed = upload,
        latency = latency,
        jitter = jitter,
        wifiRssi = wifiRssi,
        cellularDbm = cellularDbm,
        stability = stability,
        internetAvailable = true
    )

    @Test
    fun hierarchyBuildsDepthBreadcrumbsAndPreservesAncestorsOnSearch() {
        val home = loc(1, "My Home", null, "BUILDING")
        val floor = loc(2, "Ground Floor", 1, "FLOOR")
        val living = loc(3, "Living Room", 2, "ROOM")
        val office = loc(4, "Office", null, "BUILDING")
        val all = listOf(home, floor, living, office)

        val tree = LocationHierarchyHelper.buildTree(all, searchQuery = "Living")
        assertEquals(listOf("My Home", "Ground Floor", "Living Room"), tree.map { it.location.name })
        assertEquals(listOf(0, 1, 2), tree.map { it.depth })
        assertEquals("My Home > Ground Floor > Living Room", tree.last().breadcrumb)
    }

    @Test
    fun hierarchyPreventsCircularParents() {
        val a = loc(1, "A", null, "BUILDING")
        val b = loc(2, "B", 1, "FLOOR")
        val c = loc(3, "C", 2, "ROOM")
        val all = listOf(a, b, c)

        assertFalse(LocationHierarchyHelper.isValidParent(1L, 1L, all))
        assertFalse(LocationHierarchyHelper.isValidParent(1L, 3L, all))
        assertTrue(LocationHierarchyHelper.isValidParent(3L, 1L, all))

        val validForA = LocationHierarchyHelper.validParentOptions(all, editingId = 1L)
        assertTrue(validForA.isEmpty())
    }

    @Test
    fun heatmapUsesMetricSpecificThresholds() {
        assertEquals(SignalGrade.STRONG, SignalHeatmapEngine.classifyMetric(HeatmapMetric.WIFI_RSSI, -48.0))
        assertEquals(SignalGrade.VERY_WEAK, SignalHeatmapEngine.classifyMetric(HeatmapMetric.WIFI_RSSI, -85.0))
        // Cellular -85 dBm is GOOD (never graded using Wi-Fi RSSI thresholds)
        assertEquals(SignalGrade.GOOD, SignalHeatmapEngine.classifyMetric(HeatmapMetric.CELLULAR, -85.0))
        assertEquals(SignalGrade.STRONG, SignalHeatmapEngine.classifyMetric(HeatmapMetric.LATENCY, 18.0))
        assertEquals(SignalGrade.VERY_WEAK, SignalHeatmapEngine.classifyMetric(HeatmapMetric.LATENCY, 210.0))
        assertEquals(SignalGrade.NO_MEASUREMENT, SignalHeatmapEngine.classifyMetric(HeatmapMetric.DOWNLOAD, null))
    }

    @Test
    fun idwInterpolationReturnsEmptyWithFewerThanTwoMeasuredMarkers() {
        val roomA = loc(1, "Living Room")
        val roomB = loc(2, "Bedroom")
        val ptA = MeasurementPointEntity(1, 1, 1, "Living", 0.25f, 0.5f, 1000L)
        val ptB = MeasurementPointEntity(2, 1, 2, "Bedroom", 0.75f, 0.5f, 1000L)

        // Only one measured marker
        val singleResolved = SignalHeatmapEngine.resolveMarkers(
            points = listOf(ptA, ptB),
            locations = listOf(roomA, roomB),
            measurements = listOf(meas(1, 1, wifiRssi = -50)),
            metric = HeatmapMetric.WIFI_RSSI,
            transport = HeatmapTransportFilter.WIFI
        )
        assertTrue(SignalHeatmapEngine.computeIdwField(singleResolved).isEmpty())

        // Two measured markers -> generates bounded estimated cells
        val bothResolved = SignalHeatmapEngine.resolveMarkers(
            points = listOf(ptA, ptB),
            locations = listOf(roomA, roomB),
            measurements = listOf(
                meas(1, 1, wifiRssi = -48),
                meas(2, 2, wifiRssi = -78)
            ),
            metric = HeatmapMetric.WIFI_RSSI,
            transport = HeatmapTransportFilter.WIFI
        )
        assertTrue(SignalHeatmapEngine.computeIdwField(bothResolved).isNotEmpty())
    }

    @Test
    fun locationSummaryPreservesNullForUnavailableMetrics() {
        val living = loc(1, "Living Room")
        val summary = LocationIntelligenceEngine.summarizeLocation(
            location = living,
            breadcrumb = "Living Room",
            measurements = listOf(meas(1, 1, wifiRssi = -55, download = null, latency = null))
        )
        assertEquals(-55.0, summary.avgWifiRssi ?: 0.0, 0.01)
        assertNull(summary.avgDownloadMbps)
        assertNull(summary.avgLatencyMs)
        assertNull(summary.avgCellularDbm)
    }

    @Test
    fun locationComparisonRefusesSingleSampleWinnerAndProducesCompatibleSummary() {
        val living = loc(1, "Living Room")
        val bedroom = loc(2, "Bedroom")
        val allLocs = listOf(living, bedroom)

        // Only 1 sample in Bedroom -> insufficient
        val singleSample = listOf(
            meas(1, 1, networkType = "Wi-Fi", wifiRssi = -50, latency = 30.0, timestamp = 1000L),
            meas(2, 1, networkType = "Wi-Fi", wifiRssi = -52, latency = 28.0, timestamp = 2000L),
            meas(3, 2, networkType = "Wi-Fi", wifiRssi = -75, latency = 18.0, timestamp = 3000L)
        )
        val insufficient = LocationIntelligenceEngine.compareLocations(
            living, bedroom, allLocs, singleSample, HeatmapTransportFilter.WIFI
        )
        assertFalse(insufficient.hasSufficientSamples)
        assertNotNull(insufficient.warningNote)
        assertTrue(insufficient.summaryStatements.isEmpty())

        // 2+ compatible Wi-Fi samples on both sides -> valid summary
        val valid = singleSample + meas(4, 2, networkType = "Wi-Fi", wifiRssi = -73, latency = 20.0, timestamp = 4000L)
        val comparison = LocationIntelligenceEngine.compareLocations(
            living, bedroom, allLocs, valid, HeatmapTransportFilter.WIFI
        )
        assertTrue(comparison.hasSufficientSamples)
        assertNull(comparison.warningNote)
        assertTrue(comparison.summaryStatements.any { it.contains("Living Room") && it.contains("Wi-Fi signal") })
        assertTrue(comparison.summaryStatements.any { it.contains("Bedroom") && it.contains("latency") })
    }

    @Test
    fun intelligenceRanksStrongestWeakestAndFlagsInsufficientLocations() {
        val l1 = loc(1, "Living Room")
        val l2 = loc(2, "Balcony")
        val l3 = loc(3, "Garage")
        val measurements = listOf(
            meas(1, 1, wifiRssi = -48, download = 120.0, latency = 15.0),
            meas(2, 1, wifiRssi = -50, download = 110.0, latency = 18.0),
            meas(3, 2, wifiRssi = -82, download = 12.0, latency = 65.0, stability = "UNSTABLE")
        )
        val summaries = LocationIntelligenceEngine.summarizeAll(listOf(l1, l2, l3), measurements)
        val insights = LocationIntelligenceEngine.generateInsights(summaries)

        assertEquals("Living Room", insights.firstOrNull { it.id == "strongest_wifi" }?.locationName)
        assertEquals("Balcony", insights.firstOrNull { it.id == "weakest_wifi" }?.locationName)
        assertEquals("Living Room", insights.firstOrNull { it.id == "best_download" }?.locationName)
        assertEquals("Balcony", insights.firstOrNull { it.id == "frequent_issues" }?.locationName)
        assertNotNull(insights.firstOrNull { it.id == "insufficient_locations" })
    }
}
