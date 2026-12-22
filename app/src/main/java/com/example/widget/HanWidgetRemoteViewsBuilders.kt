package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.example.R

private fun statusDotRes(tone: WidgetStatusTone): Int = when (tone) {
    WidgetStatusTone.ONLINE -> R.drawable.widget_dot_online
    WidgetStatusTone.WEAK -> R.drawable.widget_dot_weak
    WidgetStatusTone.OFFLINE -> R.drawable.widget_dot_offline
    WidgetStatusTone.TESTING -> R.drawable.widget_dot_testing
}

private fun statusColor(context: Context, tone: WidgetStatusTone): Int = ContextCompat.getColor(
    context,
    when (tone) {
        WidgetStatusTone.ONLINE -> R.color.han_widget_green
        WidgetStatusTone.WEAK -> R.color.han_widget_amber
        WidgetStatusTone.OFFLINE -> R.color.han_widget_red
        WidgetStatusTone.TESTING -> R.color.han_widget_cyan
    }
)

fun buildMiniRemoteViews(context: Context, state: HanWidgetState): RemoteViews {
    val widgetPrefs = com.example.alerts.AlertRuleRepository(context).getWidgetPrefs()
    val views = RemoteViews(context.packageName, R.layout.widget_han_mini)
    views.setTextViewText(R.id.mini_network_type, state.networkTypeLabel)
    views.setImageViewResource(R.id.mini_status_dot, statusDotRes(state.status.tone))
    views.setTextViewText(R.id.mini_status_text, state.status.label)
    views.setTextColor(R.id.mini_status_text, statusColor(context, state.status.tone))

    views.setTextViewText(
        R.id.mini_download_rate,
        WidgetStatusFormatter.formatTrafficRate(state.liveDownloadMbps, state.isTrafficSupported, compact = true)
    )
    views.setTextViewText(
        R.id.mini_upload_rate,
        WidgetStatusFormatter.formatTrafficRate(state.liveUploadMbps, state.isTrafficSupported, compact = true)
    )
    views.setTextViewText(
        R.id.mini_signal_text,
        if (widgetPrefs.showSignalOnCompact) "Signal: ${state.primarySignalText}" else state.networkName
    )
    views.setTextViewText(
        R.id.mini_updated_time,
        if (widgetPrefs.showTimestampOnCompact) {
            WidgetStatusFormatter.formatTimestampWithSeconds(state.lastUpdatedMillis)
        } else {
            ""
        }
    )

    views.setOnClickPendingIntent(
        R.id.widget_mini_root,
        HanWidgetIntents.openScreenPendingIntent(context, HanWidgetIntents.DEST_DASHBOARD, 6101)
    )
    return views
}

fun buildNetworkMonitorRemoteViews(context: Context, state: HanWidgetState): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_han_network_monitor)
    views.setTextViewText(R.id.monitor_network_name, "${state.networkTypeLabel} • ${state.networkName}")
    views.setImageViewResource(R.id.monitor_status_dot, statusDotRes(state.status.tone))
    views.setTextViewText(R.id.monitor_status_text, state.status.label)
    views.setTextColor(R.id.monitor_status_text, statusColor(context, state.status.tone))

    views.setTextViewText(
        R.id.monitor_dl_rate,
        WidgetStatusFormatter.formatTrafficRate(state.liveDownloadMbps, state.isTrafficSupported, compact = false)
    )
    views.setTextViewText(
        R.id.monitor_ul_rate,
        WidgetStatusFormatter.formatTrafficRate(state.liveUploadMbps, state.isTrafficSupported, compact = false)
    )
    views.setTextViewText(R.id.monitor_ping, WidgetStatusFormatter.formatPing(state.recentPingMs))

    val wifiText = state.wifiSignalDbm?.let { "Wi-Fi: $it dBm" } ?: "Wi-Fi: --"
    val cellText = state.cellularSignalLabel?.let { "Cell: $it" } ?: "Cell: --"
    views.setTextViewText(R.id.monitor_wifi_signal, wifiText)
    views.setTextViewText(R.id.monitor_cell_signal, cellText)
    val widgetPrefs = com.example.alerts.AlertRuleRepository(context).getWidgetPrefs()
    val updatedLabel = WidgetStatusFormatter.formatTimestampWithSeconds(state.lastUpdatedMillis)
    views.setTextViewText(
        R.id.monitor_updated_time,
        if (widgetPrefs.showTrafficSourceLabel) "Device traffic • $updatedLabel" else "Updated $updatedLabel"
    )

    views.setOnClickPendingIntent(
        R.id.widget_monitor_root,
        HanWidgetIntents.openScreenPendingIntent(context, HanWidgetIntents.DEST_DASHBOARD, 6201)
    )
    views.setOnClickPendingIntent(
        R.id.monitor_refresh_btn,
        HanWidgetIntents.refreshWidgetsPendingIntent(context, 7201)
    )
    views.setOnClickPendingIntent(
        R.id.monitor_wifi_btn,
        HanWidgetIntents.openScreenPendingIntent(context, HanWidgetIntents.DEST_WIFI, 6202)
    )
    views.setOnClickPendingIntent(
        R.id.monitor_history_btn,
        HanWidgetIntents.openScreenPendingIntent(context, HanWidgetIntents.DEST_HISTORY, 6203)
    )
    return views
}

