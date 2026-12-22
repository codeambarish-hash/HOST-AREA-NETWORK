package com.example.alerts

import com.example.data.local.room.NetworkAlertDao
import com.example.data.local.room.NetworkAlertEntity
import kotlinx.coroutines.flow.Flow

/**
 * Room-backed repository for Phase 7 alert and notification history.
 * Deduplicates ongoing alerts and cleanly tracks active -> resolved lifecycles.
 */
class NotificationHistoryRepository(
    private val alertDao: NetworkAlertDao
) {
    fun observeRecent(limit: Int = 200): Flow<List<NetworkAlertEntity>> =
        alertDao.observeRecent(limit)

    fun observeActive(): Flow<List<NetworkAlertEntity>> =
        alertDao.observeActive()

    suspend fun getActiveByKey(alertKey: String): NetworkAlertEntity? =
        alertDao.getActiveByKey(alertKey)

    suspend fun recordEvent(
        event: EvaluatedAlertEvent,
        notified: Boolean,
        suppressedByQuietHours: Boolean
    ): Long? {
        if (event.isResolution) {
            alertDao.resolveActiveByKey(event.alertKey, event.timestampMillis)
            // Also record informative connectivity recovery events so users can see the timeline
            if (event.alertKey == "internet_lost" || event.alertKey == "wifi_connected") {
                return alertDao.insert(
                    NetworkAlertEntity(
                        alertKey = "${event.alertKey}_resolved",
                        category = event.category.storageKey,
                        title = event.title,
                        description = event.message,
                        networkType = event.networkType,
                        severity = AlertSeverity.INFO.storageKey,
                        status = AlertStatus.RESOLVED.storageKey,
                        startedAt = event.timestampMillis,
                        resolvedAt = event.timestampMillis,
                        relatedRecordId = event.relatedRecordId,
                        notified = notified
                    )
                )
            }
            return null
        }

        // Prevent duplicate active rows for the same ongoing alertKey
        val existingActive = alertDao.getActiveByKey(event.alertKey)
        if (existingActive != null) {
            return existingActive.id
        }

        val status = if (suppressedByQuietHours) {
            AlertStatus.SUPPRESSED.storageKey
        } else {
            AlertStatus.ACTIVE.storageKey
        }
        return alertDao.insert(
            NetworkAlertEntity(
                alertKey = event.alertKey,
                category = event.category.storageKey,
                title = event.title,
                description = event.message,
                networkType = event.networkType,
                severity = event.severity.storageKey,
                status = status,
                startedAt = event.timestampMillis,
                resolvedAt = null,
                relatedRecordId = event.relatedRecordId,
                notified = notified
            )
        )
    }

    suspend fun resolveAlertById(id: Long, nowMillis: Long = System.currentTimeMillis()) {
        alertDao.resolveById(id, nowMillis)
    }

    suspend fun deleteAlert(id: Long) {
        alertDao.deleteById(id)
    }

    suspend fun clearAll() {
        alertDao.deleteAll()
    }
}
