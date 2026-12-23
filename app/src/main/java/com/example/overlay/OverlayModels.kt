package com.example.overlay

import androidx.compose.runtime.Immutable

enum class OverlayPermissionStatus(val label: String) {
    GRANTED("Granted"),
    DENIED("Permission Required"),
    UNSUPPORTED("Not Supported")
}

enum class OverlayVisualState(val label: String) {
    CONNECTED("Connected"),
    DISCONNECTED("No Internet"),
    WEAK_SIGNAL("Weak Signal"),
    UNSTABLE("Unstable"),
    MONITORING_OFF("Monitoring Off")
}

data class OverlayPlacement(
    val gravity: Int,
    val x: Int,
    val y: Int,
    val maxExpandedWidthPx: Int,
    val safeTopPx: Int
)

/**
 * Single authoritative snapshot synchronized between the Android system-level
 * Dynamic Island floating overlay and HAN's in-app UI.
 */
@Immutable
data class OverlayUiSnapshot(
    val visualState: OverlayVisualState = OverlayVisualState.MONITORING_OFF,
    val connectionTypeLabel: String = "Offline",
    val isWifi: Boolean = false,
    val isMobile: Boolean = false,
    val compactStatusText: String = "Monitoring Off",
    val downloadDisplay: String = "Unavailable",
    val uploadDisplay: String = "Unavailable",
    val signalDisplay: String = "Unavailable",
    val internetLabel: String = "Unknown",
    val healthStatusLabel: String = "Monitoring Off",
    val isMonitoringActive: Boolean = false,
    val isOverlayEnabled: Boolean = false,
    val isOverlayVisible: Boolean = false,
    val isUsingNotificationFallback: Boolean = false,
    val permissionStatus: OverlayPermissionStatus = OverlayPermissionStatus.DENIED
)