fun buildSpeedTestRemoteViews(context: Context, state: HanWidgetState): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_han_speed_test)
    views.setTextViewText(R.id.speed_connection_type, state.networkTypeLabel)
    views.setImageViewResource(R.id.speed_status_dot, statusDotRes(state.status.tone))
    val badgeText = when {
        state.isSpeedTestRunning -> "Testing…"
        state.speedTestStatusMessage != null -> state.speedTestStatusMessage
        else -> state.status.label
    }
    views.setTextViewText(R.id.speed_status_badge, badgeText)
    views.setTextColor(
        R.id.speed_status_badge,
        statusColor(
            context,
            if (state.isSpeedTestRunning) WidgetStatusTone.TESTING else state.status.tone
        )
    )

    // Strictly display final averages from Room; never show intermediate speeds during testing
    views.setTextViewText(
        R.id.speed_last_download,
        if (state.isSpeedTestRunning) "—" else WidgetStatusFormatter.formatSpeedTestValue(state.lastTestDownloadMbps)
    )
    views.setTextViewText(
        R.id.speed_last_upload,
        if (state.isSpeedTestRunning) "—" else WidgetStatusFormatter.formatSpeedTestValue(state.lastTestUploadMbps)
    )

    val testTimeLabel = state.lastTestTimestampMillis?.let {
        "Last test: ${WidgetStatusFormatter.formatTimestamp(it)}"
    } ?: "Last test: Never"
    views.setTextViewText(R.id.speed_last_timestamp, testTimeLabel)

    val feedbackLine = when {
        state.isSpeedTestRunning -> "Running 8s DL + 8s UL…"
        state.lastTestPingMs != null -> "Ping ${WidgetStatusFormatter.formatPing(state.lastTestPingMs)} • Avg speed"
        else -> "8s DL + 8s UL average"
    }
    views.setTextViewText(R.id.speed_feedback_text, feedbackLine)
    views.setTextViewText(
        R.id.speed_start_btn_text,
        if (state.isSpeedTestRunning) "Testing…" else "Start Test"
    )

    views.setOnClickPendingIntent(
        R.id.widget_speed_root,
        HanWidgetIntents.openScreenPendingIntent(context, HanWidgetIntents.DEST_DASHBOARD, 6301)
    )
    views.setOnClickPendingIntent(
        R.id.speed_history_btn,
        HanWidgetIntents.openScreenPendingIntent(context, HanWidgetIntents.DEST_HISTORY, 6302)
    )
    views.setOnClickPendingIntent(
        R.id.speed_start_btn,
        HanWidgetIntents.startSpeedTestPendingIntent(context, 7301)
    )
    return views
}

