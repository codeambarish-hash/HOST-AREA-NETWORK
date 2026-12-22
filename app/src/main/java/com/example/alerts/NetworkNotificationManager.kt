package com.example.alerts

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.widget.HanWidgetIntents
import com.example.widget.HanWidgetNotificationHelper

/**
 * Centralized Phase 7 Android notification manager.
 *
 * Manages separate user-configurable channels, lock-screen visibility, grouping,
 * badges, quiet-hours suppression, and concise actionable notifications.
 */
object NetworkNotificationManager {

    private const val SUMMARY_NOTIFICATION_ID = 4500

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val critical = NotificationChannel(
            NetworkNotificationChannels.CRITICAL_CONNECTIVITY,
            "Critical Connectivity Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts when internet is disconnected or restored."
            setShowBadge(true)
        }

        val signal = NotificationChannel(
            NetworkNotificationChannels.SIGNAL_QUALITY,
            "Wi-Fi & Cellular Signal Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts for weak Wi-Fi, weak mobile reception, or lost cellular signal."
            setShowBadge(true)
        }

        val perf = NotificationChannel(
            NetworkNotificationChannels.PERFORMANCE,
            "Performance & Stability Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts for repeated drops, high latency, high jitter, DNS failures, and slow speeds."
            setShowBadge(true)
        }

        nm.createNotificationChannels(listOf(critical, signal, perf))
    }

    /**
     * Posts a short notification respecting permission, quiet hours, sound/vibration,
     * and lock-screen visibility preferences. Returns true if posted.
     */
    @SuppressLint("MissingPermission")
    fun postAlert(
        context: Context,
        event: EvaluatedAlertEvent,
        rules: AlertRuleSettings
    ): Boolean {
        if (!rules.alertsMasterEnabled) return false
        if (QuietHoursEvaluator.shouldSuppressNotification(rules, event.severity, event.timestampMillis)) {
            return false
        }
        if (!HanWidgetNotificationHelper.hasNotificationPermission(context)) return false
        ensureChannels(context)

        val openAlertsIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(HanWidgetIntents.EXTRA_NAV_DESTINATION, HanWidgetIntents.DEST_ALERTS)
        }
        val openPending = PendingIntent.getActivity(
            context,
            45000 + (event.alertKey.hashCode() and 0x0FFF),
            openAlertsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val visibility = if (rules.lockScreenPublic) {
            NotificationCompat.VISIBILITY_PUBLIC
        } else {
            NotificationCompat.VISIBILITY_PRIVATE
        }

        val priority = when (event.severity) {
            AlertSeverity.CRITICAL -> NotificationCompat.PRIORITY_HIGH
            AlertSeverity.HIGH -> NotificationCompat.PRIORITY_DEFAULT
            AlertSeverity.MEDIUM -> NotificationCompat.PRIORITY_DEFAULT
            AlertSeverity.LOW, AlertSeverity.INFO -> NotificationCompat.PRIORITY_LOW
        }

        var defaults = 0
        if (rules.soundEnabled && !event.isResolution) defaults = defaults or NotificationCompat.DEFAULT_SOUND
        if (rules.vibrationEnabled && !event.isResolution) defaults = defaults or NotificationCompat.DEFAULT_VIBRATE

        val notificationId = 4510 + (event.alertKey.hashCode() and 0x00FF)
        val builder = NotificationCompat.Builder(context, event.category.channelId)
            .setSmallIcon(R.drawable.ic_han_widget_logo)
            .setContentTitle(event.title)
            .setContentText(event.message)
            .setAutoCancel(true)
            .setPriority(priority)
            .setVisibility(visibility)
            .setGroup(NetworkNotificationChannels.GROUP_KEY_ALERTS)
            .setContentIntent(openPending)
            .setCategory(
                if (event.severity == AlertSeverity.CRITICAL) NotificationCompat.CATEGORY_ERROR
                else NotificationCompat.CATEGORY_STATUS
            )
            .setDefaults(defaults)

        if (!rules.soundEnabled || event.isResolution) {
            builder.setSilent(true)
        }

        // Action button to open HAN directly
        builder.addAction(0, "View", openPending)

        val summary = NotificationCompat.Builder(context, event.category.channelId)
            .setSmallIcon(R.drawable.ic_han_widget_logo)
            .setContentTitle("HAN Alerts")
            .setContentText("Recent network alerts")
            .setGroup(NetworkNotificationChannels.GROUP_KEY_ALERTS)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .setSilent(true)
            .setContentIntent(openPending)
            .build()

        return runCatching {
            val nm = NotificationManagerCompat.from(context)
            nm.notify(notificationId, builder.build())
            nm.notify(SUMMARY_NOTIFICATION_ID, summary)
            true
        }.getOrDefault(false)
    }
}
