package com.example

import com.example.data.local.room.SpeedTestEntity
import com.example.data.telemetry.NearbyWifiNetwork
import com.example.data.telemetry.SpeedTestAnalytics
import com.example.data.telemetry.WifiBandFilter
import com.example.data.telemetry.WifiChannelAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HanAnalyticsAndChannelTest {

    @Test
    fun speedTestAnalytics_computesAccurateStatisticsTrendsAndTransportBreakdown() {
        val empty = SpeedTestAnalytics.analyze(emptyList())
        assertEquals(0, empty.totalRuns)
        assertFalse(empty.hasAnySpeedData)
        assertNull(empty.avgDownloadMbps)

        val runs = listOf(
            // Newest first (as Room ORDER BY timestamp DESC returns)
            SpeedTestEntity(
                id = 4, timestamp = 4000L, networkType = "Wi-Fi",
                downloadAverageMbps = 120.0, uploadAverageMbps = 40.0,
                pingMs = 12.0, jitterMs = 2.0,
                testEndpoint = "cloudflare", testStatus = "COMPLETED"
            ),
            SpeedTestEntity(
                id = 3, timestamp = 3000L, networkType = "Wi-Fi",
                downloadAverageMbps = 100.0, uploadAverageMbps = 30.0,
                pingMs = 18.0, jitterMs = 4.0,
                testEndpoint = "cloudflare", testStatus = "COMPLETED"
            ),
            SpeedTestEntity(
                id = 2, timestamp = 2000L, networkType = "Mobile Data",
                downloadAverageMbps = 50.0, uploadAverageMbps = 15.0,
                pingMs = 38.0, jitterMs = 8.0,
                testEndpoint = "cloudflare", testStatus = "COMPLETED"
            ),
            SpeedTestEntity(
                id = 1, timestamp = 1000L, networkType = "Mobile Data",
                downloadAverageMbps = null, uploadAverageMbps = null,
                pingMs = null, jitterMs = null,
                testEndpoint = "cloudflare", testStatus = "FAILED: No internet"
            )
        )

        val stats = SpeedTestAnalytics.analyze(runs)
        assertEquals(4, stats.totalRuns)
        assertEquals(3, stats.completedRuns)
        assertEquals(1, stats.failedRuns)
        assertTrue(stats.hasAnySpeedData)
        assertEquals(75.0, stats.successRatePercent!!, 0.01)

        // Chronological order for chart (oldest -> newest)
        assertEquals(listOf(2L, 3L, 4L), stats.points.map { it.id })
        assertEquals(90.0, stats.avgDownloadMbps!!, 0.01)
        assertEquals(120.0, stats.maxDownloadMbps!!, 0.01)
        assertEquals(50.0, stats.minDownloadMbps!!, 0.01)
        assertEquals(12.0, stats.bestPingMs!!, 0.01)
        assertEquals(110.0, stats.wifiAvgDownloadMbps!!, 0.01)
        assertEquals(50.0, stats.mobileAvgDownloadMbps!!, 0.01)
        assertEquals(2, stats.wifiTestCount)
        assertEquals(1, stats.mobileTestCount)
        // Download improved from 50 -> 120 (+140%)
        assertEquals(140.0, stats.downloadTrendDeltaPercent!!, 0.01)
    }

    @Test
    fun wifiChannelAnalyzer_selectsOptimalNonOverlappingChannelAndExcludesOwnBssid() {
        val emptyReport = WifiChannelAnalyzer.analyzeBand(
            band = WifiBandFilter.BAND_2_4,
            nearbyNetworks = emptyList()
        )
        assertNull(emptyReport.recommendedChannel)
        assertTrue(emptyReport.networksInBand.isEmpty())

        val neighbors = listOf(
            // User's own router on Ch 1
            NearbyWifiNetwork("MyHome", "aa:bb:cc:dd:ee:01", -42, 2412, 1, "2.4 GHz", "WPA2"),
            // Heavy congestion near Ch 1 and Ch 6
            NearbyWifiNetwork("NeighborA", "11:22:33:44:55:01", -48, 2412, 1, "2.4 GHz", "WPA2"),
            NearbyWifiNetwork("NeighborB", "11:22:33:44:55:02", -52, 2417, 2, "2.4 GHz", "WPA2"),
            NearbyWifiNetwork("NeighborC", "11:22:33:44:55:03", -50, 2437, 6, "2.4 GHz", "WPA2"),
            NearbyWifiNetwork("NeighborD", "11:22:33:44:55:04", -60, 2442, 7, "2.4 GHz", "WPA2")
        )

        val report = WifiChannelAnalyzer.analyzeBand(
            band = WifiBandFilter.BAND_2_4,
            nearbyNetworks = neighbors,
            activeBssid = "aa:bb:cc:dd:ee:01",
            activeSsid = "MyHome",
            activeChannel = 1,
            activeBandLabel = "2.4 GHz"
        )

        val recommended = report.recommendedChannel!!
        val current = report.currentChannelScore!!
        assertEquals(11, recommended.channel)
        assertTrue(recommended.interferencePercent <= 5)
        assertEquals(0, recommended.overlappingApCount)
        assertEquals(1, current.channel)
        assertTrue(current.interferencePercent > 40)
        assertTrue(recommended.interferencePercent < current.interferencePercent)
        assertTrue(report.summaryReason.contains("Ch 11"))
    }

    @Test
    fun wifiChannelAnalyzer_handlesFiveGhzBandsAccurately() {
        val aps = listOf(
            NearbyWifiNetwork("Office5G_A", "aa:00:00:00:00:01", -50, 5180, 36, "5 GHz", "WPA3"),
            NearbyWifiNetwork("Office5G_B", "aa:00:00:00:00:02", -55, 5180, 36, "5 GHz", "WPA3"),
            NearbyWifiNetwork("Office5G_C", "aa:00:00:00:00:03", -60, 5200, 40, "5 GHz", "WPA2")
        )
        val report = WifiChannelAnalyzer.analyzeBand(
            band = WifiBandFilter.BAND_5,
            nearbyNetworks = aps,
            activeChannel = 36,
            activeBandLabel = "5 GHz"
        )
        val ch36 = report.scores.first { it.channel == 36 }
        val ch149 = report.scores.first { it.channel == 149 }
        assertTrue(ch36.interferencePercent > ch149.interferencePercent)
        assertEquals(0, ch149.interferencePercent)
        assertNotNull(report.recommendedChannel)
        assertEquals(0, report.recommendedChannel!!.interferencePercent)
    }
}