fun buildSpeedometerRemoteViews(
    context: Context,
    state: HanWidgetState,
    options: Bundle?,
    isDarkTheme: Boolean
): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_han_speedometer)

    val netSignal = buildString {
        append(state.networkTypeLabel)
        if (state.primarySignalText != "--") {
            append(" • ")
            append(state.primarySignalText)
        }
    }
    views.setTextViewText(R.id.speedo_net_signal, netSignal)
    views.setImageViewResource(R.id.speedo_status_dot, statusDotRes(state.status.tone))
    views.setTextViewText(R.id.speedo_status_text, state.status.label)
    views.setTextColor(R.id.speedo_status_text, statusColor(context, state.status.tone))

    // Adapt gauge bitmap resolution safely to widget bounds (capped to avoid RemoteViews memory limit)
    val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 200) ?: 200
    val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180) ?: 180
    val density = context.resources.displayMetrics.density.coerceIn(1f, 3f)
    val targetW = (minWidthDp * density * 0.9f).toInt().coerceIn(260, 560)
    val targetH = ((minHeightDp - 80).coerceAtLeast(100) * density * 0.9f).toInt().coerceIn(180, 380)

    val dialMaxMbps = SpeedometerScale.resolveMaxMbps(
        currentMbps = state.liveDownloadMbps,
        historicalObservedMbps = state.observedMaxMbps
    )
    val gaugeBitmap = SpeedometerGaugeRenderer.render(
        speedMbps = state.liveDownloadMbps,
        maxScaleMbps = dialMaxMbps,
        isSupported = state.isTrafficSupported,
        statusTone = state.status.tone,
        isDarkTheme = isDarkTheme,
        widthPx = targetW,
        heightPx = targetH
    )
    views.setImageViewBitmap(R.id.speedo_gauge_image, gaugeBitmap)

    val widgetPrefs = com.example.alerts.AlertRuleRepository(context).getWidgetPrefs()
    val dlText = WidgetStatusFormatter.formatTrafficRate(state.liveDownloadMbps, state.isTrafficSupported, compact = true)
    val ulText = WidgetStatusFormatter.formatTrafficRate(state.liveUploadMbps, state.isTrafficSupported, compact = true)
    views.setTextViewText(
        R.id.speedo_dl_ul_text,
        if (widgetPrefs.showUploadOnSpeedometer) "↓ $dlText   ↑ $ulText" else "↓ $dlText"
    )
    val timeLabel = WidgetStatusFormatter.formatTimestampWithSeconds(state.lastUpdatedMillis)
    views.setTextViewText(
        R.id.speedo_updated_time,
        if (widgetPrefs.showTrafficSourceLabel) "Device traffic • $timeLabel" else timeLabel
    )

    val lastTestSummary = if (state.lastTestDownloadMbps != null || state.lastTestUploadMbps != null) {
        val d = WidgetStatusFormatter.formatMbpsNumber(state.lastTestDownloadMbps)
        val u = WidgetStatusFormatter.formatMbpsNumber(state.lastTestUploadMbps)
        "Speed test: ↓$d ↑$u Mbps"
    } else {
        "Speed test: --"
    }
    views.setTextViewText(R.id.speedo_last_test, lastTestSummary)
    views.setTextViewText(
        R.id.speedo_test_btn_text,
        if (state.isSpeedTestRunning) "Testing…" else "Speed Test"
    )

    views.setOnClickPendingIntent(
        R.id.widget_speedo_root,
        HanWidgetIntents.openScreenPendingIntent(context, HanWidgetIntents.DEST_DASHBOARD, 6401)
    )
    views.setOnClickPendingIntent(
        R.id.speedo_gauge_image,
        HanWidgetIntents.openScreenPendingIntent(context, HanWidgetIntents.DEST_DASHBOARD, 6402)
    )
    views.setOnClickPendingIntent(
        R.id.speedo_refresh_btn,
        HanWidgetIntents.refreshWidgetsPendingIntent(context, 7401)
    )
    views.setOnClickPendingIntent(
        R.id.speedo_test_btn,
        HanWidgetIntents.startSpeedTestPendingIntent(context, 7402)
    )
    return views
}
