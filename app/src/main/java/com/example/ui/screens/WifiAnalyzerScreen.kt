package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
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
import com.example.data.telemetry.LiveMeasurementPoint
import com.example.data.telemetry.NetworkSnapshot
import com.example.data.telemetry.SignalFluctuationSeries
import com.example.data.telemetry.classifyWifiRssi
import com.example.data.telemetry.rssiToProgress
import com.example.ui.components.FeedbackType
import com.example.ui.components.HanCard
import com.example.ui.components.HanCompanyFooter
import com.example.ui.components.KeyValueMetricRow
import com.example.ui.components.MetricStatusChip
import com.example.ui.components.SignalFluctuation10MinChart
import com.example.ui.components.SignalProgressBar
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.WifiChannelInterferenceCard
import com.example.ui.components.formatTimestamp
import com.example.ui.components.qualityForegroundColor
import com.example.ui.theme.HanMonoStyles
import kotlinx.coroutines.delay

@Composable
fun WifiAnalyzerScreen(
    snapshot: NetworkSnapshot,
    signalHistory10Min: List<LiveMeasurementPoint>,
    showUnavailableMetrics: Boolean,
    onRefresh: () -> Unit,
    onSaveSnapshot: () -> Unit,
    onRunCompleteTest: () -> Unit,
    onShowFeedback: (String, FeedbackType) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val wifiQuality = classifyWifiRssi(snapshot.wifiRssiDbm)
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
    val locationPermissionLauncher = rememberLauncherForActivityResult(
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
            // Wi-Fi Hero Card
            item {
                HanCard(modifier = Modifier.testTag("wifi_analyzer_hero_card")) {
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
                                    text = "Active Wi-Fi Link",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                MetricStatusChip(status = snapshot.wifiStatus)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = snapshot.wifiSsid
                                    ?: if (snapshot.wifiConnected) "Connected Wi-Fi (SSID hidden)" else "Wi-Fi Not Connected",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        StatusPillBadge(
                            label = if (snapshot.wifiConnected) wifiQuality.label else "Offline",
                            quality = wifiQuality
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = snapshot.wifiRssiDbm?.let { "$it dBm" } ?: "Unavailable",
                            style = HanMonoStyles.Display,
                            color = qualityForegroundColor(wifiQuality)
                        )
                        OutlinedButton(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("wifi_refresh_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Refresh")
                        }
                    }

                    SignalProgressBar(
                        progress = rssiToProgress(snapshot.wifiRssiDbm, -95, -35),
                        color = qualityForegroundColor(wifiQuality)
                    )
                    Text(
                        text = "Thresholds: ≥ -50 Excellent • -51..-60 Good • -61..-70 Fair • -71..-80 Weak • < -80 Poor. Throughput also depends on router capacity and interference.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Source: ${snapshot.wifiSource.label} • Updated ${formatTimestamp(snapshot.timestampMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onSaveSnapshot,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("wifi_save_snapshot_button")
                        ) {
                            Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Snapshot")
                        }
                        Button(
                            onClick = onRunCompleteTest,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("wifi_run_complete_test_button")
                        ) {
                            Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Complete Test")
                        }
                    }
                }
            }

            // Location / Nearby Wi-Fi Permission Rationale Card
            if (!snapshot.hasLocationPermission) {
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
                                    imageVector = Icons.Filled.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = "Unlock SSID & Nearby Access Points",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "Android requires foreground Location permission to expose Wi-Fi SSID names and nearby access point scan results. HAN never tracks or uploads GPS.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val perms = buildList {
                                            add(Manifest.permission.ACCESS_FINE_LOCATION)
                                            add(Manifest.permission.ACCESS_COARSE_LOCATION)
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                add(Manifest.permission.NEARBY_WIFI_DEVICES)
                                            }
                                        }.toTypedArray()
                                        locationPermissionLauncher.launch(perms)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("grant_wifi_location_button")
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

            // Technical Link Parameters
            item {
                val unavailable = stringResource(R.string.unavailable_on_device)
                val rows = listOf(
                    "Standard" to snapshot.wifiStandard,
                    "Band" to snapshot.wifiBand,
                    "Channel / Frequency" to if (snapshot.wifiChannel != null && snapshot.wifiFrequencyMhz != null) {
                        "Ch ${snapshot.wifiChannel} (${snapshot.wifiFrequencyMhz} MHz)"
                    } else snapshot.wifiFrequencyMhz?.let { "$it MHz" },
                    "Link Speed" to snapshot.wifiLinkSpeedMbps?.let { "$it Mbps" },
                    "Local IPv4" to snapshot.localIpv4,
                    "Gateway" to snapshot.gatewayAddress,
                    "DNS Servers" to snapshot.dnsServers.takeIf { it.isNotEmpty() }?.joinToString(", ")
                ).filter { showUnavailableMetrics || it.second != null }

                HanCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Router,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Link Telemetry",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    rows.forEachIndexed { idx, (label, value) ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        KeyValueMetricRow(label, value ?: unavailable)
                    }
                    snapshot.wifiExplanation?.let { note ->
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Real-Time Wi-Fi Channel Interference Graph & Optimal Channel Recommendation
            item {
                WifiChannelInterferenceCard(
                    snapshot = snapshot,
                    onRefresh = onRefresh
                )
            }

            item {
                HanCard(modifier = Modifier.testTag("wifi_10m_fluctuation_card")) {
                    Text(
                        text = "Wi-Fi Signal Fluctuation (Last 10 Minutes)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    SignalFluctuation10MinChart(
                        points = signalHistory10Min,
                        nowMillis = effectiveNowMillis,
                        lockedSeries = SignalFluctuationSeries.WIFI
                    )
                }
            }

            if (snapshot.nearbyWifiNetworks.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Nearby Access Points (${snapshot.nearbyWifiNetworks.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        snapshot.scanTimestampMillis?.let { ts ->
                            Text(
                                text = "Based only on networks visible in scan at ${formatTimestamp(ts)}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                items(
                    items = snapshot.nearbyWifiNetworks,
                    key = { "${it.ssid}_${it.bssid}" }
                ) { ap ->
                    val apQuality = classifyWifiRssi(ap.rssiDbm)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Wifi,
                                    contentDescription = null,
                                    tint = qualityForegroundColor(apQuality)
                                )
                                Column {
                                    Text(
                                        text = ap.ssid,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${ap.band} • Ch ${ap.channel} (${ap.frequencyMhz} MHz)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = "${ap.rssiDbm} dBm",
                                style = HanMonoStyles.Medium,
                                color = qualityForegroundColor(apQuality)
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
