package com.example.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles manual widget refresh clicks, pre-API-26 speed test triggers, device reboot recovery
 * (ACTION_BOOT_COMPLETED), and package updates so widgets stay alive without opening HAN.
 */
class HanWidgetSystemReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            HanWidgetIntents.ACTION_REFRESH_WIDGETS -> {
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        HanWidgetUpdater.updateAllWidgets(context, measureFreshDelta = true)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            HanWidgetIntents.ACTION_START_SPEED_TEST -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val launched = runCatching {
                        val svc = Intent(context, HanSpeedTestWidgetService::class.java)
                        context.startForegroundService(svc)
                        true
                    }.getOrDefault(false)
                    if (!launched) {
                        HanWidgetUpdater.enqueueSpeedTestWorkerFallback(context)
                    }
                } else {
                    HanWidgetUpdater.enqueueSpeedTestWorkerFallback(context)
                }
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                com.example.alerts.BackgroundMonitoringManager.restoreAfterBootIfEnabled(context)
                if (HanWidgetUpdater.hasAnyWidgets(context)) {
                    HanWidgetUpdater.schedulePeriodicRefresh(context)
                    HanWidgetUpdater.enqueueOneTimeRefresh(context, measureFreshDelta = false)
                }
            }
            HanWidgetPinHelper.ACTION_WIDGET_PINNED -> {
                HanWidgetUpdater.schedulePeriodicRefresh(context)
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        HanWidgetUpdater.updateAllWidgets(context, measureFreshDelta = false)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
