package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.FeedbackType
import com.example.ui.components.HanCard
import com.example.ui.components.UsageBarChart
import com.example.ui.components.UsageDonutRing
import com.example.ui.components.UsageSourceBadge
import com.example.ui.components.UsageSplitBar
import com.example.usage.AppUsageAvailability
import com.example.usage.Phase8UsageUiState
import com.example.usage.UsageByteFormatter
import com.example.usage.UsageLimitProgress
import com.example.usage.UsageLimitScope
import com.example.usage.UsageLimitSettings
import com.example.usage.UsageNetworkFilter
import com.example.usage.UsageNetworkTypes
import com.example.usage.UsagePeriod
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataUsageScreen(
    uiState: Phase8UsageUiState,
    onSelectPeriod: (UsagePeriod) -> Unit,
    onSelectNetworkFilter: (UsageNetworkFilter) -> Unit,
    onSelectCustomDateRange: (Long, Long) -> Unit,
    onRefreshNow: () -> Unit,
    onUpdateLimits: ((UsageLimitSettings) -> UsageLimitSettings) -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onClearUsageHistory: () -> Unit,
    onShowFeedback: (String, FeedbackType) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showDateRangePicker by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var editingScope by remember { mutableStateOf<UsageLimitScope?>(null) }

    val tabs = listOf("Dashboard", "Networks", "Limits", "Apps & History")

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("usage_tab_$index")
                    )
                }
            }

            when (selectedTab) {
                0 -> UsageDashboardTab(
                    uiState = uiState,
                    onSelectPeriod = { period ->
                        if (period == UsagePeriod.CUSTOM) {
                            showDateRangePicker = true
                        } else {
                            onSelectPeriod(period)
                        }
                    },
                    onSelectNetworkFilter = onSelectNetworkFilter,
                    onRefreshNow = onRefreshNow
                )
                1 -> UsageNetworksAndPatternsTab(
                    uiState = uiState,
                    onRefreshNow = onRefreshNow
                )
                2 -> UsageLimitsTab(
                    uiState = uiState,
                    onUpdateLimits = onUpdateLimits,
                    onEditScopeLimit = { editingScope = it }
                )
                3 -> UsageAppsAndHistoryTab(
                    uiState = uiState,
                    onSelectNetworkFilter = onSelectNetworkFilter,
                    onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                    onRequestClearHistory = { showClearConfirm = true },
                    onRefreshNow = onRefreshNow
                )
            }
        }
    }

    if (showDateRangePicker) {
        val pickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = uiState.customStartMillis,
            initialSelectedEndDateMillis = uiState.customEndMillis
        )
        DatePickerDialog(
            onDismissRequest = { showDateRangePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val s = pickerState.selectedStartDateMillis
                        val e = pickerState.selectedEndDateMillis ?: s
                        if (s != null && e != null) {
                            onSelectCustomDateRange(s, e)
                            showDateRangePicker = false
                        }
                    },
                    modifier = Modifier.testTag("usage_date_range_confirm")
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDateRangePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DateRangePicker(
                state = pickerState,
                title = {
                    Text(
                        text = "Select Usage Date Range",
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp)
                    )
                }
            )
        }
    }

    editingScope?.let { scope ->
        val currentMb = when (scope) {
            UsageLimitScope.DAILY -> uiState.limitSettings.dailyLimitMb
            UsageLimitScope.WEEKLY -> uiState.limitSettings.weeklyLimitMb
            UsageLimitScope.MONTHLY -> uiState.limitSettings.monthlyLimitMb
            UsageLimitScope.WIFI -> uiState.limitSettings.wifiLimitMb
            UsageLimitScope.MOBILE -> uiState.limitSettings.mobileLimitMb
        }
        EditUsageLimitDialog(
            scope = scope,
            currentMb = currentMb,
            onDismiss = { editingScope = null },
            onSaveMb = { mb ->
                onUpdateLimits { s ->
                    when (scope) {
                        UsageLimitScope.DAILY -> s.copy(dailyLimitMb = mb, dailyLimitEnabled = true)
                        UsageLimitScope.WEEKLY -> s.copy(weeklyLimitMb = mb, weeklyLimitEnabled = true)
                        UsageLimitScope.MONTHLY -> s.copy(monthlyLimitMb = mb, monthlyLimitEnabled = true)
                        UsageLimitScope.WIFI -> s.copy(wifiLimitMb = mb, wifiLimitEnabled = true)
                        UsageLimitScope.MOBILE -> s.copy(mobileLimitMb = mb, mobileLimitEnabled = true)
                    }
                }
                editingScope = null
                onShowFeedback("${scope.label} updated", FeedbackType.SUCCESS)
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Usage History?") },
            text = {
                Text("This removes all locally recorded hourly usage buckets and session traffic records. Your other HAN diagnostics and alerts remain intact.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearUsageHistory()
                        onShowFeedback("Usage history cleared", FeedbackType.SUCCESS)
                    },
                    modifier = Modifier.testTag("usage_clear_confirm_button")
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun UsageDashboardTab(
    uiState: Phase8UsageUiState,
    onSelectPeriod: (UsagePeriod) -> Unit,
    onSelectNetworkFilter: (UsageNetworkFilter) -> Unit,
    onRefreshNow: () -> Unit
) {
    val summary = uiState.summary
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Period selector + Refresh
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UsagePeriod.entries.forEach { period ->
                    FilterChip(
                        selected = uiState.selectedPeriod == period,
                        onClick = { onSelectPeriod(period) },
                        label = { Text(period.label) },
                        modifier = Modifier.testTag("usage_period_${period.name.lowercase(Locale.US)}")
                    )
                }
            }
        }

        // Hero ring card
        item {
            HanCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UsageSourceBadge(isExact = uiState.isUsingExactNetworkStats)
                    OutlinedButton(
                        onClick = onRefreshNow,
                        modifier = Modifier.testTag("usage_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh usage",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync")
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    UsageDonutRing(
                        totals = summary?.totals ?: uiState.todayTotals,
                        periodLabel = uiState.selectedPeriod.label
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    MetricColumn(
                        icon = Icons.Filled.Download,
                        label = "Downloaded",
                        value = UsageByteFormatter.format(summary?.totals?.rxBytes ?: 0L),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    MetricColumn(
                        icon = Icons.Filled.Upload,
                        label = "Uploaded",
                        value = UsageByteFormatter.format(summary?.totals?.txBytes ?: 0L),
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                    MetricColumn(
                        icon = Icons.Filled.DataUsage,
                        label = "Daily Avg",
                        value = UsageByteFormatter.format(summary?.averageDailyBytes ?: 0L),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
                if (summary?.deltaVsPreviousPercent != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val pct = summary.deltaVsPreviousPercent
                    val sign = if (pct >= 0) "+" else ""
                    Text(
                        text = "$sign${String.format(Locale.US, "%.0f%%", pct)} vs previous ${uiState.selectedPeriod.label.lowercase(Locale.US)} period",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
                uiState.lastSyncedMillis?.let { ts ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Last updated ${dateFmt.format(Date(ts))}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
        }

        // Network filter chips + Bar chart
        item {
            HanCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (uiState.selectedPeriod == UsagePeriod.DAILY) {
                        "Hourly Usage Breakdown"
                    } else {
                        "Daily Consumption Breakdown"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UsageNetworkFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = uiState.selectedNetworkFilter == filter,
                            onClick = { onSelectNetworkFilter(filter) },
                            label = { Text(filter.label) },
                            modifier = Modifier.testTag("usage_filter_${filter.storageKey.lowercase(Locale.US)}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                UsageBarChart(series = summary?.series.orEmpty())
                if (summary?.highestPeriodLabel != null && summary.highestPeriodBytes > 0L) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Highest period: ${summary.highestPeriodLabel} (${UsageByteFormatter.format(summary.highestPeriodBytes)})",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Wi-Fi vs Mobile split summary
        item {
            HanCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Network Split (${uiState.selectedPeriod.label})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(10.dp))
                UsageSplitBar(
                    wifiBytes = summary?.wifiTotals?.totalBytes ?: 0L,
                    mobileBytes = summary?.mobileTotals?.totalBytes ?: 0L
                )
            }
        }

        // Monitoring period quick totals
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SmallSummaryCard(
                    label = "Today",
                    value = UsageByteFormatter.format(uiState.todayTotals.totalBytes),
                    modifier = Modifier.weight(1f)
                )
                SmallSummaryCard(
                    label = "7 Days",
                    value = UsageByteFormatter.format(uiState.weekTotals.totalBytes),
                    modifier = Modifier.weight(1f)
                )
                SmallSummaryCard(
                    label = "This Month",
                    value = UsageByteFormatter.format(uiState.monthTotals.totalBytes),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Strictly separated Session vs Device card
        item {
            HanCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Current Session vs Device Traffic",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                val session = uiState.currentSession
                if (session != null) {
                    Text(
                        text = "Last monitoring session (${session.networkType}): ${UsageByteFormatter.format(session.rxBytes + session.txBytes)} total " +
                            "(${UsageByteFormatter.format(session.rxBytes)} DL • ${UsageByteFormatter.format(session.txBytes)} UL)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "HAN app own usage in session: ${UsageByteFormatter.format(session.hanRxBytes + session.hanTxBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "No monitoring session traffic recorded yet. Start live monitoring or tap Sync to record your baseline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (!uiState.isTrackingSupported) {
                        "TrafficStats counters are unavailable on this device."
                    } else if (uiState.isUsingExactNetworkStats) {
                        "Using Android NetworkStatsManager totals where available. Always advisory — carrier billing remains authoritative."
                    } else {
                        "Using local TrafficStats delta tracking. Wi-Fi totals subtract mobile counters and are labeled approximate. Grant Usage Access in Apps & History for exact OS stats."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun UsageNetworksAndPatternsTab(
    uiState: Phase8UsageUiState,
    onRefreshNow: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            HanCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Wifi,
                            contentDescription = "Wi-Fi usage",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Wi-Fi (This Month)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    UsageSourceBadge(isExact = !uiState.monthWifiTotals.isApproximate && uiState.isUsingExactNetworkStats)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = UsageByteFormatter.format(uiState.monthWifiTotals.totalBytes),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "DL ${UsageByteFormatter.format(uiState.monthWifiTotals.rxBytes)} • UL ${UsageByteFormatter.format(uiState.monthWifiTotals.txBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (uiState.monthWifiTotals.isApproximate) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Approximate: derived by subtracting Mobile counters from device total.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            HanCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.SignalCellularAlt,
                            contentDescription = "Mobile usage",
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Mobile Data (This Month)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    UsageSourceBadge(isExact = !uiState.monthMobileTotals.isApproximate && uiState.isUsingExactNetworkStats)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = UsageByteFormatter.format(uiState.monthMobileTotals.totalBytes),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "DL ${UsageByteFormatter.format(uiState.monthMobileTotals.rxBytes)} • UL ${UsageByteFormatter.format(uiState.monthMobileTotals.txBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            HanCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Insights,
                            contentDescription = "Usage patterns",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Local Usage Patterns",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(onClick = onRefreshNow) { Text("Refresh") }
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (uiState.patterns.isEmpty()) {
                    Text(
                        text = "Not enough local history yet. Keep monitoring active over multiple hours or days to detect peak windows, weekday vs weekend trends, and unusual spikes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    uiState.patterns.forEachIndexed { idx, insight ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            if (insight.isWarning) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = "Spike warning",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .padding(top = 2.dp, end = 8.dp)
                                        .size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = insight.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = insight.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = insight.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageLimitsTab(
    uiState: Phase8UsageUiState,
    onUpdateLimits: ((UsageLimitSettings) -> UsageLimitSettings) -> Unit,
    onEditScopeLimit: (UsageLimitScope) -> Unit
) {
    val settings = uiState.limitSettings

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            HanCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Usage Threshold Alerts",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Integrated with Phase 7 Smart Alerts & Quiet Hours.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.alertsEnabled,
                        onCheckedChange = { enabled -> onUpdateLimits { it.copy(alertsEnabled = enabled) } },
                        modifier = Modifier.testTag("usage_alerts_master_switch")
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Alert Thresholds",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UsageLimitSettings.ALL_THRESHOLDS.forEach { pct ->
                        val selected = pct in settings.enabledThresholds
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onUpdateLimits { s ->
                                    val next = s.enabledThresholds.toMutableSet()
                                    if (selected) next.remove(pct) else next.add(pct)
                                    s.copy(enabledThresholds = next)
                                }
                            },
                            label = { Text("$pct%") },
                            modifier = Modifier.testTag("usage_threshold_chip_$pct")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "HAN usage alerts are advisory only. HAN never disables mobile data or modifies your carrier plan.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(uiState.limitProgress, key = { it.scope.storageKey }) { progress ->
            LimitProgressCard(
                progress = progress,
                onToggle = { enabled ->
                    onUpdateLimits { s ->
                        when (progress.scope) {
                            UsageLimitScope.DAILY -> s.copy(dailyLimitEnabled = enabled)
                            UsageLimitScope.WEEKLY -> s.copy(weeklyLimitEnabled = enabled)
                            UsageLimitScope.MONTHLY -> s.copy(monthlyLimitEnabled = enabled)
                            UsageLimitScope.WIFI -> s.copy(wifiLimitEnabled = enabled)
                            UsageLimitScope.MOBILE -> s.copy(mobileLimitEnabled = enabled)
                        }
                    }
                },
                onEditLimit = { onEditScopeLimit(progress.scope) }
            )
        }
    }
}

@Composable
private fun LimitProgressCard(
    progress: UsageLimitProgress,
    onToggle: (Boolean) -> Unit,
    onEditLimit: () -> Unit
) {
    val pctClamped = (progress.percentUsed / 100.0).toFloat().coerceIn(0f, 1f)
    val barColor = when {
        progress.percentUsed >= 100.0 -> MaterialTheme.colorScheme.error
        progress.percentUsed >= 75.0 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    HanCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = progress.scope.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${UsageByteFormatter.format(progress.usedBytes)} / ${UsageByteFormatter.format(progress.limitBytes)}" +
                        if (progress.isApproximate) " (est.)" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = progress.enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.testTag("usage_limit_toggle_${progress.scope.storageKey.lowercase(Locale.US)}")
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { pctClamped },
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${String.format(Locale.US, "%.0f%%", progress.percentUsed)} used • Period ${progress.periodKey}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onEditLimit,
                modifier = Modifier.testTag("usage_limit_edit_${progress.scope.storageKey.lowercase(Locale.US)}")
            ) {
                Text("Edit Limit")
            }
        }
    }
}

@Composable
private fun UsageAppsAndHistoryTab(
    uiState: Phase8UsageUiState,
    onSelectNetworkFilter: (UsageNetworkFilter) -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onRequestClearHistory: () -> Unit,
    onRefreshNow: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Optional per-app usage card
        item {
            HanCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Apps,
                        contentDescription = "App usage",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "App Data Usage (Optional)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                when (uiState.appUsageAvailability) {
                    AppUsageAvailability.PERMISSION_REQUIRED -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = "Permission required",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Grant Usage Access in Android Settings to unlock exact NetworkStatsManager totals and per-app rankings. Core device-wide tracking works without it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onOpenUsageAccessSettings,
                            modifier = Modifier.testTag("usage_open_access_settings")
                        ) {
                            Text("Open Usage Access Settings")
                        }
                    }
                    AppUsageAvailability.UNSUPPORTED -> {
                        Text(
                            text = "Per-app network statistics are restricted or unsupported on this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AppUsageAvailability.AVAILABLE -> {
                        if (uiState.appUsageEntries.isEmpty()) {
                            Text(
                                text = "No per-app traffic reported for the selected period.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            uiState.appUsageEntries.forEachIndexed { idx, app ->
                                if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.appName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "DL ${UsageByteFormatter.format(app.rxBytes)} • UL ${UsageByteFormatter.format(app.txBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = UsageByteFormatter.format(app.totalBytes),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Historical hourly buckets header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Local Usage History",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row {
                    TextButton(onClick = onRefreshNow) { Text("Sync") }
                    TextButton(
                        onClick = onRequestClearHistory,
                        enabled = uiState.recentBuckets.isNotEmpty(),
                        modifier = Modifier.testTag("usage_clear_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = "Clear usage history",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UsageNetworkFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = uiState.selectedNetworkFilter == filter,
                        onClick = { onSelectNetworkFilter(filter) },
                        label = { Text(filter.label) }
                    )
                }
            }
        }

        val filtered = when (uiState.selectedNetworkFilter) {
            UsageNetworkFilter.ALL -> uiState.recentBuckets
            UsageNetworkFilter.WIFI -> uiState.recentBuckets.filter { it.networkType == UsageNetworkTypes.WIFI }
            UsageNetworkFilter.MOBILE -> uiState.recentBuckets.filter { it.networkType == UsageNetworkTypes.MOBILE }
        }

        if (filtered.isEmpty()) {
            item {
                HanCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No recorded usage history yet. HAN records real TrafficStats deltas locally as you monitor your connection.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filtered.take(60), key = { it.id }) { bucket ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${dateFmt.format(Date(bucket.hourBucketMillis))} • ${bucket.networkType}" +
                                    if (bucket.isApproximate) " (est.)" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "DL ${UsageByteFormatter.format(bucket.rxBytes)} • UL ${UsageByteFormatter.format(bucket.txBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = UsageByteFormatter.format(bucket.totalBytes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricColumn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    tint: androidx.compose.ui.graphics.Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SmallSummaryCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EditUsageLimitDialog(
    scope: UsageLimitScope,
    currentMb: Long,
    onDismiss: () -> Unit,
    onSaveMb: (Long) -> Unit
) {
    var text by remember(scope, currentMb) { mutableStateOf(currentMb.toString()) }
    val presetsMb = when (scope) {
        UsageLimitScope.DAILY -> listOf(512L, 1_024L, 2_048L, 5_120L)
        UsageLimitScope.WEEKLY -> listOf(5_120L, 10_240L, 20_480L, 51_200L)
        else -> listOf(10_240L, 20_480L, 51_200L, 102_400L)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set ${scope.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { value -> text = value.filter { it.isDigit() } },
                    label = { Text("Limit (MB)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("usage_limit_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presetsMb.forEach { preset ->
                        FilterChip(
                            selected = text.toLongOrNull() == preset,
                            onClick = { text = preset.toString() },
                            label = { Text(UsageByteFormatter.formatCompactMbLimit(preset)) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val mb = (text.toLongOrNull() ?: currentMb).coerceAtLeast(10L)
                    onSaveMb(mb)
                },
                modifier = Modifier.testTag("usage_limit_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
