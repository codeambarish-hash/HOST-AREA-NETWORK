package com.example.widget

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object HanWidgetNotificationHelper {
    const val CHANNEL_SPEED_TEST = "han_widget_speed_test"
    const val CHANNEL_STATUS = "han_widget_status"
    const val NOTIFICATION_ID_SPEED_TEST = 4201
    const val NOTIFICATION_ID_STATUS = 4202

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val speedChannel = NotificationChannel(
            CHANNEL_SPEED_TEST,
            "HAN Speed Test",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows progress while a speed test started from a home screen widget is running."
            setShowBadge(false)
        }
        val statusChannel = NotificationChannel(
            CHANNEL_STATUS,
            "HAN Network Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Concise connectivity and speed test result notifications from HAN widgets."
            setShowBadge(false)
        }
        nm.createNotificationChannel(speedChannel)
        nm.createNotificationChannel(statusChannel)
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

    fun buildOngoingSpeedTestNotification(context: Context, statusText: String): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(HanWidgetIntents.EXTRA_NAV_DESTINATION, HanWidgetIntents.DEST_HISTORY)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            9010,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_SPEED_TEST)
            .setSmallIcon(R.drawable.ic_han_widget_logo)
            .setContentTitle("HAN Speed Test")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    @SuppressLint("MissingPermission")
    fun showShortFeedback(
        context: Context,
        message: String,
        showToast: Boolean = false
    ) {
        if (showToast) {
            Handler(Looper.getMainLooper()).post {
                runCatching {
                    Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(HanWidgetIntents.EXTRA_NAV_DESTINATION, HanWidgetIntents.DEST_HISTORY)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            9011,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_han_widget_logo)
            .setContentTitle("HAN")
            .setContentText(message)
            .setAutoCancel(true)
            .setTimeoutAfter(4000L)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_STATUS, notification)
        }
    }

    /**
     * Emits a concise connectivity state change alert only when the condition genuinely changed
     * (never duplicates the same notification repeatedly).
     */
    fun notifyIfConditionChanged(context: Context, status: WidgetStatusInfo, isOnline: Boolean) {
        val prefs = HanWidgetPreferences(context)
        val previousKey = prefs.lastNotifiedConditionKey
        val wasOffline = prefs.wasOffline

        val isOfflineNow = !isOnline || status.tone == WidgetStatusTone.OFFLINE
        if (previousKey == status.key) {
            return
        }

        prefs.lastNotifiedConditionKey = status.key
        prefs.wasOffline = isOfflineNow

        // Avoid notifying on the very first passive check when online
        if (previousKey == null && isOnline && status.tone == WidgetStatusTone.ONLINE) {
            return
        }

        val message = when {
            wasOffline && isOnline && status.tone == WidgetStatusTone.ONLINE -> "Connection restored"
            status.tone == WidgetStatusTone.OFFLINE -> status.label
            status.tone == WidgetStatusTone.WEAK && status.key != "testing" -> status.label
            else -> null
        }

        if (message != null) {
            showShortFeedback(context, message, showToast = false)
        }
    }
}
