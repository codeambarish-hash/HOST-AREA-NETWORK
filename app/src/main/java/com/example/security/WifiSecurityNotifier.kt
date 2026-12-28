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
 * Context-aware local notification dispatcher for Phase 13 / 13.1 Wi-Fi security alerts.
 *
 * Rules:
 * - Trusted Home Wi-Fi: never sends unnecessary public-network warnings; only genuine security issues.
 * - Public Open Wi-Fi: "PUBLIC WI-FI" / "Unsecured network detected. Review before connecting."
 * - Public Password-Protected Wi-Fi: "PUBLIC WI-FI" / "Shared network detected. Security assessment available."
 * - Unknown Wi-Fi: "UNKNOWN WI-FI" / "Review network trust."
 */
object WifiSecurityNotifier {

    const val CHANNEL_ID = "han_wifi_security_alerts"
    private const val CHANNEL_NAME = "Wi-Fi Security Alerts"
    private const val NOTIFICATION_ID_SECURITY = 8313
    private const val TAG = "WifiSecurityNotifier"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Context-aware alerts for public or suspicious Wi-Fi conditions."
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

    /**
     * Determines whether an alert should be emitted under Phase 13.1 context rules.
     */
    fun shouldEmitContextualAlert(
        assessment: WifiSecurityAssessment,
        riskThreshold: Int
    ): Boolean {
        if (!assessment.isConnectedToWifi) return false
        return when (assessment.networkType) {
            WifiNetworkType.TRUSTED_PERSONAL -> {
                // Only notify for genuine detected security issues above threshold (or critical)
                assessment.hasGenuineSecurityIssue &&
                    ((assessment.riskScore ?: 0) >= riskThreshold || assessment.riskLevel.isHighOrCritical)
            }
            WifiNetworkType.PUBLIC -> true
            WifiNetworkType.UNKNOWN -> {
                assessment.isOpenNetwork ||
                    assessment.hasGenuineSecurityIssue ||
                    (assessment.classificationNeedsReview && !assessment.isUserClassified)
            }
        }
    }

    fun buildAlertTitle(assessment: WifiSecurityAssessment): String = when {
        assessment.riskLevel == WifiRiskLevel.CRITICAL -> "CRITICAL NETWORK RISK"
        assessment.networkType == WifiNetworkType.TRUSTED_PERSONAL -> {
            if (assessment.riskLevel == WifiRiskLevel.HIGH) "HIGH RISK WI-FI" else "WI-FI SECURITY ALERT"
        }
        assessment.connectionCategory == WifiConnectionCategory.PUBLIC_OPEN -> "PUBLIC WI-FI"
        assessment.connectionCategory == WifiConnectionCategory.PUBLIC_PROTECTED -> "PUBLIC WI-FI"
        assessment.networkType == WifiNetworkType.PUBLIC -> "PUBLIC WI-FI"
        assessment.networkType == WifiNetworkType.UNKNOWN && assessment.isOpenNetwork -> "UNSECURE WI-FI"
        assessment.networkType == WifiNetworkType.UNKNOWN -> "UNKNOWN WI-FI"
        else -> "WI-FI SECURITY ALERT"
    }

    fun buildAlertBody(assessment: WifiSecurityAssessment): String = when {
        assessment.riskLevel == WifiRiskLevel.CRITICAL ->
            assessment.findings.firstOrNull()?.title ?: "Possible network manipulation detected."
        assessment.networkType == WifiNetworkType.TRUSTED_PERSONAL ->
            assessment.findings.firstOrNull()?.title ?: "Security change detected on trusted network."
        assessment.connectionCategory == WifiConnectionCategory.PUBLIC_OPEN ->
            "Unsecured network detected. Review before connecting."
        assessment.connectionCategory == WifiConnectionCategory.PUBLIC_PROTECTED ->
            "Shared network detected. Security assessment available."
        assessment.networkType == WifiNetworkType.PUBLIC ->
            "Shared network detected. Security assessment available."
        assessment.networkType == WifiNetworkType.UNKNOWN && assessment.isOpenNetwork ->
            "Open network detected. Review network trust."
        assessment.networkType == WifiNetworkType.UNKNOWN ->
            "Review network trust."
        else -> assessment.findings.firstOrNull()?.title ?: "Security review available."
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

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_han_widget_logo)
                .setContentTitle(buildAlertTitle(assessment))
                .setContentText(buildAlertBody(assessment))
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
