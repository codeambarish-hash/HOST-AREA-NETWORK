package com.example.permissions

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.overlay.OverlayPermissionStatus
import com.example.overlay.OverlayStateResolver

/**
 * Three-state (+ unsupported) permission lifecycle model for HAN.
 *
 * UI rule:
 * - [GRANTED] and [UNSUPPORTED] MUST hide permission request cards, warnings, and buttons.
 * - [NOT_GRANTED] shows a compact title + single Enable action button.
 * - [PERMANENTLY_DENIED] shows a short warning title + Settings action button.
 */
enum class HanPermissionStatus(val label: String) {
    NOT_GRANTED("Not Granted"),
    GRANTED("Granted"),
    PERMANENTLY_DENIED("Permission Blocked"),
    UNSUPPORTED("Unsupported");

    val isGranted: Boolean get() = this == GRANTED
    val shouldShowPrompt: Boolean get() = this == NOT_GRANTED || this == PERMANENTLY_DENIED
}

/**
 * Authoritative snapshot of all Android permissions used across HAN.
 * Always refreshed from the real platform state on resume and after permission results.
 */
data class HanPermissionSnapshot(
    val overlay: HanPermissionStatus = HanPermissionStatus.NOT_GRANTED,
    val notifications: HanPermissionStatus = HanPermissionStatus.NOT_GRANTED,
    val location: HanPermissionStatus = HanPermissionStatus.NOT_GRANTED,
    val phoneState: HanPermissionStatus = HanPermissionStatus.NOT_GRANTED,
    val nearbyWifi: HanPermissionStatus = HanPermissionStatus.GRANTED,
    val usageAccess: HanPermissionStatus = HanPermissionStatus.NOT_GRANTED
) {
    val allGranted: Boolean
        get() = overlay != HanPermissionStatus.NOT_GRANTED &&
            overlay != HanPermissionStatus.PERMANENTLY_DENIED &&
            notifications != HanPermissionStatus.NOT_GRANTED &&
            notifications != HanPermissionStatus.PERMANENTLY_DENIED &&
            location != HanPermissionStatus.NOT_GRANTED &&
            location != HanPermissionStatus.PERMANENTLY_DENIED &&
            phoneState != HanPermissionStatus.NOT_GRANTED &&
            phoneState != HanPermissionStatus.PERMANENTLY_DENIED &&
            usageAccess != HanPermissionStatus.NOT_GRANTED &&
            usageAccess != HanPermissionStatus.PERMANENTLY_DENIED
}

object HanPermissionManager {

    const val KEY_NOTIFICATIONS = "notifications"
    const val KEY_LOCATION = "location"
    const val KEY_PHONE_STATE = "phone_state"
    const val KEY_NEARBY_WIFI = "nearby_wifi"

    fun inspect(
        context: Context,
        permanentlyDeniedKeys: Set<String> = emptySet(),
        sdkInt: Int = Build.VERSION.SDK_INT
    ): HanPermissionSnapshot {
        val overlayStatus = when (OverlayStateResolver.checkPermission(context)) {
            OverlayPermissionStatus.GRANTED -> HanPermissionStatus.GRANTED
            OverlayPermissionStatus.DENIED -> HanPermissionStatus.NOT_GRANTED
            OverlayPermissionStatus.UNSUPPORTED -> HanPermissionStatus.UNSUPPORTED
        }

        val notificationStatus = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            resolveRuntimePermission(
                granted = isGranted(context, Manifest.permission.POST_NOTIFICATIONS),
                permanentlyDenied = KEY_NOTIFICATIONS in permanentlyDeniedKeys
            )
        } else {
            HanPermissionStatus.GRANTED
        }

        val hasLocation = isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
            isGranted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        val locationStatus = resolveRuntimePermission(
            granted = hasLocation,
            permanentlyDenied = KEY_LOCATION in permanentlyDeniedKeys
        )

        val phoneStateStatus = resolveRuntimePermission(
            granted = isGranted(context, Manifest.permission.READ_PHONE_STATE),
            permanentlyDenied = KEY_PHONE_STATE in permanentlyDeniedKeys
        )

        val nearbyWifiStatus = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            resolveRuntimePermission(
                granted = isGranted(context, Manifest.permission.NEARBY_WIFI_DEVICES),
                permanentlyDenied = KEY_NEARBY_WIFI in permanentlyDeniedKeys
            )
        } else {
            HanPermissionStatus.GRANTED
        }

        val usageAccessStatus = if (hasUsageAccessPermission(context)) {
            HanPermissionStatus.GRANTED
        } else {
            HanPermissionStatus.NOT_GRANTED
        }

        return HanPermissionSnapshot(
            overlay = overlayStatus,
            notifications = notificationStatus,
            location = locationStatus,
            phoneState = phoneStateStatus,
            nearbyWifi = nearbyWifiStatus,
            usageAccess = usageAccessStatus
        )
    }

    internal fun resolveRuntimePermission(
        granted: Boolean,
        permanentlyDenied: Boolean
    ): HanPermissionStatus = when {
        granted -> HanPermissionStatus.GRANTED
        permanentlyDenied -> HanPermissionStatus.PERMANENTLY_DENIED
        else -> HanPermissionStatus.NOT_GRANTED
    }

    fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasUsageAccessPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        return try {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    fun openAppDetailsSettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openOverlaySettings(context: Context): Boolean =
        OverlayStateResolver.openOverlayPermissionSettings(context)

    fun openUsageAccessSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            openAppDetailsSettings(context)
        }
    }
}
