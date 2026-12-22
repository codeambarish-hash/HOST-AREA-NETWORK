package com.example.alerts

import java.util.Calendar
import java.util.Locale

/**
 * Pure evaluator for Quiet Hours scheduling.
 * Handles same-day ranges (e.g., 13:00–15:00), overnight ranges (e.g., 22:00–07:00),
 * and critical-alert exceptions without ever disabling background monitoring itself.
 */
object QuietHoursEvaluator {

    fun isInQuietHours(
        rules: AlertRuleSettings,
        timestampMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!rules.quietHoursEnabled) return false
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        val currentMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return isMinuteInRange(
            currentMinute = currentMin,
            startHour = rules.quietStartHour,
            startMinute = rules.quietStartMinute,
            endHour = rules.quietEndHour,
            endMinute = rules.quietEndMinute
        )
    }

    fun isMinuteInRange(
        currentMinute: Int,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int
    ): Boolean {
        val start = startHour.coerceIn(0, 23) * 60 + startMinute.coerceIn(0, 59)
        val end = endHour.coerceIn(0, 23) * 60 + endMinute.coerceIn(0, 59)
        if (start == end) return false
        return if (start < end) {
            currentMinute in start until end
        } else {
            // Overnight window crossing midnight (e.g. 22:00 -> 07:00)
            currentMinute >= start || currentMinute < end
        }
    }

    fun shouldSuppressNotification(
        rules: AlertRuleSettings,
        severity: AlertSeverity,
        timestampMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isInQuietHours(rules, timestampMillis)) return false
        if (rules.allowCriticalDuringQuietHours && severity == AlertSeverity.CRITICAL) {
            return false
        }
        return true
    }

    fun formatTime(hour: Int, minute: Int): String =
        String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
}
