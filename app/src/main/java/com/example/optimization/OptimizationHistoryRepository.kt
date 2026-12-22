package com.example.optimization

import com.example.data.local.room.OptimizationActionDao
import com.example.data.local.room.OptimizationActionEntity
import com.example.data.local.room.OptimizationComparisonDao
import com.example.data.local.room.OptimizationComparisonEntity
import com.example.data.local.room.OptimizationSessionDao
import com.example.data.local.room.OptimizationSessionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * IO-backed local repository for Phase 6 optimization sessions, step actions, and comparisons.
 * Reuses DiagnosticSessionEntity references rather than duplicating diagnostic payloads.
 */
class OptimizationHistoryRepository(
    private val sessionDao: OptimizationSessionDao,
    private val actionDao: OptimizationActionDao,
    private val comparisonDao: OptimizationComparisonDao
) {
    fun observeSessions(limit: Int = 100): Flow<List<OptimizationSessionEntity>> =
        sessionDao.observeRecent(limit)

    fun observeComparisons(limit: Int = 100): Flow<List<OptimizationComparisonEntity>> =
        comparisonDao.observeRecent(limit)

    fun observeActionsForSession(sessionId: Long): Flow<List<OptimizationActionEntity>> =
        actionDao.observeBySession(sessionId)

    suspend fun getLatestActiveSession(): OptimizationSessionEntity? = withContext(Dispatchers.IO) {
        sessionDao.getLatestActive()
    }

    suspend fun startSession(
        problem: DetectedNetworkProblem,
        recommendationId: String?,
        workflowType: TroubleshootingWorkflowType,
        baseline: OptimizationMeasurementBaseline?
    ): Long = withContext(Dispatchers.IO) {
        sessionDao.insert(
            OptimizationSessionEntity(
                problemKey = problem.problemKey,
                problemType = problem.type.storageKey,
                problemTitle = problem.title,
                recommendationId = recommendationId,
                workflowType = workflowType.storageKey,
                currentStepIndex = 0,
                status = "IN_PROGRESS",
                startedAt = System.currentTimeMillis(),
                userConfirmed = true,
                baselineNetworkType = baseline?.networkType,
                baselineSnapshotSummary = baseline?.let { OptimizationBaselineCollector.summarizeBaseline(it) }
            )
        )
    }

    suspend fun recordStepAction(
        sessionId: Long,
        stepIndex: Int,
        actionType: String,
        actionDescription: String,
        isUserAction: Boolean,
        status: String,
        failureReason: String? = null
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        actionDao.insert(
            OptimizationActionEntity(
                sessionId = sessionId,
                stepIndex = stepIndex,
                actionType = actionType,
                actionDescription = actionDescription,
                isUserAction = isUserAction,
                actionStatus = status,
                startedAt = now,
                completedAt = now,
                failureReason = failureReason
            )
        )
    }

    suspend fun updateProgress(
        sessionId: Long,
        nextStepIndex: Int,
        baseline: OptimizationMeasurementBaseline? = null
    ) = withContext(Dispatchers.IO) {
        val existing = sessionDao.getById(sessionId) ?: return@withContext
        sessionDao.update(
            existing.copy(
                currentStepIndex = nextStepIndex,
                baselineNetworkType = baseline?.networkType ?: existing.baselineNetworkType,
                baselineSnapshotSummary = baseline?.let { OptimizationBaselineCollector.summarizeBaseline(it) }
                    ?: existing.baselineSnapshotSummary
            )
        )
    }

    suspend fun completeSession(
        sessionId: Long,
        comparison: OptimizationComparisonResult
    ) = withContext(Dispatchers.IO) {
        val existing = sessionDao.getById(sessionId) ?: return@withContext
        val now = System.currentTimeMillis()
        comparisonDao.insert(
            OptimizationComparisonEntity(
                sessionId = sessionId,
                baselineDiagnosticId = comparison.baseline.diagnosticSessionId,
                afterDiagnosticId = comparison.after.diagnosticSessionId,
                baselineNetworkType = comparison.baselineNetworkType,
                afterNetworkType = comparison.afterNetworkType,
                networkChanged = comparison.networkChanged,
                baselineRssi = comparison.baseline.wifiRssiDbm,
                afterRssi = comparison.after.wifiRssiDbm,
                baselineCellularDbm = comparison.baseline.cellularDbm,
                afterCellularDbm = comparison.after.cellularDbm,
                baselineDownloadMbps = comparison.baseline.downloadMbps,
                afterDownloadMbps = comparison.after.downloadMbps,
                baselineUploadMbps = comparison.baseline.uploadMbps,
                afterUploadMbps = comparison.after.uploadMbps,
                baselineLatencyMs = comparison.baseline.latencyMs,
                afterLatencyMs = comparison.after.latencyMs,
                baselineJitterMs = comparison.baseline.jitterMs,
                afterJitterMs = comparison.after.jitterMs,
                baselineProbeFailureRate = comparison.baseline.probeFailureRate,
                afterProbeFailureRate = comparison.after.probeFailureRate,
                baselineDnsMs = comparison.baseline.dnsResponseMs,
                afterDnsMs = comparison.after.dnsResponseMs,
                comparisonResult = comparison.outcome.storageKey,
                summaryText = comparison.summary,
                createdAt = now
            )
        )
        sessionDao.update(
            existing.copy(
                status = "COMPLETED",
                completedAt = now,
                resultClassification = comparison.outcome.storageKey,
                afterNetworkType = comparison.afterNetworkType,
                afterSnapshotSummary = OptimizationBaselineCollector.summarizeBaseline(comparison.after)
            )
        )
    }

    suspend fun cancelSession(sessionId: Long, reason: String = "Cancelled by user") =
        withContext(Dispatchers.IO) {
            val existing = sessionDao.getById(sessionId) ?: return@withContext
            sessionDao.update(
                existing.copy(
                    status = "CANCELLED",
                    completedAt = System.currentTimeMillis(),
                    failureReason = reason
                )
            )
        }

    suspend fun deleteSession(sessionId: Long) = withContext(Dispatchers.IO) {
        actionDao.deleteBySession(sessionId)
        comparisonDao.deleteBySession(sessionId)
        sessionDao.deleteById(sessionId)
    }

    suspend fun clearAllHistory() = withContext(Dispatchers.IO) {
        actionDao.deleteAll()
        comparisonDao.deleteAll()
        sessionDao.deleteAll()
    }
}
