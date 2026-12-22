package com.example.usage

import com.example.data.local.room.NetworkUsageBucketEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Pure local statistical engine for Phase 8 data consumption analytics.
 *
 * Computes:
 * - Period boundaries (Daily, Weekly, Monthly, Custom) and period keys for limit deduplication.
 * - Hourly (Daily) or Daily (Weekly/Monthly/Custom) series breakdowns.
 * - Wi-Fi vs Mobile comparisons without fabricating missing periods.
 * - Local pattern insights (peak hour, peak day, weekday vs weekend, unusual spikes).
 */
object UsageAnalyticsEngine {

    const val HOUR_MS = 60L * 60L * 1000L
    const val DAY_MS = 24L * HOUR_MS

    fun floorToHour(timestampMillis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = timestampMillis
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun startOfDay(timestampMillis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = timestampMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun startOfWeek(timestampMillis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = startOfDay(timestampMillis)
            val diff = (get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7
            add(Calendar.DAY_OF_YEAR, -diff)
        }
        return cal.timeInMillis
    }

    fun startOfMonth(timestampMillis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = startOfDay(timestampMillis)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.timeInMillis
    }

    fun periodBounds(
        period: UsagePeriod,
        nowMillis: Long,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null
    ): Pair<Long, Long> = when (period) {
        UsagePeriod.DAILY -> {
            val start = startOfDay(nowMillis)
            start to (start + DAY_MS - 1L)
        }
        UsagePeriod.WEEKLY -> {
            val start = startOfDay(nowMillis) - 6L * DAY_MS
            start to (startOfDay(nowMillis) + DAY_MS - 1L)
        }
        UsagePeriod.MONTHLY -> {
            val start = startOfMonth(nowMillis)
            val cal = Calendar.getInstance().apply {
                timeInMillis = start
                add(Calendar.MONTH, 1)
                add(Calendar.MILLISECOND, -1)
            }
            start to cal.timeInMillis
        }
        UsagePeriod.CUSTOM -> {
            val rawStart = customStartMillis ?: (startOfDay(nowMillis) - 6L * DAY_MS)
            val rawEnd = customEndMillis ?: nowMillis
            val s = startOfDay(minOf(rawStart, rawEnd))
            val e = startOfDay(maxOf(rawStart, rawEnd)) + DAY_MS - 1L
            s to e
        }
    }

    fun periodKey(scope: UsageLimitScope, nowMillis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val y = cal.get(Calendar.YEAR)
        return when (scope) {
            UsageLimitScope.DAILY -> String.format(Locale.US, "%04d-D%03d", y, cal.get(Calendar.DAY_OF_YEAR))
            UsageLimitScope.WEEKLY -> String.format(Locale.US, "%04d-W%02d", y, cal.get(Calendar.WEEK_OF_YEAR))
            UsageLimitScope.MONTHLY, UsageLimitScope.WIFI, UsageLimitScope.MOBILE ->
                String.format(Locale.US, "%04d-M%02d", y, cal.get(Calendar.MONTH) + 1)
        }
    }

    fun aggregateTotals(
        buckets: List<NetworkUsageBucketEntity>,
        networkFilter: UsageNetworkFilter = UsageNetworkFilter.ALL
    ): UsageTotals {
        val filtered = filterBuckets(buckets, networkFilter)
        if (filtered.isEmpty()) return UsageTotals()
        return UsageTotals(
            rxBytes = filtered.sumOf { it.rxBytes },
            txBytes = filtered.sumOf { it.txBytes },
            hanRxBytes = filtered.sumOf { it.hanRxBytes },
            hanTxBytes = filtered.sumOf { it.hanTxBytes },
            isApproximate = filtered.any { it.isApproximate },
            hasData = true
        )
    }

    fun buildSummary(
        period: UsagePeriod,
        allBuckets: List<NetworkUsageBucketEntity>,
        networkFilter: UsageNetworkFilter = UsageNetworkFilter.ALL,
        nowMillis: Long = System.currentTimeMillis(),
        customStartMillis: Long? = null,
        customEndMillis: Long? = null
    ): UsageSummaryStats {
        val (start, end) = periodBounds(period, nowMillis, customStartMillis, customEndMillis)
        val inRange = allBuckets.filter { it.hourBucketMillis in start..end }
        val totals = aggregateTotals(inRange, networkFilter)
        val wifiTotals = aggregateTotals(inRange, UsageNetworkFilter.WIFI)
        val mobileTotals = aggregateTotals(inRange, UsageNetworkFilter.MOBILE)

        val series = if (period == UsagePeriod.DAILY) {
            buildHourlySeries(inRange, start, networkFilter)
        } else {
            buildDailySeries(inRange, start, end, networkFilter)
        }

        val activePoints = series.filter { it.totalBytes > 0L }
        val highest = activePoints.maxByOrNull { it.totalBytes }
        val distinctDays = inRange.map { startOfDay(it.hourBucketMillis) }.toSet().size
        val avgDaily = if (distinctDays > 0) totals.totalBytes / distinctDays else 0L

        val prevTotal = computePreviousPeriodTotal(period, allBuckets, start, end, networkFilter)
        val deltaPct = if (prevTotal != null && prevTotal > 0L) {
            ((totals.totalBytes - prevTotal).toDouble() / prevTotal.toDouble()) * 100.0
        } else {
            null
        }

        return UsageSummaryStats(
            period = period,
            rangeStartMillis = start,
            rangeEndMillis = end,
            totals = totals,
            wifiTotals = wifiTotals,
            mobileTotals = mobileTotals,
            series = series,
            averageDailyBytes = avgDaily,
            highestPeriodLabel = highest?.label,
            highestPeriodBytes = highest?.totalBytes ?: 0L,
            previousPeriodTotalBytes = prevTotal,
            deltaVsPreviousPercent = deltaPct,
            daysWithData = distinctDays
        )
    }

    fun detectPatterns(
        allBuckets: List<NetworkUsageBucketEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<UsagePatternInsight> {
        if (allBuckets.isEmpty()) return emptyList()
        val insights = mutableListOf<UsagePatternInsight>()

        // 1. Peak hour of day (requires >= 3 hourly records)
        val byHour = allBuckets.groupBy {
            Calendar.getInstance().apply { timeInMillis = it.hourBucketMillis }.get(Calendar.HOUR_OF_DAY)
        }.mapValues { (_, list) -> list.sumOf { it.totalBytes } }

        val distinctHours = allBuckets.map { it.hourBucketMillis }.toSet().size
        if (distinctHours >= 3 && byHour.isNotEmpty()) {
            val peak = byHour.maxByOrNull { it.value }!!
            if (peak.value > 0L) {
                val hLabel = String.format(Locale.US, "%02d:00–%02d:00", peak.key, (peak.key + 1) % 24)
                insights.add(
                    UsagePatternInsight(
                        id = "peak_hour",
                        title = "Peak usage hour: $hLabel",
                        description = "Most recorded traffic occurred during this hour window.",
                        detail = "${UsageByteFormatter.format(peak.value)} total across recorded days."
                    )
                )
            }
        }

        // 2. Daily aggregates for peak day, weekday vs weekend, and unusual spike detection
        val byDay = allBuckets.groupBy { startOfDay(it.hourBucketMillis) }
            .mapValues { (_, list) -> list.sumOf { it.totalBytes } }

        if (byDay.size >= 2) {
            val peakDay = byDay.maxByOrNull { it.value }!!
            val dayFmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
            val avg = byDay.values.average().toLong()
            insights.add(
                UsagePatternInsight(
                    id = "peak_day",
                    title = "Highest day: ${dayFmt.format(Date(peakDay.key))}",
                    description = "${UsageByteFormatter.format(peakDay.value)} consumed vs ${UsageByteFormatter.format(avg)} daily average.",
                    detail = "Based on ${byDay.size} day(s) of recorded local data."
                )
            )

            // Spike check: today >= 2x baseline average of prior days (requires >= 3 prior days)
            val todayKey = startOfDay(nowMillis)
            val todayBytes = byDay[todayKey] ?: 0L
            val priorDays = byDay.filterKeys { it < todayKey }.values
            if (priorDays.size >= 3 && todayBytes > 0L) {
                val baseline = priorDays.average()
                if (baseline > 0.0 && todayBytes >= baseline * 1.8) {
                    val factor = todayBytes / baseline
                    insights.add(
                        UsagePatternInsight(
                            id = "unusual_spike",
                            title = "Unusual consumption increase today",
                            description = "Today is ${String.format(Locale.US, "%.1fx", factor)} your recent daily average.",
                            detail = "${UsageByteFormatter.format(todayBytes)} today vs ${UsageByteFormatter.format(baseline.toLong())} baseline.",
                            isWarning = true
                        )
                    )
                }
            }
        }

        // 3. Weekday vs weekend comparison (requires at least 1 weekday and 1 weekend day)
        val weekdayTotals = mutableListOf<Long>()
        val weekendTotals = mutableListOf<Long>()
        byDay.forEach { (dayStart, total) ->
            val dow = Calendar.getInstance().apply { timeInMillis = dayStart }.get(Calendar.DAY_OF_WEEK)
            if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) weekendTotals.add(total)
            else weekdayTotals.add(total)
        }
        if (weekdayTotals.isNotEmpty() && weekendTotals.isNotEmpty()) {
            val wdAvg = weekdayTotals.average().toLong()
            val weAvg = weekendTotals.average().toLong()
            val higher = if (weAvg >= wdAvg) "Weekend" else "Weekday"
            insights.add(
                UsagePatternInsight(
                    id = "weekday_weekend",
                    title = "$higher usage tends to be higher",
                    description = "Weekdays avg ${UsageByteFormatter.format(wdAvg)} • Weekends avg ${UsageByteFormatter.format(weAvg)}.",
                    detail = "${weekdayTotals.size} weekday(s) and ${weekendTotals.size} weekend day(s) sampled."
                )
            )
        }

        // 4. Wi-Fi vs Mobile share
        val wifiTotal = allBuckets.filter { it.networkType == UsageNetworkTypes.WIFI }.sumOf { it.totalBytes }
        val mobTotal = allBuckets.filter { it.networkType == UsageNetworkTypes.MOBILE }.sumOf { it.totalBytes }
        val combined = wifiTotal + mobTotal
        if (combined > 0L) {
            val wifiPct = (wifiTotal.toDouble() / combined.toDouble()) * 100.0
            val dominant = if (wifiTotal >= mobTotal) "Wi-Fi" else "Mobile Data"
            insights.add(
                UsagePatternInsight(
                    id = "network_share",
                    title = "$dominant carries most traffic",
                    description = "Wi-Fi ${String.format(Locale.US, "%.0f%%", wifiPct)} • Mobile ${String.format(Locale.US, "%.0f%%", 100.0 - wifiPct)}.",
                    detail = "${UsageByteFormatter.format(wifiTotal)} Wi-Fi vs ${UsageByteFormatter.format(mobTotal)} Mobile."
                )
            )
        }

        return insights
    }

    private fun buildHourlySeries(
        inRange: List<NetworkUsageBucketEntity>,
        dayStartMillis: Long,
        networkFilter: UsageNetworkFilter
    ): List<UsageSeriesPoint> {
        val grouped = inRange.groupBy { floorToHour(it.hourBucketMillis) }
        return (0..23).map { hour ->
            val bucketMs = dayStartMillis + hour * HOUR_MS
            val rows = filterBuckets(grouped[bucketMs].orEmpty(), networkFilter)
            val allRows = grouped[bucketMs].orEmpty()
            UsageSeriesPoint(
                bucketMillis = bucketMs,
                label = String.format(Locale.US, "%02d", hour),
                rxBytes = rows.sumOf { it.rxBytes },
                txBytes = rows.sumOf { it.txBytes },
                wifiBytes = allRows.filter { it.networkType == UsageNetworkTypes.WIFI }.sumOf { it.totalBytes },
                mobileBytes = allRows.filter { it.networkType == UsageNetworkTypes.MOBILE }.sumOf { it.totalBytes },
                isApproximate = rows.any { it.isApproximate }
            )
        }
    }

    private fun buildDailySeries(
        inRange: List<NetworkUsageBucketEntity>,
        startMillis: Long,
        endMillis: Long,
        networkFilter: UsageNetworkFilter
    ): List<UsageSeriesPoint> {
        val grouped = inRange.groupBy { startOfDay(it.hourBucketMillis) }
        val fmt = SimpleDateFormat("MMM d", Locale.getDefault())
        val shortFmt = SimpleDateFormat("EEE", Locale.getDefault())
        val totalDays = (((endMillis - startMillis) / DAY_MS) + 1L).toInt().coerceIn(1, 90)
        return (0 until totalDays).map { offset ->
            val dayMs = startMillis + offset * DAY_MS
            val rows = filterBuckets(grouped[dayMs].orEmpty(), networkFilter)
            val allRows = grouped[dayMs].orEmpty()
            UsageSeriesPoint(
                bucketMillis = dayMs,
                label = if (totalDays <= 7) shortFmt.format(Date(dayMs)) else fmt.format(Date(dayMs)),
                rxBytes = rows.sumOf { it.rxBytes },
                txBytes = rows.sumOf { it.txBytes },
                wifiBytes = allRows.filter { it.networkType == UsageNetworkTypes.WIFI }.sumOf { it.totalBytes },
                mobileBytes = allRows.filter { it.networkType == UsageNetworkTypes.MOBILE }.sumOf { it.totalBytes },
                isApproximate = rows.any { it.isApproximate }
            )
        }
    }

    private fun computePreviousPeriodTotal(
        period: UsagePeriod,
        allBuckets: List<NetworkUsageBucketEntity>,
        startMillis: Long,
        endMillis: Long,
        networkFilter: UsageNetworkFilter
    ): Long? {
        val prevRange: Pair<Long, Long> = when (period) {
            UsagePeriod.DAILY -> (startMillis - DAY_MS) to (startMillis - 1L)
            UsagePeriod.WEEKLY -> (startMillis - 7L * DAY_MS) to (startMillis - 1L)
            UsagePeriod.MONTHLY -> {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = startMillis
                    add(Calendar.MONTH, -1)
                }
                val prevStart = cal.timeInMillis
                prevStart to (startMillis - 1L)
            }
            UsagePeriod.CUSTOM -> {
                val span = (endMillis - startMillis) + 1L
                (startMillis - span) to (startMillis - 1L)
            }
        }
        val prevBuckets = filterBuckets(
            allBuckets.filter { it.hourBucketMillis in prevRange.first..prevRange.second },
            networkFilter
        )
        return if (prevBuckets.isEmpty()) null else prevBuckets.sumOf { it.totalBytes }
    }

    private fun filterBuckets(
        buckets: List<NetworkUsageBucketEntity>,
        filter: UsageNetworkFilter
    ): List<NetworkUsageBucketEntity> = when (filter) {
        UsageNetworkFilter.ALL -> buckets
        UsageNetworkFilter.WIFI -> buckets.filter { it.networkType == UsageNetworkTypes.WIFI }
        UsageNetworkFilter.MOBILE -> buckets.filter { it.networkType == UsageNetworkTypes.MOBILE }
    }
}
