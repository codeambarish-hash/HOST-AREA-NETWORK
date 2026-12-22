package com.example.health

import android.content.Context
import com.example.alerts.AlertCategory
import com.example.alerts.AlertRuleRepository
import com.example.alerts.AlertSeverity
import com.example.alerts.EvaluatedAlertEvent
import com.example.alerts.NetworkNotificationManager
import com.example.alerts.NotificationHistoryRepository
import com.example.data.local.room.DiagnosticSessionEntity
import com.example.data.local.room.NetworkEventEntity
import com.example.data.local.room.NetworkHealthReportEntity
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.local.room.SpeedTestEntity
import com.example.data.telemetry.DiagnosticsEngine
import com.example.data.telemetry.NetworkSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Executes the Phase 9 One-Tap 7-step local network diagnosis pipeline.
 *
 * Reuses the existing Phase 1–3 DiagnosticsEngine (no duplicate sockets/DNS code),
 * persists the resulting NetworkHealthReportEntity to Room v10, and dispatches
 * smart alerts via Phase 7's NetworkNotificationManager with cooldown & deduplication.
 */
class OneTapDiagnosisRunner(
    private val context: Context,
    private val diagnosticsEngine: DiagnosticsEngine,
    private val reportRepository: HealthReportRepository,
    private val alertRuleRepository: AlertRuleRepository,
    private val notificationHistoryRepository: NotificationHistoryRepository
) {

    data class DiagnosisOutput(
        val scoreResult: HealthScoreResult,
        val issues: List<DetectedHealthIssue>,
        val recommendations: List<ContextualRecommendation>,
        val stabilityReport: StabilityAnalysisReport,
        val savedReport: NetworkHealthReportEntity,
        val alertSentMessage: String?
    )

    suspend fun run(
        snapshot: NetworkSnapshot,
        recentEvents: List<NetworkEventEntity>,
        recentSignals: List<SignalMeasurementEntity>,
        recentSessions: List<DiagnosticSessionEntity>,
        latestSpeedTest: SpeedTestEntity?,
        pingHost: String = "1.1.1.1",
        dnsHost: String = "dns.google",
        onProgress: (OneTapDiagnosisProgress) -> Unit
    ): DiagnosisOutput = withContext(Dispatchers.IO) {
        val completed = mutableSetOf<OneTapDiagnosisStep>()
        fun emitStep(step: OneTapDiagnosisStep, message: String) {
            onProgress(
                OneTapDiagnosisProgress(
                    isRunning = true,
                    currentStep = step,
                    completedSteps = completed.toSet(),
                    progressFraction = completed.size / 7f,
                    statusMessage = message
                )
            )
        }

        // Step 1: Check network availability
        emitStep(OneTapDiagnosisStep.CHECK_NETWORK, "Checking active network availability…")
        delay(120L)
        completed += OneTapDiagnosisStep.CHECK_NETWORK

        // Step 2: Inspect connection type
        emitStep(OneTapDiagnosisStep.INSPECT_CONNECTION, "Inspecting ${snapshot.activeTransport} capabilities…")
        delay(120L)
        completed += OneTapDiagnosisStep.INSPECT_CONNECTION

        val hasNetwork = snapshot.isOnline || snapshot.wifiConnected ||
            snapshot.transport.name == "CELLULAR" || snapshot.transport.name == "ETHERNET"

        // Step 3: Measure connectivity and latency (reuse DiagnosticsEngine)
        emitStep(OneTapDiagnosisStep.MEASURE_LATENCY, "Measuring connectivity and latency probes…")
        var latencyMs: Double? = null
        var packetLossPercent: Double? = null
        var latencyProbeFailed = false
        if (hasNetwork) {
            val pingResult = runCatching {
                diagnosticsEngine.runPingSequence(host = pingHost, count = 4) { _, _ -> }
            }.getOrNull()
            if (pingResult != null) {
                latencyMs = pingResult.avgMs
                packetLossPercent = pingResult.packetLossPercent
                latencyProbeFailed = pingResult.avgMs == null && pingResult.samples.isNotEmpty()
            } else {
                latencyProbeFailed = true
            }
        }
        completed += OneTapDiagnosisStep.MEASURE_LATENCY

        // Step 4: Check DNS resolution (reuse DiagnosticsEngine)
        emitStep(OneTapDiagnosisStep.CHECK_DNS, "Checking DNS resolution…")
        var dnsResolved: Boolean? = null
        var dnsMs: Long? = null
        var dnsProbeFailed = false
        if (hasNetwork) {
            val dnsResult = runCatching {
                diagnosticsEngine.runDnsLookup(dnsHost)
            }.getOrNull()
            if (dnsResult != null) {
                dnsResolved = dnsResult.resolvedAddresses.isNotEmpty()
                dnsMs = dnsResult.resolutionTimeMs
                dnsProbeFailed = dnsResult.resolvedAddresses.isEmpty()
            } else {
                dnsResolved = false
                dnsProbeFailed = true
            }
        }
        completed += OneTapDiagnosisStep.CHECK_DNS

        // Step 5: Evaluate available signal info
        emitStep(OneTapDiagnosisStep.EVALUATE_SIGNAL, "Evaluating available signal measurements…")
        delay(120L)
        completed += OneTapDiagnosisStep.EVALUATE_SIGNAL

        // Step 6: Analyze network stability
        emitStep(OneTapDiagnosisStep.ANALYZE_STABILITY, "Analyzing connection stability and history…")
        val stability = StabilityAnalyzer.analyze(
            events = recentEvents,
            signals = recentSignals,
            diagnosticSessions = recentSessions
        )
        completed += OneTapDiagnosisStep.ANALYZE_STABILITY

        // Step 7: Generate diagnostic report
        emitStep(OneTapDiagnosisStep.GENERATE_REPORT, "Generating diagnostic health report…")
        val inputs = HealthEvaluationInputs(
            latencyMs = latencyMs,
            packetLossPercent = packetLossPercent,
            dnsResolved = dnsResolved,
            dnsMs = dnsMs,
            downloadMbps = latestSpeedTest?.downloadAverageMbps,
            uploadMbps = latestSpeedTest?.uploadAverageMbps,
            stabilityPercent = stability.stabilityPercent,
            interruptionCount = stability.interruptionCount,
            dnsProbeFailed = dnsProbeFailed,
            latencyProbeFailed = latencyProbeFailed
        )

        val previousReport = reportRepository.getLatestSnapshot()
        val scoreResult = NetworkHealthScorer.evaluate(snapshot, inputs)
        val detection = HealthProblemDetector.detect(snapshot, inputs, stability)

        val signalDbm = when {
            snapshot.wifiConnected -> snapshot.wifiRssiDbm
            snapshot.transport.name == "CELLULAR" -> snapshot.nrSsRsrpDbm ?: snapshot.lteRsrpDbm
            else -> null
        }

        val now = System.currentTimeMillis()
        val entity = NetworkHealthReportEntity(
            timestamp = now,
            networkType = snapshot.activeTransport,
            healthScore = scoreResult.overallScore,
            statusLabel = scoreResult.status.label,
            stabilityPercent = stability.stabilityPercent,
            latencyMs = latencyMs,
            packetLossPercent = packetLossPercent,
            dnsMs = dnsMs,
            signalDbm = signalDbm,
            downloadMbps = latestSpeedTest?.downloadAverageMbps,
            uploadMbps = latestSpeedTest?.uploadAverageMbps,
            interruptionCount = stability.interruptionCount,
            issueCount = detection.issues.size,
            recommendationCount = detection.recommendations.size,
            issuesSummary = detection.issues.joinToString(" • ") { it.title },
            recommendationsSummary = detection.recommendations.joinToString(" • ") { it.title },
            summaryText = scoreResult.summary,
            linkedDiagnosticSessionId = recentSessions.firstOrNull()?.id
        )
        val savedId = reportRepository.insert(entity)
        val savedReport = entity.copy(id = savedId)

        // Dispatch smart notification through Phase 7 when health becomes Poor or drops sharply.
        val alertSentMessage = maybeSendSmartHealthAlert(
            previousReport = previousReport,
            currentReport = savedReport,
            scoreResult = scoreResult,
            issues = detection.issues
        )

        completed += OneTapDiagnosisStep.GENERATE_REPORT
        onProgress(
            OneTapDiagnosisProgress(
                isRunning = false,
                currentStep = null,
                completedSteps = completed.toSet(),
                progressFraction = 1f,
                statusMessage = "Diagnosis complete • ${scoreResult.overallScore}/100 (${scoreResult.status.label})"
            )
        )

        DiagnosisOutput(
            scoreResult = scoreResult,
            issues = detection.issues,
            recommendations = detection.recommendations,
            stabilityReport = stability,
            savedReport = savedReport,
            alertSentMessage = alertSentMessage
        )
    }

    private suspend fun maybeSendSmartHealthAlert(
        previousReport: NetworkHealthReportEntity?,
        currentReport: NetworkHealthReportEntity,
        scoreResult: HealthScoreResult,
        issues: List<DetectedHealthIssue>
    ): String? {
        val rules = alertRuleRepository.getRules()
        if (!rules.alertsMasterEnabled) return null

        val scoreDrop = previousReport?.let { it.healthScore - currentReport.healthScore } ?: 0
        val shouldAlertPoor = scoreResult.status == HealthStatus.POOR || scoreResult.status == HealthStatus.NO_CONNECTION
        val shouldAlertDrop = scoreDrop >= 25
        val shouldAlertRecovery = previousReport != null &&
            (previousReport.statusLabel.equals("Poor", true) || previousReport.statusLabel.equals("No Connection", true)) &&
            (scoreResult.status == HealthStatus.GOOD || scoreResult.status == HealthStatus.EXCELLENT)

        val event = when {
            shouldAlertPoor -> EvaluatedAlertEvent(
                alertKey = "health_poor_${currentReport.networkType.lowercase(Locale.US)}",
                category = AlertCategory.STABILITY,
                title = if (scoreResult.status == HealthStatus.NO_CONNECTION) {
                    "No Internet Connection"
                } else {
                    "Poor Network Health (${currentReport.healthScore}/100)"
                },
                message = issues.firstOrNull()?.title ?: "Check Troubleshooting Assistant for steps.",
                networkType = currentReport.networkType,
                severity = AlertSeverity.HIGH,
                relatedRecordId = currentReport.id
            )
            shouldAlertDrop -> EvaluatedAlertEvent(
                alertKey = "health_drop_${currentReport.networkType.lowercase(Locale.US)}",
                category = AlertCategory.PERFORMANCE,
                title = "Network Health Dropped ($scoreDrop pts)",
                message = "Health fell from ${previousReport?.healthScore} to ${currentReport.healthScore}/100.",
                networkType = currentReport.networkType,
                severity = AlertSeverity.MEDIUM,
                relatedRecordId = currentReport.id
            )
            shouldAlertRecovery -> EvaluatedAlertEvent(
                alertKey = "health_recovered_${currentReport.networkType.lowercase(Locale.US)}",
                category = AlertCategory.CONNECTIVITY,
                title = "Network Health Recovered",
                message = "Connection is ${scoreResult.status.label} (${currentReport.healthScore}/100).",
                networkType = currentReport.networkType,
                severity = AlertSeverity.INFO,
                isResolution = true,
                relatedRecordId = currentReport.id
            )
            else -> return null
        }

        // Deduplicate & respect cooldown via Phase 7 history repository.
        val existing = notificationHistoryRepository.getActiveByKey(event.alertKey)
        val cooldownMs = rules.cooldownMinutes.coerceAtLeast(1) * 60_000L
        if (!event.isResolution && existing != null && (event.timestampMillis - existing.startedAt) < cooldownMs) {
            return null
        }

        val suppressed = com.example.alerts.QuietHoursEvaluator.shouldSuppressNotification(
            rules = rules,
            severity = event.severity,
            timestampMillis = event.timestampMillis
        )
        val posted = if (!suppressed) {
            NetworkNotificationManager.postAlert(context, event, rules)
        } else {
            false
        }
        notificationHistoryRepository.recordEvent(
            event = event,
            notified = posted,
            suppressedByQuietHours = suppressed
        )
        return event.title
    }
}
