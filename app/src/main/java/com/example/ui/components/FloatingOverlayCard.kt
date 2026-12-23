package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.telemetry.SignalQuality
import com.example.overlay.OverlayPermissionStatus
import com.example.overlay.OverlayUiSnapshot

/**
 * Phase 11 control card for the Android system-level Dynamic Island floating overlay.
 *
 * Presents clear disclosure BEFORE opening Android's "Display over other apps" settings,
 * surfaces live synchronized status (Active Over Apps / Notification Fallback / Permission
 * Required / Off), and provides an explicit Stop Monitoring & Hide action.
 */
@Composable
fun FloatingOverlayCard(
    overlayState: OverlayUiSnapshot,
    onToggleOverlay: (Boolean) -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onStopMonitoringAndHide: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDisclosureDialog by remember { mutableStateOf(false) }

    val (badgeLabel, badgeQuality) = when {
        overlayState.isOverlayEnabled && overlayState.isOverlayVisible ->
            "Active Over Apps" to SignalQuality.EXCELLENT
        overlayState.isOverlayEnabled && overlayState.isUsingNotificationFallback ->
            "Notification Fallback" to SignalQuality.FAIR
        overlayState.permissionStatus == OverlayPermissionStatus.DENIED ->
            "Permission Required" to SignalQuality.FAIR
        overlayState.permissionStatus == OverlayPermissionStatus.UNSUPPORTED ->
            "Not Supported" to SignalQuality.UNAVAILABLE
        else ->
            "Off" to SignalQuality.UNAVAILABLE
    }

    HanCard(modifier = modifier.testTag("settings_floating_overlay_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Filled.Layers,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Floating Dynamic Island Overlay",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            StatusPillBadge(
                label = badgeLabel,
                quality = badgeQuality,
                showIcon = false,
                modifier = Modifier.testTag("floating_overlay_status_badge")
            )
        }

        Text(
            text = "Displays a compact, pure-black floating capsule near your front camera or notch while using other apps. Shares HAN's single live monitoring engine — no duplicate services.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Show floating overlay over other apps",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = when {
                        overlayState.isOverlayEnabled && overlayState.isOverlayVisible ->
                            "${overlayState.connectionTypeLabel} • ${overlayState.compactStatusText}"
                        overlayState.isOverlayEnabled && overlayState.isUsingNotificationFallback ->
                            "Grant overlay access to show the floating capsule; ongoing notification is active."
                        else ->
                            "Android system overlay (TYPE_APPLICATION_OVERLAY)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = overlayState.isOverlayEnabled,
                onCheckedChange = { enable ->
                    if (enable && overlayState.permissionStatus != OverlayPermissionStatus.GRANTED) {
                        showDisclosureDialog = true
                    } else {
                        onToggleOverlay(enable)
                    }
                },
                modifier = Modifier.testTag("toggle_floating_overlay")
            )
        }

        if (overlayState.permissionStatus == OverlayPermissionStatus.DENIED) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.NotificationsActive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Without \"Display over other apps\" access, the floating capsule cannot appear outside HAN. Monitoring remains available via the ongoing notification fallback.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = { showDisclosureDialog = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_open_overlay_settings")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open Overlay Settings")
            }
        }

        if (overlayState.isOverlayEnabled || overlayState.isOverlayVisible) {
            OutlinedButton(
                onClick = onStopMonitoringAndHide,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_stop_overlay_monitoring")
            ) {
                Icon(
                    imageVector = Icons.Filled.StopCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Stop Monitoring & Hide")
            }
        }

        Text(
            text = "Compatibility: Adapts to punch-hole cameras, center cutouts, and notches via DisplayCutout insets and recalculates on rotation. Appearance and persistence depend on Android version and manufacturer overlay/battery restrictions. Web: Not Supported (Android-only system feature).",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (showDisclosureDialog) {
        AlertDialog(
            onDismissRequest = { showDisclosureDialog = false },
            title = { Text("Allow Floating Network Overlay?") },
            text = {
                Text(
                    "HAN requests Android's \"Display over other apps\" permission solely to show the compact, pure-black network status capsule near your front camera or notch while you use other apps.\n\nYou can hide it or stop monitoring anytime from HAN, the expanded capsule, or the ongoing notification. If you decline, HAN continues monitoring via the notification fallback."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDisclosureDialog = false
                        onToggleOverlay(true)
                        onOpenOverlaySettings()
                    },
                    modifier = Modifier.testTag("confirm_overlay_disclosure_btn")
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDisclosureDialog = false },
                    modifier = Modifier.testTag("cancel_overlay_disclosure_btn")
                ) {
                    Text("Use Notification Only")
                }
            }
        )
    }
}
