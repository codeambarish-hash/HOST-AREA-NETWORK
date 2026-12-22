package com.example.optimization

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Safe launcher for documented public Android system settings intents only.
 *
 * Security & policy guarantees:
 * - Never attempts to toggle Airplane Mode, Wi-Fi, mobile data, or Private DNS programmatically.
 * - Never uses root commands or hidden APIs.
 * - Always resolves intents and provides safe fallback chains.
 * - Never claims a setting was changed when only a settings page was opened.
 */
object SafeNetworkActionManager {

    fun launch(context: Context, action: SafeActionType): SafeActionLaunchResult {
        val candidates = buildCandidateIntents(context, action)
        val pm = context.packageManager

        for ((index, candidate) in candidates.withIndex()) {
            val (intent, label) = candidate
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = runCatching { intent.resolveActivity(pm) != null }.getOrDefault(false)
            if (resolved) {
                val started = runCatching { context.startActivity(intent) }.isSuccess
                if (started) {
                    return if (index == 0) {
                        SafeActionLaunchResult(
                            outcome = SafeActionLaunchOutcome.OPENED_SETTINGS,
                            actionType = action,
                            message = "Opened $label. Make any change manually, then return to HAN to verify.",
                            openedIntentLabel = label
                        )
                    } else {
                        SafeActionLaunchResult(
                            outcome = SafeActionLaunchOutcome.FALLBACK_OPENED,
                            actionType = action,
                            message = "Opened $label (direct screen unavailable on this device). Make any change manually, then return.",
                            openedIntentLabel = label
                        )
                    }
                }
            }
        }

        return SafeActionLaunchResult(
            outcome = SafeActionLaunchOutcome.UNAVAILABLE,
            actionType = action,
            message = "Action unavailable on this device. Please open Android Settings manually."
        )
    }

    private fun buildCandidateIntents(
        context: Context,
        action: SafeActionType
    ): List<Pair<Intent, String>> {
        val appDetailsIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
        return when (action) {
            SafeActionType.OPEN_WIFI_SETTINGS -> listOf(
                Intent(Settings.ACTION_WIFI_SETTINGS) to "Wi-Fi Settings",
                Intent(Settings.ACTION_WIRELESS_SETTINGS) to "Network Settings",
                Intent(Settings.ACTION_SETTINGS) to "Android Settings"
            )
            SafeActionType.OPEN_INTERNET_SETTINGS -> buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) to "Internet Connectivity Panel")
                }
                add(Intent(Settings.ACTION_WIFI_SETTINGS) to "Wi-Fi Settings")
                add(Intent(Settings.ACTION_WIRELESS_SETTINGS) to "Network Settings")
                add(Intent(Settings.ACTION_SETTINGS) to "Android Settings")
            }
            SafeActionType.OPEN_NETWORK_SETTINGS -> listOf(
                Intent(Settings.ACTION_WIRELESS_SETTINGS) to "Network & Wireless Settings",
                Intent(Settings.ACTION_WIFI_SETTINGS) to "Wi-Fi Settings",
                Intent(Settings.ACTION_SETTINGS) to "Android Settings"
            )
            SafeActionType.OPEN_PRIVATE_DNS_SETTINGS -> listOf(
                // Android does not guarantee a universal public Private DNS intent across OEMs
                Intent(Settings.ACTION_WIRELESS_SETTINGS) to "Network Settings (Private DNS)",
                Intent(Settings.ACTION_SETTINGS) to "Android Settings"
            )
            SafeActionType.OPEN_LOCATION_SETTINGS -> listOf(
                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS) to "Location Settings",
                Intent(Settings.ACTION_SETTINGS) to "Android Settings"
            )
            SafeActionType.OPEN_NOTIFICATION_SETTINGS -> listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                } to "App Notification Settings",
                appDetailsIntent to "App Info"
            )
            SafeActionType.OPEN_BATTERY_SETTINGS -> listOf(
                appDetailsIntent to "App Info & Battery Settings",
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) to "Battery Optimization Settings",
                Intent(Settings.ACTION_SETTINGS) to "Android Settings"
            )
        }
    }
}
