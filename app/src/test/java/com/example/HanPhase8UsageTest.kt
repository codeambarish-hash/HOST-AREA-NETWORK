package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.NetworkUsageBucketEntity
import com.example.data.local.room.NetworkUsageSessionEntity
import com.example.usage.RawUsageCounters
import com.example.usage.UsageAnalyticsEngine
import com.example.usage.UsageByteFormatter
import com.example.usage.UsageDeltaCalculator
import com.example.usage.UsageLimitEvaluator
import com.example.usage.UsageLimitRepository
import com.example.usage.UsageLimitScope
import com.example.usage.UsageLimitSettings
import com.example.usage.UsageNetworkFilter
import com.example.usage.UsageNetworkTypes
import com.example.usage.UsagePeriod
import com.example.usage.UsageTotals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HanPhase8UsageTest {

    private fun timeAt(year: Int, monthZeroBased: Int, day: Int, hour: Int): Long = Calendar.getInstance().apply {
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, monthZeroBased)
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun byteFormatter_formatsUnitsAccurately() {
        assertEquals("0 B", UsageByteFormatter.format(0L))
        assertEquals("512 B", UsageByteFormatter.format(512L))
        assertEquals("2 KB", UsageByteFormatter.format(2_048L))
        assertEquals("1.5 MB", UsageByteFormatter.format(1_572_864L))
        assertEquals("2.00 GB", UsageByteFormatter.format(2L * 1_073_741_824L))
        assertEquals("10 GB", UsageByteFormatter.formatCompactMbLimit(10_240L))
        assertEquals("512 MB", UsageByteFormatter.formatCompactMbLimit(512L))
    }

    @Test
    fun deltaCalculator_splitsWifiAndMobileWithoutDoubleCountingAndHandlesResets() {
        val base = RawUsageCounters(
            totalRxBytes = 10_000L,
            totalTxBytes = 2_000L,
            mobileRxBytes = 4_000L,
            mobileTxBytes = 1_000L,
            hanRxBytes = 500L,
            hanTxBytes = 100L,
            elapsedRealtimeMs = 100_000L,
            timestampMillis = 1_700_000_000_000L
        )

        // First sample stores baseline only
        val first = UsageDeltaCalculator.computeDeltas(null, base, UsageNetworkTypes.WIFI)
        assertTrue(first.isSupported)
        assertTrue(first.isFirstBaseline)
        assertTrue(first.deltas.isEmpty())

        // Normal delta: +6000 total RX (+2000 mobile, +4000 wifi), +1500 total TX (+500 mobile, +1000 wifi)
        val next = base.copy(
            totalRxBytes = 16_000L,
            totalTxBytes = 3_500L,
            mobileRxBytes = 6_000L,
            mobileTxBytes = 1_500L,
            hanRxBytes = 750L,
            hanTxBytes = 150L,
            elapsedRealtimeMs = 160_000L,
            timestampMillis = 1_700_000_060_000L
        )
        val outcome = UsageDeltaCalculator.computeDeltas(base, next, UsageNetworkTypes.WIFI)
        assertTrue(outcome.isSupported)
        assertFalse(outcome.wasCounterReset)
        val mob = outcome.deltas.first { it.networkType == UsageNetworkTypes.MOBILE }
        val wifi = outcome.deltas.first { it.networkType == UsageNetworkTypes.WIFI }
        assertEquals(2_000L, mob.rxBytes)
        assertEquals(500L, mob.txBytes)
        assertEquals(4_000L, wifi.rxBytes)
        assertEquals(1_000L, wifi.txBytes)
        assertTrue(wifi.isApproximate)
        assertEquals(6_000L, mob.rxBytes + wifi.rxBytes)
        assertEquals(250L, wifi.hanRxBytes)
        assertEquals(0L, mob.hanRxBytes)

        // Device reboot (elapsedRealtime went backwards)
        val rebooted = next.copy(
            totalRxBytes = 1_000L,
            totalTxBytes = 500L,
            elapsedRealtimeMs = 5_000L
        )
        val rebootOutcome = UsageDeltaCalculator.computeDeltas(next, rebooted, UsageNetworkTypes.WIFI)
        assertTrue(rebootOutcome.wasCounterReset)
        assertTrue(rebootOutcome.deltas.isEmpty())

        // Unsupported counters
        val unsupported = next.copy(totalRxBytes = -1L, totalTxBytes = -1L)
        val unsupportedOutcome = UsageDeltaCalculator.computeDeltas(next, unsupported, UsageNetworkTypes.WIFI)
        assertFalse(unsupportedOutcome.isSupported)
        assertTrue(unsupportedOutcome.deltas.isEmpty())
    }

    @Test
    fun analyticsEngine_aggregatesDailyWeeklyMonthlyCustomAndDetectsPatterns() {
        // 2026-06-15 is Monday (weekday); 2026-06-13 is Saturday (weekend)
        val now = timeAt(2026, Calendar.JUNE, 15, 18)
        val buckets = listOf(
            // Today (Mon) - big spike at 14:00
            NetworkUsageBucketEntity(
                hourBucketMillis = timeAt(2026, Calendar.JUNE, 15, 10),
                networkType = UsageNetworkTypes.WIFI,
                rxBytes = 100_000L,
                txBytes = 20_000L,
                totalBytes = 120_000L
            ),
            NetworkUsageBucketEntity(
                hourBucketMillis = timeAt(2026, Calendar.JUNE, 15, 14),
                networkType = UsageNetworkTypes.WIFI,
                rxBytes = 600_000L,
                txBytes = 100_000L,
                totalBytes = 700_000L
            ),
            NetworkUsageBucketEntity(
                hourBucketMillis = timeAt(2026, Calendar.JUNE, 15, 14),
                networkType = UsageNetworkTypes.MOBILE,
                rxBytes = 80_000L,
                txBytes = 20_000L,
                totalBytes = 100_000L
            ),
            // Prior 3 days (Sun, Sat, Fri) baseline ~200_000 each
            NetworkUsageBucketEntity(
                hourBucketMillis = timeAt(2026, Calendar.JUNE, 14, 14),
                networkType = UsageNetworkTypes.WIFI,
                rxBytes = 150_000L,
                txBytes = 50_000L,
                totalBytes = 200_000L
            ),
            NetworkUsageBucketEntity(
                hourBucketMillis = timeAt(2026, Calendar.JUNE, 13, 14),
                networkType = UsageNetworkTypes.MOBILE,
                rxBytes = 180_000L,
                txBytes = 20_000L,
                totalBytes = 200_000L
            ),
            NetworkUsageBucketEntity(
                hourBucketMillis = timeAt(2026, Calendar.JUNE, 12, 14),
                networkType = UsageNetworkTypes.WIFI,
                rxBytes = 160_000L,
                txBytes = 40_000L,
                totalBytes = 200_000L
            )
        )

        val daily = UsageAnalyticsEngine.buildSummary(UsagePeriod.DAILY, buckets, UsageNetworkFilter.ALL, now)
        assertEquals(24, daily.series.size)
        assertEquals(920_000L, daily.totals.totalBytes)
        assertEquals(820_000L, daily.wifiTotals.totalBytes)
        assertEquals(100_000L, daily.mobileTotals.totalBytes)
        assertEquals("14", daily.highestPeriodLabel)
        assertEquals(800_000L, daily.highestPeriodBytes)

        val weekly = UsageAnalyticsEngine.buildSummary(UsagePeriod.WEEKLY, buckets, UsageNetworkFilter.ALL, now)
        assertEquals(7, weekly.series.size)
        assertEquals(1_520_000L, weekly.totals.totalBytes)
        assertEquals(4, weekly.daysWithData)

        val wifiOnly = UsageAnalyticsEngine.buildSummary(UsagePeriod.MONTHLY, buckets, UsageNetworkFilter.WIFI, now)
        assertEquals(1_220_000L, wifiOnly.totals.totalBytes)

        val custom = UsageAnalyticsEngine.buildSummary(
            UsagePeriod.CUSTOM,
            buckets,
            UsageNetworkFilter.ALL,
            now,
            customStartMillis = timeAt(2026, Calendar.JUNE, 13, 0),
            customEndMillis = timeAt(2026, Calendar.JUNE, 14, 23)
        )
        assertEquals(400_000L, custom.totals.totalBytes)

        val patterns = UsageAnalyticsEngine.detectPatterns(buckets, now)
        val ids = patterns.map { it.id }.toSet()
        assertTrue("peak_hour" in ids)
        assertTrue("peak_day" in ids)
        assertTrue("unusual_spike" in ids)
        assertTrue("weekday_weekend" in ids)
        assertTrue("network_share" in ids)

        // Empty history produces zero insights
        assertTrue(UsageAnalyticsEngine.detectPatterns(emptyList(), now).isEmpty())
    }

    @Test
    fun limitEvaluator_firesHighestThresholdOnceAndRespectsDeduplication() {
        val now = timeAt(2026, Calendar.JUNE, 15, 12)
        val settings = UsageLimitSettings(
            alertsEnabled = true,
            dailyLimitEnabled = true,
            dailyLimitMb = 1_000L,
            enabledThresholds = setOf(50, 75, 90, 100)
        )
        val fired = mutableSetOf<String>()
        val mb = UsageLimitSettings.BYTES_PER_MB

        // Jumping directly to 92% fires 90% only (marks 50, 75, 90 fired)
        val prog92 = UsageLimitEvaluator.buildProgress(
            settings = settings,
            todayTotals = UsageTotals(rxBytes = 920L * mb, hasData = true),
            weekTotals = UsageTotals(),
            monthTotals = UsageTotals(),
            monthWifiTotals = UsageTotals(),
            monthMobileTotals = UsageTotals(),
            nowMillis = now
        )
        val events1 = UsageLimitEvaluator.evaluateAlerts(
            settings = settings,
            progressList = prog92,
            hasFired = { s, k, t -> "${s.storageKey}_${k}_$t" in fired },
            markFired = { s, k, t -> fired.add("${s.storageKey}_${k}_$t") },
            nowMillis = now
        )
        assertEquals(1, events1.size)
        assertTrue(events1.first().title.contains("90%"))

        // Re-evaluating at 92% emits nothing (deduplicated)
        val events2 = UsageLimitEvaluator.evaluateAlerts(
            settings = settings,
            progressList = prog92,
            hasFired = { s, k, t -> "${s.storageKey}_${k}_$t" in fired },
            markFired = { s, k, t -> fired.add("${s.storageKey}_${k}_$t") },
            nowMillis = now
        )
        assertTrue(events2.isEmpty())

        // Crossing 100% emits the 100% alert
        val prog105 = UsageLimitEvaluator.buildProgress(
            settings = settings,
            todayTotals = UsageTotals(rxBytes = 1_050L * mb, hasData = true),
            weekTotals = UsageTotals(),
            monthTotals = UsageTotals(),
            monthWifiTotals = UsageTotals(),
            monthMobileTotals = UsageTotals(),
            nowMillis = now
        )
        val events3 = UsageLimitEvaluator.evaluateAlerts(
            settings = settings,
            progressList = prog105,
            hasFired = { s, k, t -> "${s.storageKey}_${k}_$t" in fired },
            markFired = { s, k, t -> fired.add("${s.storageKey}_${k}_$t") },
            nowMillis = now
        )
        assertEquals(1, events3.size)
        assertTrue(events3.first().title.contains("100%"))
    }

    @Test
    fun usageLimitRepository_persistsSettingsAndBaselines() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = UsageLimitRepository(context)
        repo.updateSettings {
            it.copy(
                dailyLimitEnabled = true,
                dailyLimitMb = 3_072L,
                mobileLimitEnabled = true,
                mobileLimitMb = 15_360L,
                enabledThresholds = setOf(75, 100)
            )
        }
        repo.markThresholdFired(UsageLimitScope.DAILY, "2026-D166", 75)
        val sample = RawUsageCounters(100, 20, 40, 10, 5, 2, 1000, 2000)
        repo.savePersistedBaseline(sample)

        val reloaded = UsageLimitRepository(context)
        val s = reloaded.getSettings()
        assertTrue(s.dailyLimitEnabled)
        assertEquals(3_072L, s.dailyLimitMb)
        assertTrue(s.mobileLimitEnabled)
        assertEquals(15_360L, s.mobileLimitMb)
        assertEquals(setOf(75, 100), s.enabledThresholds)
        assertTrue(reloaded.hasFiredThreshold(UsageLimitScope.DAILY, "2026-D166", 75))
        assertFalse(reloaded.hasFiredThreshold(UsageLimitScope.DAILY, "2026-D166", 90))
        val loadedBase = reloaded.readPersistedBaseline()
        assertNotNull(loadedBase)
        assertEquals(100L, loadedBase?.totalRxBytes)
    }

    @Test
    fun roomUsageTables_storeBucketsAndSeparateSessionsCleanly() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, HanDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val bucketDao = db.networkUsageBucketDao()
            val sessionDao = db.networkUsageSessionDao()
            val hour = timeAt(2026, Calendar.JUNE, 15, 12)

            bucketDao.upsert(
                NetworkUsageBucketEntity(
                    hourBucketMillis = hour,
                    networkType = UsageNetworkTypes.WIFI,
                    rxBytes = 500L,
                    txBytes = 100L,
                    totalBytes = 600L
                )
            )
            // Unique composite index prevents duplicate rows for same (hour, networkType)
            bucketDao.upsert(
                NetworkUsageBucketEntity(
                    hourBucketMillis = hour,
                    networkType = UsageNetworkTypes.WIFI,
                    rxBytes = 800L,
                    txBytes = 200L,
                    totalBytes = 1_000L
                )
            )
            val rows = bucketDao.getAllSnapshot()
            assertEquals(1, rows.size)
            assertEquals(1_000L, rows.first().totalBytes)

            sessionDao.insert(
                NetworkUsageSessionEntity(
                    monitoringSessionId = 7L,
                    startedAt = hour,
                    endedAt = hour + 60_000L,
                    networkType = UsageNetworkTypes.WIFI,
                    rxBytes = 300L,
                    txBytes = 50L,
                    hanRxBytes = 25L,
                    hanTxBytes = 10L
                )
            )
            val sessions = sessionDao.observeRecent().first()
            assertEquals(1, sessions.size)
            assertEquals(300L, sessions.first().rxBytes)
            assertEquals(25L, sessions.first().hanRxBytes)
        } finally {
            db.close()
        }
    }
}
