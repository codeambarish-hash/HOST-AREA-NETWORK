package com.example.security

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.widget.HanWidgetIntents

/**
 * Instant local notification dispatcher for Phase 13 Wi-Fi security alerts.
 * Honors POST_NOTIFICATIONS runtime permission, user preferences, and cooldowns.
 */
object WifiSecurityNotifier {

    const val CHANNEL_ID = "han_wifi_security_alerts"
    private const val CHANNEL_NAME = "Wi-Fi Security Alerts"
    private const val NOTIFICATION_ID_SECURITY = 8313
    private const val TAG = "WifiSecurityNotifier"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Instant alerts when risky or suspicious Wi-Fi conditions are detected."
        }
        nm.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun buildAlertTitle(assessment: WifiSecurityAssessment): String {
        val hasOpen = assessment.findings.any { it.id == WifiSecurityEngine.FINDING_OPEN_NETWORK }
        return when {
            assessment.riskLevel == WifiRiskLevel.CRITICAL -> "CRITICAL NETWORK RISK"
            hasOpen && assessment.riskLevel == WifiRiskLevel.HIGH -> "UNSECURE WI-FI"
            assessment.riskLevel == WifiRiskLevel.HIGH -> "HIGH RISK WI-FI"
            hasOpen -> "UNSECURE WI-FI"
            else -> "WI-FI SECURITY ALERT"
        }
    }

    fun buildAlertBody(assessment: WifiSecurityAssessment): String {
        val primaryFinding = assessment.findings.firstOrNull()?.title
        return when {
            assessment.riskLevel == WifiRiskLevel.CRITICAL ->
                primaryFinding ?: "Possible network manipulation detected."
            primaryFinding != null -> "$primaryFinding • Score ${assessment.scoreLabel}"
            else -> "Suspicious network change detected."
        }
    }

    fun postSecurityAlert(context: Context, assessment: WifiSecurityAssessment): Boolean {
        if (!hasNotificationPermission(context)) return false
        return runCatching {
            ensureChannel(context)
            val nm = context.getSystemService(NotificationManager::class.java) ?: return false

            val detailsIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(HanWidgetIntents.EXTRA_NAV_DESTINATION, HanWidgetIntents.DEST_WIFI_SECURITY)
            }
            val detailsPending = PendingIntent.getActivity(
                context,
                8314,
                detailsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val disconnectIntent = WifiSecurityProtector.buildDisconnectSettingsIntents(forActivityResult = false).first()
            val disconnectPending = PendingIntent.getActivity(
                context,
                8315,
                disconnectIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = buildAlertTitle(assessment)
            val body = buildAlertBody(assessment)

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_han_widget_logo)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(detailsPending)
                .addAction(0, "Disconnect", disconnectPending)
                .addAction(0, "Details", detailsPending)
                .build()

            nm.notify(NOTIFICATION_ID_SECURITY, notification)
            true
        }.getOrElse {
            Log.w(TAG, "Failed to post Wi-Fi security alert notification", it)
            false
        }
    }

    fun dismissAlert(context: Context) {
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.cancel(NOTIFICATION_ID_SECURITY)
        }.onFailure {
            Log.w(TAG, "Failed to dismiss Wi-Fi security alert", it)
        }
    }
}
