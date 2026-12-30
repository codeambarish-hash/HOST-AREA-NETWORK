package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.permissions.HanPermissionStatus
import com.example.security.WifiNetworkType
import com.example.security.WifiSecurityEvent
import com.example.security.WifiSecurityFinding
import com.example.security.WifiSecurityProtector
import com.example.security.WifiSecuritySettings
import com.example.security.WifiSecurityUiState
import com.example.ui.components.CompactDetailRow
import com.example.ui.components.CompactPermissionBanner
import com.example.ui.components.ExpandableInfoCard
import com.example.ui.components.WifiClassificationBottomSheet
import com.example.ui.components.WifiClassificationTarget
import com.example.ui.components.WifiRiskBadge
import com.example.ui.components.formatTimestamp
import com.example.ui.components.wifiNetworkTypeIcon
import com.example.ui.components.wifiRiskColor
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras

/**
 * Dedicated Phase 13 / 13.1 Wi-Fi Security Intelligence, Smart Classification & Protection screen.
 * Strictly separates Network Type (Trusted Personal / Public / Unknown) from Security Risk.
 */
@Composable
fun WifiSecurityScreen(
    state: WifiSecurityUiState,
    onUpdateSettings: (WifiSecuritySettings) -> Unit,
    onClassifyNetwork: (networkKey: String, displayName: String, networkType: WifiNetworkType) -> Unit,
    onClearHistory: () -> Unit,
    onReassessNow: () -> Unit,
    onDisconnectAttempted: () -> Unit,
    onVerifyDisconnectState: () -> Unit,
    onPermissionsChanged: () -> Unit,
    onOpenSavedNetworks: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val assessment = state.assessment
    val settings = state.settings
    val accent = wifiRiskColor(assessment.riskLevel)
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showClassifySheet by remember { mutableStateOf(false) }

    val disconnectSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onVerifyDisconnectState()
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onPermissionsChanged()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onPermissionsChanged()
    }

    fun launchDisconnectPanel() {
        onDisconnectAttempted()
        val intents = WifiSecurityProtector.buildDisconnectSettingsIntents(forActivityResult = true)
        var launched = false
        for (intent in intents) {
            val ok = runCatching {
                disconnectSettingsLauncher.launch(intent)
                true
            }.getOrDefault(false)
            if (ok) {
                launched = true
                break
            }
        }
        if (!launched) {
            onVerifyDisconnectState()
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Live Assessment Header
            item(key = "security_header") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (assessment.riskLevel.isHighOrCritical) accent.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wifi_security_header_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = wifiNetworkTypeIcon(assessment.networkType),
                                    contentDescription = assessment.networkType.label,
                                    tint = accent,
                                    modifier = Modifier.size(26.dp)
                                )
                                Column {
                                    Text(
                                        text = assessment.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (assessment.isConnectedToWifi) {
                                            "${assessment.networkType.label} • ${assessment.securityLabel}"
                                        } else {
                                            "Wi-Fi Disconnected"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            WifiRiskBadge(level = assessment.riskLevel)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Risk Score",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = assessment.scoreLabel,
                                    style = HanMonoStyles.Large.copy(color = accent)
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = assessment.findingsCountLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = formatTimestamp(assessment.assessedAtMillis),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Text(
                            text = assessment.recommendedAction,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (assessment.isConnectedToWifi) {
                                OutlinedButton(
                                    onClick = { showClassifySheet = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("wifi_security_open_classify_sheet_btn")
                                ) {
                                    Text("Classify Wi-Fi", maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenSavedNetworks,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("wifi_security_open_saved_networks_btn")
                            ) {
                                Text("Saved Networks (${state.knownNetworks.size})", maxLines = 1)
                            }
                        }
                    }
                }
            }

            // 2. Quick Network Classification Prompt for Unknown / Unclassified Networks
            if (assessment.isConnectedToWifi && assessment.classificationNeedsReview && !assessment.isUserClassified) {
                item(key = "classify_prompt") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wifi_security_classify_prompt")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Classify This Network",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = assessment.classificationReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onClassifyNetwork(
                                            assessment.networkKey,
                                            assessment.displayName,
                                            WifiNetworkType.TRUSTED_PERSONAL
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("classify_trusted_button")
                                ) {
                                    Text("Trusted", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        onClassifyNetwork(
                                            assessment.networkKey,
                                            assessment.displayName,
                                            WifiNetworkType.PUBLIC
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("classify_public_button")
                                ) {
                                    Text("Public", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        onClassifyNetwork(
                                            assessment.networkKey,
                                            assessment.displayName,
                                            WifiNetworkType.UNKNOWN
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("classify_unknown_button")
                                ) {
                                    Text("Unknown", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // 3. Permission Banners (automatically hidden once granted)
            item(key = "location_permission_banner") {
                CompactPermissionBanner(
                    status = if (state.isLocationPermissionGranted) HanPermissionStatus.GRANTED else HanPermissionStatus.NOT_GRANTED,
                    title = "Location needed for SSID & BSSID checks",
                    actionLabel = "Enable",
                    testTag = "wifi_security_location_permission",
                    onAction = {
                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                    }
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item(key = "notification_permission_banner") {
                    CompactPermissionBanner(
                        status = if (state.isNotificationPermissionGranted) HanPermissionStatus.GRANTED else HanPermissionStatus.NOT_GRANTED,
                        title = "Notifications needed for security alerts",
                        actionLabel = "Enable",
                        testTag = "wifi_security_notification_permission",
                        onAction = {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    )
                }
            }

            // 4. Protective Actions
            item(key = "protective_actions") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Protective Actions",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        val disconnectResult = state.lastDisconnectResult
                        if (disconnectResult != null) {
                            val resColor = if (disconnectResult.isDisconnectedConfirmed) {
                                HanThemeExtras.semanticColors.success
                            } else {
                                HanThemeExtras.semanticColors.warning
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = resColor.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, resColor.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("wifi_security_disconnect_status")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (disconnectResult.isDisconnectedConfirmed) {
                                            Icons.Filled.CheckCircle
                                        } else {
                                            Icons.Filled.Warning
                                        },
                                        contentDescription = null,
                                        tint = resColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = disconnectResult.statusLabel,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = resColor
                                        )
                                        Text(
                                            text = disconnectResult.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { launchDisconnectPanel() },
                                enabled = assessment.isConnectedToWifi,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (assessment.riskLevel.isHighOrCritical) {
                                        HanThemeExtras.semanticColors.error
                                    } else {
                                        MaterialTheme.colorScheme.secondary
                                    },
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("wifi_security_disconnect_button")
                            ) {
                                Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Disconnect Wi-Fi", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onReassessNow,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("wifi_security_recheck_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Re-check", modifier = Modifier.size(18.dp))
                            }
                        }

                        if (assessment.isConnectedToWifi) {
                            OutlinedButton(
                                onClick = onVerifyDisconnectState,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("wifi_security_verify_button")
                            ) {
                                Text("Verify Connection State")
                            }
                        }
                    }
                }
            }

            // 5. Security Findings (Progressive Disclosure)
            item(key = "security_findings") {
                ExpandableInfoCard(
                    title = "Security Findings",
                    valueText = assessment.findingsCountLabel,
                    valueColor = if (assessment.findings.isEmpty()) HanThemeExtras.semanticColors.success else accent,
                    leadingIcon = Icons.Filled.Shield,
                    leadingIconTint = accent,
                    initiallyExpanded = assessment.riskLevel.isHighOrCritical,
                    headerTestTag = "wifi_security_findings_card"
                ) {
                    if (assessment.findings.isEmpty()) {
                        Text(
                            text = if (assessment.isConnectedToWifi) {
                                "No suspicious conditions detected. Note that WPA2/WPA3 does not guarantee complete safety."
                            } else {
                                "Connect to a Wi-Fi network to view findings."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            assessment.findings.forEach { finding ->
                                FindingDetailCard(finding)
                            }
                        }
                    }
                }
            }

            // 6. Connection Technical Metadata (collapsed by default)
            item(key = "network_details") {
                ExpandableInfoCard(
                    title = "Network Metadata",
                    valueText = assessment.connectionCategory.label,
                    leadingIcon = Icons.Filled.Lock,
                    headerTestTag = "wifi_security_metadata_card"
                ) {
                    CompactDetailRow("Classification", assessment.networkType.label)
                    CompactDetailRow("Category", assessment.connectionCategory.label)
                    CompactDetailRow("Reason", assessment.classificationReason)
                    CompactDetailRow("Security", assessment.securityLabel)
                    CompactDetailRow("SSID", assessment.ssid ?: "Unavailable")
                    CompactDetailRow("BSSID", assessment.bssid ?: "Unavailable")
                    CompactDetailRow("Gateway", assessment.gatewayAddress ?: "Unavailable")
                    CompactDetailRow(
                        "DNS",
                        if (assessment.dnsServers.isNotEmpty()) assessment.dnsServers.joinToString(", ") else "Unavailable"
                    )
                    CompactDetailRow("Interface", assessment.interfaceName ?: "Unavailable")
                    CompactDetailRow("IPv4", assessment.localIpv4 ?: "Unavailable")
                    CompactDetailRow("Internet", if (assessment.isInternetValidated) "Validated" else "Unvalidated")
                    CompactDetailRow("Captive Portal", if (assessment.isCaptivePortal) "Detected" else "No")
                    if (assessment.publicIndicators.isNotEmpty()) {
                        CompactDetailRow("Indicators", assessment.publicIndicators.joinToString("; "))
                    }
                }
            }

            // 7. Known Network Trust Management
            item(key = "trust_management") {
                ExpandableInfoCard(
                    title = "Network Classification",
                    valueText = "${state.knownNetworks.size} saved",
                    leadingIcon = Icons.Filled.VerifiedUser,
                    headerTestTag = "wifi_security_trust_card"
                ) {
                    if (assessment.isConnectedToWifi) {
                        NetworkClassificationRow(
                            displayName = assessment.displayName,
                            currentType = assessment.networkType,
                            onSelectType = { type ->
                                onClassifyNetwork(assessment.networkKey, assessment.displayName, type)
                            }
                        )
                    }
                    val others = state.knownNetworks.filter { it.networkKey != assessment.networkKey }
                    if (others.isNotEmpty()) {
                        if (assessment.isConnectedToWifi) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        others.forEach { net ->
                            NetworkClassificationRow(
                                displayName = net.displayName,
                                currentType = net.networkType,
                                onSelectType = { type ->
                                    onClassifyNetwork(net.networkKey, net.displayName, type)
                                }
                            )
                        }
                    } else if (!assessment.isConnectedToWifi) {
                        Text(
                            text = "No networks classified yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 8. Protection Settings
            item(key = "protection_settings") {
                ExpandableInfoCard(
                    title = "Protection Settings",
                    valueText = if (settings.monitoringEnabled) "Active" else "Off",
                    leadingIcon = Icons.Filled.Settings,
                    headerTestTag = "wifi_security_settings_card"
                ) {
                    SecuritySwitchRow(
                        title = "Wi-Fi Security Monitoring",
                        checked = settings.monitoringEnabled,
                        testTag = "wifi_sec_toggle_monitoring",
                        onCheckedChange = { onUpdateSettings(settings.copy(monitoringEnabled = it)) }
                    )
                    SecuritySwitchRow(
                        title = "Automatic Threat Alerts",
                        checked = settings.threatAlertsEnabled,
                        testTag = "wifi_sec_toggle_alerts",
                        onCheckedChange = { onUpdateSettings(settings.copy(threatAlertsEnabled = it)) }
                    )
                    SecuritySwitchRow(
                        title = "Automatic Wi-Fi Protection",
                        checked = settings.automaticProtectionEnabled,
                        testTag = "wifi_sec_toggle_auto_protect",
                        onCheckedChange = { onUpdateSettings(settings.copy(automaticProtectionEnabled = it)) }
                    )
                    SecuritySwitchRow(
                        title = "Quiet Minor Trusted Warnings",
                        checked = settings.quietAlertsWhenTrusted,
                        testTag = "wifi_sec_toggle_quiet_trusted",
                        onCheckedChange = { onUpdateSettings(settings.copy(quietAlertsWhenTrusted = it)) }
                    )

                    Text(
                        text = "Risk Alert Threshold",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(41 to "Elevated (41)", 61 to "High (61)", 81 to "Critical (81)").forEach { (valInt, label) ->
                            FilterChip(
                                selected = settings.riskThreshold == valInt,
                                onClick = { onUpdateSettings(settings.copy(riskThreshold = valInt)) },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    Text(
                        text = "Alert Cooldown",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2, 5, 15).forEach { mins ->
                            FilterChip(
                                selected = settings.cooldownMinutes == mins,
                                onClick = { onUpdateSettings(settings.copy(cooldownMinutes = mins)) },
                                label = { Text("${mins}m") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }

            // 9. Local Security History
            item(key = "security_history") {
                ExpandableInfoCard(
                    title = "Security History",
                    valueText = "${state.history.size} events",
                    leadingIcon = Icons.Filled.History,
                    headerTestTag = "wifi_security_history_card"
                ) {
                    if (state.history.isEmpty()) {
                        Text(
                            text = "No security events recorded locally.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.history.take(30).forEach { event ->
                                SecurityHistoryRow(event)
                            }
                            OutlinedButton(
                                onClick = { showClearHistoryDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("wifi_security_clear_history_button")
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Clear Security History")
                            }
                        }
                    }
                }
            }

            // 10. Privacy & Limitations
            item(key = "privacy_limitations") {
                ExpandableInfoCard(
                    title = "Privacy & Limitations",
                    valueText = "Local Only",
                    leadingIcon = Icons.Filled.PrivacyTip,
                    headerTestTag = "wifi_security_privacy_card"
                ) {
                    Text(
                        text = "Network identities use privacy-conscious local hashes. Risk categories are app-defined rules, not certified audits. No passwords, traffic, or external uploads.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.isDeviceOwnerManaged) {
                        Text(
                            text = "Managed device policy detected.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    assessment.unavailableChecks.forEach { note ->
                        Text(
                            text = "• $note",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear Security History?") },
            text = { Text("This removes all locally recorded Wi-Fi security events.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearHistoryDialog = false
                        onClearHistory()
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearHistoryDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showClassifySheet && assessment.isConnectedToWifi) {
        WifiClassificationBottomSheet(
            target = WifiClassificationTarget(
                networkKey = assessment.networkKey,
                displayName = assessment.displayName,
                securityLabel = assessment.securityLabel,
                riskScore = assessment.riskScore,
                riskLevel = assessment.riskLevel,
                currentType = assessment.networkType,
                isCurrentlyConnected = true
            ),
            onConfirm = { newType ->
                onClassifyNetwork(assessment.networkKey, assessment.displayName, newType)
                showClassifySheet = false
            },
            onDismiss = { showClassifySheet = false }
        )
    }
}

@Composable
private fun FindingDetailCard(finding: WifiSecurityFinding) {
    val accent = wifiRiskColor(finding.severity)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = finding.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = accent,
                    modifier = Modifier.weight(1f)
                )
                WifiRiskBadge(level = finding.severity)
            }
            Text(
                text = if (finding.isSuspectedThreat) "Suspected Threat • Confidence: ${finding.confidence.label}"
                else "Detected Behavior • Confidence: ${finding.confidence.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = finding.evidence,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Action: ${finding.recommendedAction}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}

@Composable
private fun NetworkClassificationRow(
    displayName: String,
    currentType: WifiNetworkType,
    onSelectType: (WifiNetworkType) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = displayName,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WifiNetworkType.entries.forEach { type ->
                FilterChip(
                    selected = currentType == type,
                    onClick = { onSelectType(type) },
                    label = { Text(type.shortLabel) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
    }
}

@Composable
private fun SecuritySwitchRow(
    title: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SecurityHistoryRow(event: WifiSecurityEvent) {
    val accent = wifiRiskColor(event.riskLevel)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = event.networkDisplayName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = event.riskScore?.let { "$it/100" } ?: event.riskLevel.shortLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = accent
                )
            }
            Text(
                text = event.conditionSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${event.protectiveAction} • ${event.actionResult}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatTimestamp(event.timestampMillis),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
