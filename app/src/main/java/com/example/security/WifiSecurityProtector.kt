package com.example.security

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.util.Log

/**
 * Handles Android-compliant Wi-Fi disconnection & protective actions (Phase 13 Section 7).
 *
 * IMPORTANT ANDROID LIMITATION:
 * Ordinary apps targeting API 29+ (Android 10+) cannot rely on WifiManager.setWifiEnabled(false).
 * HAN never calls deprecated APIs or falsely reports Wi-Fi as disconnected.
 * Instead it opens Android's supported Internet Panel / Wi-Fi Settings and verifies real OS state.
 */
object WifiSecurityProtector {

    private const val TAG = "WifiSecurityProtector"

    fun isDeviceOwnerManaged(context: Context): Boolean {
        return runCatching {
            val dpm = context.getSystemService(DevicePolicyManager::class.java)
            dpm != null && dpm.isDeviceOwnerApp(context.packageName)
        }.getOrElse {
            Log.w(TAG, "Unable to query DevicePolicyManager state", it)
            false
        }
    }

    /**
     * Checks actual OS connectivity state before ever reporting "Disconnected".
     */
    fun isWifiCurrentlyConnected(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }.getOrElse {
            Log.w(TAG, "Unable to verify Wi-Fi connection state", it)
            true
        }
    }

    /**
     * Ordered list of supported Android Settings intents for disconnecting Wi-Fi.
     */
    fun buildDisconnectSettingsIntents(forActivityResult: Boolean = false): List<Intent> {
        val list = mutableListOf<Intent>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            list.add(
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY).apply {
                    if (!forActivityResult) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
        list.add(
            Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                if (!forActivityResult) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        list.add(
            Intent(Settings.ACTION_SETTINGS).apply {
                if (!forActivityResult) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        return list
    }

    /**
     * Opens the best supported Android Internet/Wi-Fi settings surface for user-confirmed disconnect.
     * Never falsely reports success as "Disconnected".
     */
    fun openDisconnectInterface(context: Context): WifiDisconnectResult {
        val managed = isDeviceOwnerManaged(context)
        var opened = false
        for (intent in buildDisconnectSettingsIntents(forActivityResult = false)) {
            val ok = runCatching {
                context.startActivity(intent)
                true
            }.getOrElse {
                Log.w(TAG, "Failed to launch disconnect intent ${intent.action}", it)
                false
            }
            if (ok) {
                opened = true
                break
            }
        }
        val stillConnected = isWifiCurrentlyConnected(context)
        return WifiDisconnectResult(
            isDisconnectedConfirmed = !stillConnected,
            openedSystemSettings = opened,
            requiresUserAction = stillConnected,
            isManagedDirectControlAvailable = managed,
            statusLabel = when {
                !stillConnected -> "Disconnected"
                opened -> "User Action Required"
                else -> "Unable to Open Settings"
            },
            detail = when {
                !stillConnected -> "Wi-Fi disconnection confirmed by Android."
                opened && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                    "Android 10+ restricts direct Wi-Fi shutoff. Confirm disconnect in Internet settings."
                opened -> "Confirm Wi-Fi disconnect in Android Wi-Fi settings."
                else -> "Open Android Wi-Fi settings manually to disconnect."
            }
        )
    }

    /**
     * Verifies real OS Wi-Fi state after user returns from Android settings or clicks Verify.
     */
    fun verifyDisconnectState(context: Context): WifiDisconnectResult {
        val stillConnected = isWifiCurrentlyConnected(context)
        return WifiDisconnectResult(
            isDisconnectedConfirmed = !stillConnected,
            openedSystemSettings = false,
            requiresUserAction = stillConnected,
            isManagedDirectControlAvailable = isDeviceOwnerManaged(context),
            statusLabel = if (!stillConnected) "Disconnected" else "Still Connected",
            detail = if (!stillConnected) {
                "Wi-Fi disconnection confirmed by Android."
            } else {
                "Device is still connected to Wi-Fi. Disconnection requires user action."
            }
        )
    }
}
