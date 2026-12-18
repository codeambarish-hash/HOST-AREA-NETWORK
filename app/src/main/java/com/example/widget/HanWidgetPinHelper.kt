package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build

enum class HanWidgetKind(
    val id: String,
    val title: String,
    val sizeLabel: String,
    val description: String,
    val providerClass: Class<out AppWidgetProvider>
) {
    MINI(
        id = "mini",
        title = "HAN Mini",
        sizeLabel = "3×1 Compact",
        description = "Status dot, live DL/UL rate, signal dBm, and network type.",
        providerClass = HanMiniWidgetProvider::class.java
    ),
    MONITOR(
        id = "monitor",
        title = "HAN Network Monitor",
        sizeLabel = "4×2 Medium",
        description = "Live traffic, Wi-Fi & cellular signal, ping, and quick refresh.",
        providerClass = HanNetworkMonitorWidgetProvider::class.java
    ),
    SPEED_TEST(
        id = "speed_test",
        title = "HAN Speed Test",
        sizeLabel = "4×2 Medium",
        description = "Last speed test averages with one-tap 8s DL + 8s UL test.",
        providerClass = HanSpeedTestWidgetProvider::class.java
    ),
    SPEEDOMETER(
        id = "speedometer",
        title = "HAN Speedometer",
        sizeLabel = "3×3 Gauge",
        description = "Digital bike-style dial tracking live measured download traffic.",
        providerClass = HanSpeedometerWidgetProvider::class.java
    )
}

enum class PinRequestResult {
    REQUESTED,
    UNSUPPORTED_LAUNCHER,
    FAILED
}

object HanWidgetPinHelper {
    const val ACTION_WIDGET_PINNED = "com.example.han.widget.ACTION_WIDGET_PINNED"

    fun isPinSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
        }.getOrDefault(false)
    }

    fun installedCount(context: Context, kind: HanWidgetKind): Int {
        return runCatching {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, kind.providerClass)).size
        }.getOrDefault(0)
    }

    fun installedCountsMap(context: Context): Map<HanWidgetKind, Int> {
        return HanWidgetKind.entries.associateWith { installedCount(context, it) }
    }

    /**
     * Triggers Android's native AppWidgetManager.requestPinAppWidget dialog so the user can
     * place the selected HAN widget directly on their launcher home screen without leaving the app.
     */
    fun requestPin(context: Context, kind: HanWidgetKind): PinRequestResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return PinRequestResult.UNSUPPORTED_LAUNCHER
        }
        val manager = AppWidgetManager.getInstance(context)
        val supported = runCatching { manager.isRequestPinAppWidgetSupported }.getOrDefault(false)
        if (!supported) {
            return PinRequestResult.UNSUPPORTED_LAUNCHER
        }
        val provider = ComponentName(context, kind.providerClass)
        val callbackIntent = Intent(context, HanWidgetSystemReceiver::class.java).apply {
            action = ACTION_WIDGET_PINNED
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val successCallback = PendingIntent.getBroadcast(
            context,
            8100 + kind.ordinal,
            callbackIntent,
            flags
        )
        return runCatching {
            val accepted = manager.requestPinAppWidget(provider, null, successCallback)
            if (accepted) PinRequestResult.REQUESTED else PinRequestResult.UNSUPPORTED_LAUNCHER
        }.getOrDefault(PinRequestResult.FAILED)
    }
}
