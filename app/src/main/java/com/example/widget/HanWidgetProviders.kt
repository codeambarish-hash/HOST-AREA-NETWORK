package com.example.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Shared base class for all 4 HAN native Android home screen widgets.
 *
 * Follows battery-efficient Android AppWidget guidelines:
 * - Schedules periodic refresh using WorkManager ExistingPeriodicWorkPolicy.KEEP (never one-time loop in onUpdate).
 * - Uses goAsync() to update RemoteViews immediately on placement/resize without requiring the main app open.
 */
abstract class BaseHanWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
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

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                HanWidgetUpdater.updateAllWidgets(context, measureFreshDelta = false)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onEnabled(context: Context) {
        HanWidgetUpdater.schedulePeriodicRefresh(context)
    }

    override fun onDisabled(context: Context) {
        HanWidgetUpdater.cancelPeriodicRefresh(context)
    }
}

class HanMiniWidgetProvider : BaseHanWidgetProvider()
class HanNetworkMonitorWidgetProvider : BaseHanWidgetProvider()
class HanSpeedTestWidgetProvider : BaseHanWidgetProvider()
class HanSpeedometerWidgetProvider : BaseHanWidgetProvider()
