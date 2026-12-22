package com.example.production

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager

/**
 * Phase 10 adaptive battery-aware monitoring policy.
 *
 * Reads real Android PowerManager and BatteryManager state (no wake locks)
 * and computes recommended monitoring intervals without sacrificing essential alerts.
 */
object BatteryPolicyManager {

    fun inspect(context: Context, adaptiveEnabled: Boolean = true): BatteryStatusSnapshot {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isPowerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)

        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else null

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        return computePolicy(
            batteryPercent = percent,
            isCharging = isCharging,
            isPowerSaveMode = isPowerSave,
            adaptiveEnabled = adaptiveEnabled
        )
    }

    /**
     * Pure policy calculator (unit-testable without hardware).
     */
    fun computePolicy(
        batteryPercent: Int?,
        isCharging: Boolean,
        isPowerSaveMode: Boolean,
        adaptiveEnabled: Boolean
    ): BatteryStatusSnapshot {
        if (!adaptiveEnabled) {
            return BatteryStatusSnapshot(
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                isPowerSaveMode = isPowerSaveMode,
                modeLabel = "Fixed (Adaptive Off)",
                recommendedForegroundSec = 2,
                recommendedBackgroundSec = 30,
                recommendedWorkIntervalMin = 15,
                explanation = "Adaptive throttling is turned off; your configured intervals remain unchanged."
            )
        }

        return when {
            isPowerSaveMode -> BatteryStatusSnapshot(
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                isPowerSaveMode = true,
                modeLabel = "Battery Saver Active",
                recommendedForegroundSec = 5,
                recommendedBackgroundSec = 120,
                recommendedWorkIntervalMin = 60,
                explanation = "Android Battery Saver is on. Stretching intervals conserves power while keeping essential disconnect alerts."
            )
            !isCharging && batteryPercent != null && batteryPercent <= 15 -> BatteryStatusSnapshot(
                batteryPercent = batteryPercent,
                isCharging = false,
                isPowerSaveMode = false,
                modeLabel = "Critical Low Battery",
                recommendedForegroundSec = 6,
                recommendedBackgroundSec = 180,
                recommendedWorkIntervalMin = 60,
                explanation = "Battery is at $batteryPercent%. Avoid active speed tests and extend passive intervals."
            )
            !isCharging && batteryPercent != null && batteryPercent <= 30 -> BatteryStatusSnapshot(
                batteryPercent = batteryPercent,
                isCharging = false,
                isPowerSaveMode = false,
                modeLabel = "Low Battery Eco",
                recommendedForegroundSec = 4,
                recommendedBackgroundSec = 60,
                recommendedWorkIntervalMin = 30,
                explanation = "Battery is at $batteryPercent%. Slightly longer sampling intervals help extend runtime."
            )
            isCharging -> BatteryStatusSnapshot(
                batteryPercent = batteryPercent,
                isCharging = true,
                isPowerSaveMode = false,
                modeLabel = "Charging",
                recommendedForegroundSec = 1,
                recommendedBackgroundSec = 15,
                recommendedWorkIntervalMin = 15,
                explanation = "Device is charging. Full real-time cadence is safe without draining battery."
            )
            else -> BatteryStatusSnapshot(
                batteryPercent = batteryPercent,
                isCharging = false,
                isPowerSaveMode = false,
                modeLabel = "Balanced",
                recommendedForegroundSec = 2,
                recommendedBackgroundSec = 30,
                recommendedWorkIntervalMin = 15,
                explanation = "Normal battery level. Balanced cadence keeps monitoring responsive and efficient."
            )
        }
    }
}
