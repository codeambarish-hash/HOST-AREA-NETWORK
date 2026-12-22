package com.example.intelligence

import com.example.data.local.MeasurementRecord
import com.example.data.local.room.DiagnosticSessionDao
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.DnsDiagnosticDao
import com.example.data.local.room.NetworkAnomalyDao
import com.example.data.local.room.NetworkAnomalyEntity
import com.example.data.local.room.NetworkEventDao
import com.example.data.local.room.NetworkInsightDao
import com.example.data.local.room.NetworkInsightEntity
import com.example.data.local.room.NetworkRecommendationDao
import com.example.data.local.room.NetworkRecommendationEntity
import com.example.data.local.room.SignalDiagnosticDao
import com.example.data.local.room.SignalMeasurementDao
import com.example.data.local.room.SpeedTestDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Module 9 — Local Intelligence Repository.
 * Coordinates reading existing Phase 1–3 Room tables on Dispatchers.IO, running statistical engines,
 * caching identical fingerprints to avoid redundant recomputation, deduplicating persisted rows,
 * and supporting dismissal/clear operations without touching Phase 1–3 history.
 */
class IntelligenceRepository(
    private val speedTestDao: SpeedTestDao,
    private val signalDiagnosticDao: SignalDiagnosticDao,
    private val networkEventDao: NetworkEventDao,
    private val signalMeasurementDao: SignalMeasurementDao,
    private val diagnosticSessionDao: DiagnosticSessionDao,
    private val dnsDiagnosticDao: DnsDiagnosticDao,
    private val insightDao: NetworkInsightDao,
    private val anomalyDao: NetworkAnomalyDao,
    private val recommendationDao: NetworkRecommendationDao
) {
    val insightsFlow: Flow<List<NetworkInsightEntity>> = insightDao.observeRecent(100)
    val anomaliesFlow: Flow<List<NetworkAnomalyEntity>> = anomalyDao.observeRecent(100)
    val recommendationsFlow: Flow<List<NetworkRecommendationEntity>> = recommendationDao.observeRecent(100)

    private var lastFingerprint: String? = null
    private var lastSnapshot: IntelligenceComputationResult? = null

    data class IntelligenceComputationResult(
        val qualityReport: NetworkQualityReport,
        val trendResult: TrendAnalysisResult,
        val predictionReport: PredictionReport?,
        val comparisonResult: NetworkComparisonResult,
        val availableLocationOptions: List<Pair<String, String>>,
        val availableWifiSsids: List<String>,
        val totalRecords: Int,
        val analyzedAtMillis: Long
    )

    suspend fun runLocalAnalysis(
        settings: IntelligenceSettings,
        networkTypeLabel: String,
        trendPeriod: TrendPeriod,
        comparisonMode: ComparisonMode,
        placeMeasurements: List<MeasurementRecord>,
        locationIdA: String? = null,
        locationIdB: String? = null,
        wifiSsidA: String? = null,
        wifiSsidB: String? = null,
        force: Boolean = false
    ): IntelligenceComputationResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val dayMs = 24L * 60L * 60L * 1000L
        val windowMs = settings.analysisPeriodDays.coerceIn(1, 90) * dayMs
        val currentStart = now - windowMs
        val prevStart = currentStart - windowMs
        val maxLookback = minOf(prevStart, now - 90L * dayMs)

        // Read bounded snapshots from existing Room tables (preserving all history)
        val allSpeed = speedTestDao.getAllSnapshot().filter { it.timestamp >= maxLookback }
        val allDiag = signalDiagnosticDao.getAllSnapshot().filter { it.timestamp >= maxLookback }
        val allEvents = networkEventDao.getAllSnapshot().filter { it.timestamp >= maxLookback }
        val allSessions = diagnosticSessionDao.getSince(maxLookback)
        val allDns = dnsDiagnosticDao.getSince(maxLookback)
        val allSignals = signalMeasurementDao.observeByDateRange(maxLookback, now + 1L).first()

        val totalRecords = allSpeed.size + allDiag.size + allEvents.size + allSessions.size + allSignals.size

        val fingerprint = buildString {
            append(settings.hashCode()).append('|')
            append(trendPeriod.name).append('|')
            append(comparisonMode.name).append('|')
            append(locationIdA.orEmpty()).append('|')
            append(locationIdB.orEmpty()).append('|')
            append(wifiSsidA.orEmpty()).append('|')
            append(wifiSsidB.orEmpty()).append('|')
            append(networkTypeLabel).append('|')
            append(allSpeed.size).append(':').append(allSpeed.firstOrNull()?.timestamp ?: 0L).append('|')
            append(allSessions.size).append(':').append(allSessions.lastOrNull()?.timestamp ?: 0L).append('|')
            append(allSignals.size).append(':').append(allSignals.lastOrNull()?.timestamp ?: 0L).append('|')
            append(allEvents.size).append(':').append(allEvents.firstOrNull()?.timestamp ?: 0L).append('|')
            append(placeMeasurements.size)
        }

        val cached = lastSnapshot
        if (!force && cached != null && fingerprint == lastFingerprint) {
            return@withContext cached
        }

        val curSpeed = allSpeed.filter { it.timestamp >= currentStart }
        val prevSpeed = allSpeed.filter { it.timestamp in prevStart until currentStart }
        val curSessions = allSessions.filter { it.timestamp >= currentStart }
        val prevSessions = allSessions.filter { it.timestamp in prevStart until currentStart }
        val curDiag = allDiag.filter { it.timestamp >= currentStart }
        val prevDiag = allDiag.filter { it.timestamp in prevStart until currentStart }
        val curEvents = allEvents.filter { it.timestamp >= currentStart }
        val prevEvents = allEvents.filter { it.timestamp in prevStart until currentStart }
        val curDns = allDns.filter { it.timestamp >= currentStart }
        val curSignals = allSignals.filter { it.timestamp >= currentStart }

        // 1. Quality Engine
        val quality = NetworkQualityEngine.evaluate(
            networkTypeLabel = networkTypeLabel,
            speedTests = curSpeed,
            diagnosticSessions = curSessions,
            diagnostics = curDiag,
            events = curEvents,
            previousSpeedTests = prevSpeed,
            previousDiagnosticSessions = prevSessions,
            previousDiagnostics = prevDiag,
            previousEvents = prevEvents,
            windowDays = settings.analysisPeriodDays,
            nowMillis = now
        )

        // 2. Trend Analyzer
        val trends = NetworkTrendAnalyzer.analyze(
            period = trendPeriod,
            speedTests = allSpeed,
            diagnosticSessions = allSessions,
            signalMeasurements = allSignals,
            events = allEvents,
            nowMillis = now
        )

        // 3. Pattern Detection + persist deduplicated insights
        val patterns = NetworkPatternDetector.detect(
            diagnosticSessions = curSessions,
            dnsDiagnostics = curDns,
            signalMeasurements = curSignals,
            events = curEvents,
            placeMeasurements = placeMeasurements,
            nowMillis = now
        )

        // 4. Anomaly Detection
        val anomalies = if (settings.anomalyDetectionEnabled) {
            NetworkAnomalyDetector.detect(
                sensitivity = settings.anomalySensitivity,
                speedTests = allSpeed,
                diagnosticSessions = allSessions,
                dnsDiagnostics = allDns,
                signalMeasurements = allSignals,
                events = allEvents
            )
        } else {
            emptyList()
        }

        // Persist newly detected insights/anomalies/recommendations (deduplicated)
        if (settings.enabled) {
            persistInsights(patterns, trends.insights, now)
            val insertedAnomalyIds = if (settings.anomalyDetectionEnabled) {
                persistAnomalies(anomalies)
            } else {
                emptyMap()
            }
            if (settings.recommendationsEnabled) {
                val recs = NetworkRecommendationEngine.generate(
                    patterns = patterns,
                    anomalies = anomalies,
                    latestSession = curSessions.lastOrNull(),
                    recentSignals = curSignals.takeLast(15).reversed(),
                    nowMillis = now
                )
                persistRecommendations(recs, insertedAnomalyIds)
            }
        }

        // 5. Prediction Engine
        val prediction = if (settings.predictionsEnabled) {
            NetworkPredictionEngine.predict(
                speedTests = allSpeed,
                diagnosticSessions = allSessions,
                events = allEvents,
                windowDays = settings.analysisPeriodDays,
                nowMillis = now
            )
        } else {
            null
        }

        // 6. Comparison Engine
        val comparison = NetworkComparisonEngine.compare(
            mode = comparisonMode,
            speedTests = allSpeed,
            diagnosticSessions = allSessions,
            signalMeasurements = allSignals,
            signalDiagnostics = allDiag,
            events = allEvents,
            placeMeasurements = placeMeasurements,
            locationIdA = locationIdA,
            locationIdB = locationIdB,
            wifiSsidA = wifiSsidA,
            wifiSsidB = wifiSsidB,
            nowMillis = now
        )

        val locOptions = placeMeasurements
            .filter { it.placeId != null }
            .distinctBy { it.placeId }
            .map { (it.placeId ?: "") to it.placeName }
        val wifiOptions = allDiag
            .mapNotNull { it.wifiSSID?.takeIf { s -> s.isNotBlank() && !s.equals("Unknown", true) } }
            .distinct()

        val result = IntelligenceComputationResult(
            qualityReport = quality,
            trendResult = trends,
            predictionReport = prediction,
            comparisonResult = comparison,
            availableLocationOptions = locOptions,
            availableWifiSsids = wifiOptions,
            totalRecords = totalRecords,
            analyzedAtMillis = now
        )
        lastFingerprint = fingerprint
        lastSnapshot = result
        result
    }

    private suspend fun persistInsights(
        patterns: List<DetectedPattern>,
        trendInsights: List<TrendSummaryInsight>,
        nowMillis: Long
    ) {
        val existingKeys = insightDao.getRecentSnapshot(200).map { it.insightKey }.toSet()
        for (p in patterns) {
            if (p.key !in existingKeys) {
                insightDao.insert(
                    NetworkInsightEntity(
                        insightKey = p.key,
                        insightType = p.patternType,
                        title = p.title,
                        description = p.description,
                        evidence = p.evidence,
                        severity = p.severity,
                        timestamp = p.timestampMillis,
                        relatedMetric = p.relatedMetric,
                        sampleCount = p.sampleCount
                    )
                )
            }
        }
        for (t in trendInsights) {
            if (t.key !in existingKeys) {
                insightDao.insert(
                    NetworkInsightEntity(
                        insightKey = t.key,
                        insightType = "TREND_${t.metric.uppercase()}",
                        title = t.title,
                        description = t.description,
                        evidence = "${t.sampleCount} historical records analyzed",
                        severity = if ((t.deltaPercent ?: 0.0) < -15.0) "MEDIUM" else "LOW",
                        timestamp = nowMillis,
                        relatedMetric = t.metric,
                        sampleCount = t.sampleCount
                    )
                )
            }
        }
    }

    private suspend fun persistAnomalies(anomalies: List<DetectedAnomaly>): Map<String, Long> {
        val existing = anomalyDao.getRecentSnapshot(200).associateBy { it.anomalyKey }
        val ids = mutableMapOf<String, Long>()
        for (a in anomalies) {
            val prev = existing[a.key]
            if (prev != null) {
                ids[a.key] = prev.id
            } else {
                val id = anomalyDao.insert(
                    NetworkAnomalyEntity(
                        anomalyKey = a.key,
                        metricType = a.metricType,
                        previousValue = a.previousValue,
                        currentValue = a.currentValue,
                        baselineValue = a.baselineValue,
                        deviation = a.deviation,
                        severity = a.severity.name,
                        timestamp = a.timestampMillis,
                        explanation = a.explanation
                    )
                )
                ids[a.key] = id
            }
        }
        return ids
    }

    private suspend fun persistRecommendations(
        recommendations: List<GeneratedRecommendation>,
        anomalyIds: Map<String, Long>
    ) {
        val existingKeys = recommendationDao.getRecentSnapshot(200).map { it.dedupKey }.toSet()
        for (r in recommendations) {
            // Respect both active and dismissed recommendations so dismissed ones do not immediately reappear
            if (r.dedupKey !in existingKeys) {
                recommendationDao.insert(
                    NetworkRecommendationEntity(
                        recommendationType = r.recommendationType,
                        dedupKey = r.dedupKey,
                        title = r.title,
                        description = r.description,
                        evidence = r.evidence,
                        timestamp = r.timestampMillis,
                        relatedAnomalyId = r.relatedAnomalyKey?.let { anomalyIds[it] }
                    )
                )
            }
        }
    }

    suspend fun dismissInsight(id: Long) = withContext(Dispatchers.IO) {
        insightDao.setDismissed(id, true)
    }

    suspend fun dismissAnomaly(id: Long) = withContext(Dispatchers.IO) {
        anomalyDao.setDismissed(id, true)
    }

    suspend fun dismissRecommendation(id: Long) = withContext(Dispatchers.IO) {
        recommendationDao.setDismissed(id, true)
    }

    suspend fun clearIntelligenceHistory() = withContext(Dispatchers.IO) {
        insightDao.deleteAll()
        anomalyDao.deleteAll()
        recommendationDao.deleteAll()
        lastFingerprint = null
        lastSnapshot = null
    }
}
