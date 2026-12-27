package com.example.ui.components

import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.telemetry.SignalQuality
import com.example.overlay.OverlayPermissionStatus
import com.example.overlay.OverlayStateResolver
import com.example.overlay.OverlayUiSnapshot
import com.example.permissions.HanPermissionStatus

/**
 * Minimal Phase 11 control card for the Android system-level Dynamic Island floating overlay.
 *
 * Strictly hides all permission prompts, warnings, and Settings buttons as soon as
 * [OverlayPermissionStatus.GRANTED] is detected.
 */
@Composable
fun FloatingOverlayCard(
    overlayState: OverlayUiSnapshot,
    onToggleOverlay: (Boolean) -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onStopMonitoringAndHide: () -> Unit,
    modifier: Modifier = Modifier,
    onMarkOverlayPending: () -> Unit = {},
    onOverlaySettingsReturned: () -> Unit = {}
) {
    val context = LocalContext.current
    var showDisclosureDialog by remember { mutableStateOf(false) }

    val overlaySettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onOverlaySettingsReturned()
    }

    LaunchedEffect(overlayState.permissionStatus) {
        if (overlayState.permissionStatus == OverlayPermissionStatus.GRANTED) {
            showDisclosureDialog = false
        }
    }

    fun launchOverlaySettingsWithFallback() {
        onMarkOverlayPending()
        val intents = OverlayStateResolver.buildOverlaySettingsIntents(context, forActivityResult = true)
        for (intent in intents) {
            val launched = runCatching {
                overlaySettingsLauncher.launch(intent)
                true
            }.onFailure {
                Log.w("HanOverlayCard", "Unable to launch intent ${intent.action}", it)
            }.getOrDefault(false)
            if (launched) return
        }
        onOpenOverlaySettings()
    }

    fun launchAppInfoSettings() {
        onMarkOverlayPending()
        val intent = OverlayStateResolver.buildAppDetailsIntent(context, forActivityResult = true)
        val launched = runCatching {
            overlaySettingsLauncher.launch(intent)
            true
        }.onFailure {
            Log.w("HanOverlayCard", "Unable to launch App Info settings", it)
        }.getOrDefault(false)
        if (!launched) {
            onOpenOverlaySettings()
        }
    }

    val (badgeLabel, badgeQuality) = when {
        overlayState.isOverlayEnabled && overlayState.isOverlayVisible ->
            "Active" to SignalQuality.EXCELLENT
        overlayState.isOverlayEnabled && overlayState.isUsingNotificationFallback ->
            "Notification" to SignalQuality.FAIR
        overlayState.permissionStatus == OverlayPermissionStatus.DENIED ->
            "Permission Required" to SignalQuality.FAIR
        overlayState.permissionStatus == OverlayPermissionStatus.UNSUPPORTED ->
            "Unsupported" to SignalQuality.UNAVAILABLE
        else ->
            "Off" to SignalQuality.UNAVAILABLE
    }

    val overlayPermissionStatus = when (overlayState.permissionStatus) {
        OverlayPermissionStatus.GRANTED -> HanPermissionStatus.GRANTED
        OverlayPermissionStatus.DENIED -> HanPermissionStatus.NOT_GRANTED
        OverlayPermissionStatus.UNSUPPORTED -> HanPermissionStatus.UNSUPPORTED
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
                    text = "Floating Overlay",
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Display Over Apps",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (overlayState.isOverlayEnabled && overlayState.isOverlayVisible) {
                    Text(
                        text = "${overlayState.connectionTypeLabel} • ${overlayState.compactStatusText}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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

        // Hidden immediately when permission is GRANTED or UNSUPPORTED
        CompactPermissionBanner(
            status = overlayPermissionStatus,
            title = "Overlay Permission Required",
            actionLabel = "Enable",
            testTag = "overlay_permission_banner",
            buttonTestTag = "btn_open_overlay_settings",
            onAction = { showDisclosureDialog = true }
        )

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
                Text("Stop & Hide")
            }
        }
    }

    if (showDisclosureDialog && overlayState.permissionStatus == OverlayPermissionStatus.DENIED) {
        AlertDialog(
            onDismissRequest = { showDisclosureDialog = false },
            title = { Text("Overlay Permission Required") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Allow Display Over Other Apps to show the floating capsule.")
                    Text(
                        text = "If greyed out: App Info → ⋮ → Allow restricted settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDisclosureDialog = false
                        launchOverlaySettingsWithFallback()
                    },
                    modifier = Modifier.testTag("confirm_overlay_disclosure_btn")
                ) {
                    Text("Settings")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            showDisclosureDialog = false
                            launchAppInfoSettings()
                        },
                        modifier = Modifier.testTag("app_info_overlay_disclosure_btn")
                    ) {
                        Text("App Info")
                    }
                    TextButton(
                        onClick = { showDisclosureDialog = false },
                        modifier = Modifier.testTag("cancel_overlay_disclosure_btn")
                    ) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}
