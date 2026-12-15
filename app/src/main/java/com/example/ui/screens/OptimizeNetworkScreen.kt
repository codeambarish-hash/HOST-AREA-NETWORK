package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.room.HanDiagnosticsRepository
import com.example.data.telemetry.NetworkSnapshot
import com.example.ui.theme.HanMonoStyles

/**
 * Compact confirmation dialog shown when tapping Optimize on the Dashboard.
 * Optimization actions execute directly in-place without opening a separate screen
 * or displaying guided system recovery explanations.
 */
@Composable
fun OptimizeNetworkConfirmationDialog(
    snapshot: NetworkSnapshot,
    onContinue: () -> Unit,
    onDismiss: () -> Unit
) {
    val networkType = HanDiagnosticsRepository.normalizeNetworkType(snapshot.transport)
    val connectionStatus = HanDiagnosticsRepository.connectionStatusLabel(snapshot)
    val signalStrength = when {
        snapshot.wifiRssiDbm != null && networkType == HanDiagnosticsRepository.NETWORK_TYPE_WIFI ->
            "${snapshot.wifiRssiDbm} dBm"
        snapshot.primaryCellularDbm != null && networkType == HanDiagnosticsRepository.NETWORK_TYPE_MOBILE ->
            "${snapshot.primaryCellularDbm} dBm"
        snapshot.wifiRssiDbm != null -> "${snapshot.wifiRssiDbm} dBm"
        snapshot.primaryCellularDbm != null -> "${snapshot.primaryCellularDbm} dBm"
        else -> "Unavailable"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.AutoFixHigh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary
            )
        },
        title = {
            Text(
                text = "Optimize Network",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Refresh monitoring and run network recovery checks now?",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "$networkType • $connectionStatus",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Signal: $signalStrength",
                            style = HanMonoStyles.Small,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onContinue,
                modifier = Modifier.testTag("optimize_confirm_continue_button")
            ) {
                Text("Continue")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("optimize_confirm_cancel_button")
            ) {
                Text("Cancel")
            }
        }
    )
}
