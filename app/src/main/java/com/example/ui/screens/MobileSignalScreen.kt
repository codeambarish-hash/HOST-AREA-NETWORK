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
import com.example.data.local.room.SignalMeasurementEntity
import com.example.data.telemetry.CellularRadioState
import com.example.data.telemetry.LiveMeasurementPoint
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalFluctuationSeries
import com.example.data.telemetry.SignalQuality
import com.example.monitoring.cellular.CellularGeneration
import com.example.monitoring.cellular.CellularMetricsParser
import com.example.monitoring.common.SignalHistoryStatsCalculator
import com.example.monitoring.common.SignalIntelligence
import com.example.ui.components.DualSimSubscriptionsCard
import com.example.ui.components.FeedbackType
import com.example.ui.components.HanCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.KeyValueMetricRow
import com.example.ui.components.MetricStatusChip
import com.example.ui.components.RadioMetricTileGrid
import com.example.ui.components.SignalFluctuation10MinChart
import com.example.ui.components.SignalIntelligenceCard
import com.example.ui.components.SignalStatsAndHistoryCard
import com.example.ui.components.SignalStrengthMeter
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatTimestamp
import kotlinx.coroutines.delay

@Composable
fun MobileSignalScreen(
    snapshot: NetworkSnapshot,
    signalHistory10Min: List<LiveMeasurementPoint>,
    showUnavailableMetrics: Boolean,
    onRefresh: () -> Unit,
    onSaveSnapshot: () -> Unit,
    onShowFeedback: (String, FeedbackType) -> Unit = { _, _ -> },
    persistedSignalHistory: List<SignalMeasurementEntity> = emptyList(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val mobileQuality = snapshot.cellularQuality
    val unavailable = stringResource(R.string.unavailable_on_device)
    val cellularInsights = remember(
        snapshot.isAirplaneModeOn,
        snapshot.cellularGeneration,
        snapshot.nrSsRsrpDbm,
        snapshot.nrSsSinrDb,
        snapshot.lteRsrpDbm,
        snapshot.lteRsrqDb,
        snapshot.lteRssnrDb,
        snapshot.wcdmaDbm,
        snapshot.gsmDbm
    ) {
        SignalIntelligence.analyzeCellular(snapshot)
    }
    val persistedCellularSamples = remember(persistedSignalHistory) {
        persistedSignalHistory
            .mapNotNull { row ->
                val dbm = row.nrSsRsrp ?: row.lteRsrp ?: row.signalDbm.takeIf { row.wifiRssi == null }
                dbm?.let { row.timestamp to it }
            }
            .sortedBy { it.first }
    }
    val cellularStats = remember(persistedCellularSamples) {
        SignalHistoryStatsCalculator.calculate(persistedCellularSamples.map { it.second })
    }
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

                    SignalStrengthMeter(
                        dbm = snapshot.primaryCellularDbm,
                        metricLabel = snapshot.primaryCellularMetricLabel,
                        qualityLabel = mobileQuality.label,
                        quality = mobileQuality,
                        minDbm = -120,
                        maxDbm = -60,
                        signalLevel = snapshot.cellularLevel,
                        subtitle = listOfNotNull(
                            snapshot.cellularGeneration.takeIf { it != CellularGeneration.UNKNOWN }?.label ?: snapshot.cellularType,
                            snapshot.cellularServiceStateLabel.takeIf { it != "Unknown" },
                            snapshot.cellularIsRoaming?.let { if (it) "Roaming" else "Home" }
                        ).joinToString(" • ").ifBlank { null }
                    )
                    OutlinedButton(
                        onClick = onRefresh,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("mobile_refresh_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Refresh Cellular Signal")
                    }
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

            // Rule-Based Cellular Signal Intelligence
            item {
                SignalIntelligenceCard(
                    title = "Signal Quality Intelligence",
                    insights = cellularInsights
                )
            }

            // Privacy-Safe Dual-SIM Active Subscriptions Card
            if (snapshot.activeSimSubscriptions.isNotEmpty()) {
                item {
                    DualSimSubscriptionsCard(subscriptions = snapshot.activeSimSubscriptions)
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
                    "Network Type" to (snapshot.cellularGeneration.takeIf { it != CellularGeneration.UNKNOWN }?.label ?: snapshot.cellularType),
                    "Service State" to snapshot.cellularServiceStateLabel,
                    "Roaming" to snapshot.cellularIsRoaming?.let { if (it) "Roaming" else "Home network" },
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

            // Persisted Room Cellular Signal History & Statistics
            item {
                SignalStatsAndHistoryCard(
                    title = "Saved Cellular Signal History",
                    subtitle = "Aggregated 30s RSRP / dBm samples stored offline in Room",
                    samples = persistedCellularSamples,
                    stats = cellularStats,
                    lineColor = MaterialTheme.colorScheme.secondary,
                    minDbm = -120,
                    maxDbm = -60
                )
            }

            // Adaptive Technology-Specific Metric Cards (strictly by active/exposed radio)
            item {
                val hasNr = snapshot.nrSsRsrpDbm != null || snapshot.nrSsRsrqDb != null || snapshot.nrSsSinrDb != null ||
                    snapshot.cellularGeneration in setOf(CellularGeneration.GEN_5G, CellularGeneration.GEN_5G_NSA, CellularGeneration.GEN_5G_SA)
                val hasLte = snapshot.lteRsrpDbm != null || snapshot.lteRsrqDb != null || snapshot.lteRssnrDb != null ||
                    snapshot.cellularGeneration in setOf(CellularGeneration.GEN_4G_LTE, CellularGeneration.GEN_5G_NSA)
                val hasWcdma = snapshot.wcdmaDbm != null || snapshot.cellularGeneration == CellularGeneration.GEN_3G
                val hasGsm = snapshot.gsmDbm != null || snapshot.cellularGeneration == CellularGeneration.GEN_2G

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (hasNr) {
                        HanCard(modifier = Modifier.testTag("mobile_5g_nr_metrics_card")) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("5G NR Signal Metrics", style = MaterialTheme.typography.titleMedium)
                                StatusPillBadge(
                                    label = snapshot.cellularGeneration.label,
                                    quality = SignalIntelligence.classifyRsrp(snapshot.nrSsRsrpDbm)
                                )
                            }
                            Text(
                                text = "Reported strictly when exposed by the modem. A 5G icon alone does not guarantee NR cell metrics.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val nrTiles = listOf(
                                Triple("SS-RSRP", snapshot.nrSsRsrpDbm?.let { "$it dBm" } ?: unavailable, SignalIntelligence.classifyRsrp(snapshot.nrSsRsrpDbm)),
                                Triple("SS-RSRQ", snapshot.nrSsRsrqDb?.let { "$it dB" } ?: unavailable, SignalIntelligence.classifyRsrq(snapshot.nrSsRsrqDb)),
                                Triple("SS-SINR", snapshot.nrSsSinrDb?.let { "$it dB" } ?: unavailable, SignalIntelligence.classifySinr(snapshot.nrSsSinrDb)),
                                Triple("NR Level", snapshot.nrLevel?.let { "$it / 4" } ?: unavailable, SignalQuality.UNAVAILABLE)
                            )
                            RadioMetricTileGrid(metrics = nrTiles)
                        }
                    }

                    if (hasLte) {
                        HanCard(modifier = Modifier.testTag("mobile_lte_metrics_card")) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("4G LTE Signal Metrics", style = MaterialTheme.typography.titleMedium)
                                StatusPillBadge(
                                    label = if (snapshot.cellularGeneration == CellularGeneration.GEN_5G_NSA) "LTE Anchor" else "LTE",
                                    quality = SignalIntelligence.classifyRsrp(snapshot.lteRsrpDbm)
                                )
                            }
                            val lteTiles = listOf(
                                Triple("RSRP", snapshot.lteRsrpDbm?.let { "$it dBm" } ?: unavailable, SignalIntelligence.classifyRsrp(snapshot.lteRsrpDbm)),
                                Triple("RSRQ", snapshot.lteRsrqDb?.let { "$it dB" } ?: unavailable, SignalIntelligence.classifyRsrq(snapshot.lteRsrqDb)),
                                Triple("RSSI", snapshot.lteRssiDbm?.let { "$it dBm" } ?: unavailable, SignalQuality.UNAVAILABLE),
                                Triple("RSSNR", snapshot.lteRssnrDb?.let { "$it dB" } ?: unavailable, SignalIntelligence.classifySinr(snapshot.lteRssnrDb)),
                                Triple("Level", snapshot.lteLevel?.let { "$it / 4" } ?: unavailable, SignalQuality.UNAVAILABLE),
                                Triple("Timing Advance", CellularMetricsParser.timingAdvanceLabel(snapshot.lteTimingAdvance) ?: unavailable, SignalQuality.UNAVAILABLE)
                            )
                            RadioMetricTileGrid(metrics = lteTiles)
                        }
                    }

                    if (hasWcdma) {
                        HanCard(modifier = Modifier.testTag("mobile_3g_metrics_card")) {
                            Text("3G WCDMA Signal Metrics", style = MaterialTheme.typography.titleMedium)
                            val tiles = listOf(
                                Triple("RSCP / dBm", snapshot.wcdmaDbm?.let { "$it dBm" } ?: unavailable, SignalIntelligence.classifyLegacyCellularDbm(snapshot.wcdmaDbm)),
                                Triple("ASU", snapshot.wcdmaAsu?.toString() ?: unavailable, SignalQuality.UNAVAILABLE),
                                Triple("Ec/No", snapshot.wcdmaEcNoDb?.let { "$it dB" } ?: unavailable, SignalQuality.UNAVAILABLE),
                                Triple("Level", snapshot.wcdmaLevel?.let { "$it / 4" } ?: unavailable, SignalQuality.UNAVAILABLE)
                            )
                            RadioMetricTileGrid(metrics = tiles)
                        }
                    }

                    if (hasGsm) {
                        HanCard(modifier = Modifier.testTag("mobile_2g_metrics_card")) {
                            Text("2G GSM Signal Metrics", style = MaterialTheme.typography.titleMedium)
                            val tiles = listOf(
                                Triple("RSSI", snapshot.gsmDbm?.let { "$it dBm" } ?: unavailable, SignalIntelligence.classifyLegacyCellularDbm(snapshot.gsmDbm)),
                                Triple("ASU", snapshot.gsmAsu?.toString() ?: unavailable, SignalQuality.UNAVAILABLE),
                                Triple("Bit Error Rate", snapshot.gsmBitErrorRate?.toString() ?: unavailable, SignalQuality.UNAVAILABLE),
                                Triple("Level", snapshot.gsmLevel?.let { "$it / 4" } ?: unavailable, SignalQuality.UNAVAILABLE)
                            )
                            RadioMetricTileGrid(metrics = tiles)
                        }
                    }

                    if (!hasNr && !hasLte && !hasWcdma && !hasGsm) {
                        HanCard {
                            Text("Technology-Specific Radio Metrics", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "No technology-specific LTE, 5G NR, 3G, or 2G cell metrics are exposed on this device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
