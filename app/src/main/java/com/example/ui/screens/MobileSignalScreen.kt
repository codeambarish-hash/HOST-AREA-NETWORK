package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.PermPhoneMsg
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.telemetry.CellularRadioState
import com.example.data.telemetry.LiveMeasurementPoint
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalFluctuationSeries
import com.example.data.telemetry.rssiToProgress
import com.example.ui.components.FeedbackType
import com.example.ui.components.HanCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.KeyValueMetricRow
import com.example.ui.components.MetricStatusChip
import com.example.ui.components.SignalFluctuation10MinChart
import com.example.ui.components.SignalProgressBar
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatTimestamp
import com.example.ui.components.qualityForegroundColor
import com.example.ui.theme.HanMonoStyles
import kotlinx.coroutines.delay

@Composable
fun MobileSignalScreen(
    snapshot: NetworkSnapshot,
    signalHistory10Min: List<LiveMeasurementPoint>,
    showUnavailableMetrics: Boolean,
    onRefresh: () -> Unit,
    onSaveSnapshot: () -> Unit,
    onShowFeedback: (String, FeedbackType) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val mobileQuality = snapshot.cellularQuality
    val unavailable = stringResource(R.string.unavailable_on_device)
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000L)
            nowMillis = System.currentTimeMillis()
        }
    }
    val effectiveNowMillis = maxOf(
        nowMillis,
        signalHistory10Min.lastOrNull()?.timestampMillis ?: nowMillis
    )

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.any { it }
        if (granted) {
            onShowFeedback("Signal refreshed", FeedbackType.SUCCESS)
            onRefresh()
        } else {
            onShowFeedback("Permission required", FeedbackType.WARNING)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                HanCard(modifier = Modifier.testTag("mobile_signal_hero_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Cellular Radio",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                MetricStatusChip(status = snapshot.cellularStatus)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = snapshot.cellularCarrier
                                    ?: snapshot.cellularType
                                    ?: snapshot.cellularState.label,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        StatusPillBadge(
                            label = snapshot.cellularState.label,
                            quality = mobileQuality
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = snapshot.primaryCellularDbm?.let { "$it dBm" } ?: "Unavailable",
                                style = HanMonoStyles.Display,
                                color = qualityForegroundColor(mobileQuality)
                            )
                            Text(
                                text = snapshot.primaryCellularMetricLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("mobile_refresh_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Refresh")
                        }
                    }

                    SignalProgressBar(
                        progress = rssiToProgress(snapshot.primaryCellularDbm, -120, -60),
                        color = qualityForegroundColor(mobileQuality)
                    )
                    Text(
                        text = snapshot.cellularState.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Source: ${snapshot.cellularSource.label} • Updated ${formatTimestamp(snapshot.timestampMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedButton(
                        onClick = onSaveSnapshot,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("mobile_save_snapshot_button")
                    ) {
                        Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Cellular Snapshot")
                    }
                }
            }

            if (!snapshot.hasPhoneStatePermission || snapshot.cellularState == CellularRadioState.PERMISSION_DENIED) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PermPhoneMsg,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = "Inspect Cellular Network & Cell Metrics",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Text(
                                text = "Android requires Phone State (and Location for registered CellInfo) to inspect LTE RSRP, 5G NR SS-RSRP, and radio generation. HAN never reads phone numbers or SIM IDs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        permissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.READ_PHONE_STATE,
                                                Manifest.permission.ACCESS_FINE_LOCATION
                                            )
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("grant_cellular_permission_button")
                                ) {
                                    Text("Grant Permission")
                                }
                                TextButton(
                                    onClick = {
                                        val intent = Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null)
                                        )
                                        context.startActivity(intent)
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("App Settings")
                                }
                            }
                        }
                    }
                }
            }

            // General Cellular Info
            item {
                val generalRows = listOf(
                    "Operator" to snapshot.cellularCarrier,
                    "SIM Slot" to snapshot.cellularSimSlot?.let { "SIM $it" },
                    "Network Type" to snapshot.cellularType,
                    "Generic Signal dBm" to snapshot.cellularGenericDbm?.let { "$it dBm" },
                    "ASU Level" to snapshot.cellularAsu?.toString(),
                    "Active Data Path" to if (snapshot.activeTransport == "Cellular") "Cellular Active" else "Standby (${snapshot.activeTransport} active)",
                    "Metered Connection" to if (snapshot.isMetered) "Yes" else "No"
                ).filter { showUnavailableMetrics || it.second != null }

                HanCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CellTower,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Subscription & Generic Signal",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    generalRows.forEachIndexed { idx, (label, value) ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        KeyValueMetricRow(label, value ?: unavailable)
                    }
                }
            }

            // 10-Minute Cellular Signal Fluctuation Graph
            item {
                HanCard(modifier = Modifier.testTag("mobile_10m_fluctuation_card")) {
                    Text(
                        text = "Cellular Signal Fluctuation (Last 10 Minutes)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    SignalFluctuation10MinChart(
                        points = signalHistory10Min,
                        nowMillis = effectiveNowMillis,
                        lockedSeries = SignalFluctuationSeries.CELLULAR
                    )
                }
            }

            // Separated Technology-Specific Metrics: 4G LTE vs 5G NR (Spec Section 5.5 & 8.3)
            item {
                val lteRows = listOf(
                    "LTE RSRP" to snapshot.lteRsrpDbm?.let { "$it dBm" },
                    "LTE RSRQ" to snapshot.lteRsrqDb?.let { "$it dB" },
                    "LTE RSSNR" to snapshot.lteRssnrDb?.let { "$it dB" }
                ).filter { showUnavailableMetrics || it.second != null }

                val nrRows = listOf(
                    "5G NR SS-RSRP" to snapshot.nrSsRsrpDbm?.let { "$it dBm" },
                    "5G NR SS-RSRQ" to snapshot.nrSsRsrqDb?.let { "$it dB" },
                    "5G NR SS-SINR" to snapshot.nrSsSinrDb?.let { "$it dB" }
                ).filter { showUnavailableMetrics || it.second != null }

                HanCard {
                    Text(
                        text = "Technology-Specific Radio Metrics",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "LTE RSRP and 5G NR SS-RSRP are reported strictly when exposed by the registered cell and are never substituted with generic dBm.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (lteRows.isEmpty() && nrRows.isEmpty()) {
                        Text(
                            text = "No LTE or 5G NR cell metrics exposed on this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        (lteRows + nrRows).forEachIndexed { idx, (label, value) ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            KeyValueMetricRow(label, value ?: unavailable)
                        }
                    }
                }
            }

            item {
                HanCompanyFooter()
            }
        }
    }
}
