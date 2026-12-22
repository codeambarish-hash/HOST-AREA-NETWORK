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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.alerts.AlertCategory
import com.example.alerts.AlertSeverity
import com.example.alerts.AlertStatus
import com.example.data.local.room.NetworkAlertEntity
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AlertSeverityPill(severity: AlertSeverity, modifier: Modifier = Modifier) {
    val semantic = HanThemeExtras.semanticColors
    val (bg, fg) = when (severity) {
        AlertSeverity.CRITICAL -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        AlertSeverity.HIGH -> semantic.warning.copy(alpha = 0.16f) to semantic.warning
        AlertSeverity.MEDIUM -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        AlertSeverity.LOW, AlertSeverity.INFO -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = severity.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun AlertStatusPill(status: AlertStatus, modifier: Modifier = Modifier) {
    val semantic = HanThemeExtras.semanticColors
    val (bg, fg) = when (status) {
        AlertStatus.ACTIVE -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        AlertStatus.RESOLVED -> semantic.success.copy(alpha = 0.14f) to semantic.success
        AlertStatus.SUPPRESSED -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun NetworkAlertCard(
    alert: NetworkAlertEntity,
    onResolve: ((Long) -> Unit)? = null,
    onDelete: ((Long) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val category = AlertCategory.fromKey(alert.category)
    val severity = AlertSeverity.fromKey(alert.severity)
    val status = AlertStatus.fromKey(alert.status)
    val timeText = formatAlertTimestamp(alert.startedAt)
    val resolvedText = alert.resolvedAt?.let { formatAlertTimestamp(it) }

    val tint: Color = when (status) {
        AlertStatus.ACTIVE -> if (severity == AlertSeverity.CRITICAL) MaterialTheme.colorScheme.error else HanThemeExtras.semanticColors.warning
        AlertStatus.RESOLVED -> HanThemeExtras.semanticColors.success
        AlertStatus.SUPPRESSED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val icon = when (status) {
        AlertStatus.ACTIVE -> Icons.Filled.Warning
        AlertStatus.RESOLVED -> Icons.Filled.CheckCircle
        AlertStatus.SUPPRESSED -> Icons.Filled.NotificationsOff
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("alert_item_${alert.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = status.label,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = alert.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${category.label} • ${alert.networkType}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AlertSeverityPill(severity = severity)
            }

            Text(
                text = alert.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (resolvedText != null) "Started $timeText • Resolved $resolvedText" else "Started $timeText",
                        style = HanMonoStyles.Small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        AlertStatusPill(status = status)
                        if (alert.notified) {
                            Text(
                                text = "Notified",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (status == AlertStatus.ACTIVE && onResolve != null) {
                        OutlinedButton(
                            onClick = { onResolve(alert.id) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("alert_resolve_${alert.id}")
                        ) {
                            Text("Resolve", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (onDelete != null) {
                        IconButton(
                            onClick = { onDelete(alert.id) },
                            modifier = Modifier.testTag("alert_delete_${alert.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Delete alert",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyAlertsCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    HanCard(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = HanThemeExtras.semanticColors.success,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatAlertTimestamp(millis: Long): String {
    return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(millis))
}
