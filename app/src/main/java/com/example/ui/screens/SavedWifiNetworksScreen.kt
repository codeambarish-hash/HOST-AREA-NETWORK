package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.security.WifiNetworkBaseline
import com.example.security.WifiNetworkType
import com.example.security.WifiRiskLevel
import com.example.security.WifiSecurityAssessment
import com.example.security.WifiSecurityUiState
import com.example.ui.components.WifiClassificationBadge
import com.example.ui.components.WifiClassificationBottomSheet
import com.example.ui.components.WifiClassificationTarget
import com.example.ui.components.WifiRiskBadge
import com.example.ui.components.formatTimestamp
import com.example.ui.components.wifiNetworkTypeColor
import com.example.ui.components.wifiNetworkTypeIcon
import com.example.ui.components.wifiRiskColor
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras

private enum class WifiListFilter(val label: String) {
    ALL("All"),
    TRUSTED("Trusted"),
    PUBLIC("Public"),
    UNKNOWN("Unknown");

    fun matches(type: WifiNetworkType): Boolean = when (this) {
        ALL -> true
        TRUSTED -> type == WifiNetworkType.TRUSTED_PERSONAL
        PUBLIC -> type == WifiNetworkType.PUBLIC
        UNKNOWN -> type == WifiNetworkType.UNKNOWN
    }
}

/**
 * Modern Jetpack Compose dashboard listing saved Wi-Fi networks with their
 * classification (Trusted, Public, Unknown) and real local security risk scores.
 * Includes a ModalBottomSheet for manually classifying the connected or any saved network.
 */
@Composable
fun SavedWifiNetworksScreen(
    state: WifiSecurityUiState,
    onClassifyNetwork: (networkKey: String, displayName: String, networkType: WifiNetworkType) -> Unit,
    onRemoveNetwork: (networkKey: String) -> Unit,
    onOpenSecurityDetails: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var selectedFilter by rememberSaveable { mutableStateOf(WifiListFilter.ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sheetTarget by remember { mutableStateOf<WifiClassificationTarget?>(null) }

    val assessment = state.assessment
    val allNetworks = remember(state.knownNetworks, assessment) {
        // Put the currently connected network first, then most recently observed
        state.knownNetworks.sortedWith(
            compareByDescending<WifiNetworkBaseline> {
                assessment.isConnectedToWifi && it.networkKey == assessment.networkKey
            }.thenByDescending { it.lastSeenMillis }
        )
    }

    val trustedCount = remember(allNetworks) {
        allNetworks.count { it.networkType == WifiNetworkType.TRUSTED_PERSONAL }
    }
    val publicCount = remember(allNetworks) {
        allNetworks.count { it.networkType == WifiNetworkType.PUBLIC }
    }
    val unknownCount = remember(allNetworks) {
        allNetworks.count { it.networkType == WifiNetworkType.UNKNOWN }
    }

    val filteredNetworks = remember(allNetworks, selectedFilter, searchQuery) {
        val q = searchQuery.trim()
        allNetworks.filter { net ->
            selectedFilter.matches(net.networkType) &&
                (q.isEmpty() || net.displayName.contains(q, ignoreCase = true) ||
                    net.knownSecurityTypes.any { it.contains(q, ignoreCase = true) })
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp)
                .testTag("saved_wifi_networks_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Hero Active Network Card
            item(key = "active_network_hero") {
                ActiveWifiHeroCard(
                    assessment = assessment,
                    onClassifyClick = {
                        if (assessment.isConnectedToWifi) {
                            sheetTarget = WifiClassificationTarget(
                                networkKey = assessment.networkKey,
                                displayName = assessment.displayName,
                                securityLabel = assessment.securityLabel,
                                riskScore = assessment.riskScore,
                                riskLevel = assessment.riskLevel,
                                currentType = assessment.networkType,
                                isCurrentlyConnected = true
                            )
                        }
                    },
                    onOpenDetails = onOpenSecurityDetails
                )
            }

            // 2. Summary Filter Tiles (All / Trusted / Public / Unknown)
            item(key = "summary_filter_strip") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryFilterTile(
                        label = "All",
                        count = allNetworks.size,
                        accent = MaterialTheme.colorScheme.secondary,
                        selected = selectedFilter == WifiListFilter.ALL,
                        testTag = "saved_wifi_filter_all",
                        onClick = { selectedFilter = WifiListFilter.ALL },
                        modifier = Modifier.weight(1f)
                    )
                    SummaryFilterTile(
                        label = "Trusted",
                        count = trustedCount,
                        accent = wifiNetworkTypeColor(WifiNetworkType.TRUSTED_PERSONAL),
                        selected = selectedFilter == WifiListFilter.TRUSTED,
                        testTag = "saved_wifi_filter_trusted",
                        onClick = { selectedFilter = WifiListFilter.TRUSTED },
                        modifier = Modifier.weight(1f)
                    )
                    SummaryFilterTile(
                        label = "Public",
                        count = publicCount,
                        accent = wifiNetworkTypeColor(WifiNetworkType.PUBLIC),
                        selected = selectedFilter == WifiListFilter.PUBLIC,
                        testTag = "saved_wifi_filter_public",
                        onClick = { selectedFilter = WifiListFilter.PUBLIC },
                        modifier = Modifier.weight(1f)
                    )
                    SummaryFilterTile(
                        label = "Unknown",
                        count = unknownCount,
                        accent = wifiNetworkTypeColor(WifiNetworkType.UNKNOWN),
                        selected = selectedFilter == WifiListFilter.UNKNOWN,
                        testTag = "saved_wifi_filter_unknown",
                        onClick = { selectedFilter = WifiListFilter.UNKNOWN },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 3. Search Bar (only when networks exist)
            if (allNetworks.isNotEmpty()) {
                item(key = "search_bar") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search saved networks") },
                        leadingIcon = {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.testTag("saved_wifi_search_clear")
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("saved_wifi_search_input")
                    )
                }
            }

            // 4. Section Header
            item(key = "section_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedFilter == WifiListFilter.ALL) {
                            "Saved Wi-Fi Networks"
                        } else {
                            "${selectedFilter.label} Networks"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${filteredNetworks.size}",
                        style = HanMonoStyles.Small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 5. Saved Network Cards or Empty State
            if (filteredNetworks.isEmpty()) {
                item(key = "empty_state") {
                    SavedWifiEmptyState(
                        hasAnySaved = allNetworks.isNotEmpty(),
                        onResetFilter = {
                            selectedFilter = WifiListFilter.ALL
                            searchQuery = ""
                        }
                    )
                }
            } else {
                items(
                    items = filteredNetworks,
                    key = { it.networkKey }
                ) { network ->
                    val isCurrent = assessment.isConnectedToWifi && network.networkKey == assessment.networkKey
                    val displayScore = if (isCurrent) assessment.riskScore else network.lastRiskScore
                    val displayRiskLevel = if (isCurrent) assessment.riskLevel else network.lastRiskLevel
                    val securityLabel = if (isCurrent) {
                        assessment.securityLabel
                    } else {
                        network.knownSecurityTypes.lastOrNull() ?: "Unknown"
                    }

                    SavedWifiNetworkCard(
                        network = network,
                        isCurrentlyConnected = isCurrent,
                        securityLabel = securityLabel,
                        riskScore = displayScore,
                        riskLevel = displayRiskLevel,
                        onClassifyClick = {
                            sheetTarget = WifiClassificationTarget(
                                networkKey = network.networkKey,
                                displayName = network.displayName,
                                securityLabel = securityLabel,
                                riskScore = displayScore,
                                riskLevel = displayRiskLevel,
                                currentType = network.networkType,
                                isCurrentlyConnected = isCurrent
                            )
                        },
                        onRemoveClick = if (!isCurrent) {
                            { onRemoveNetwork(network.networkKey) }
                        } else null
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }

    sheetTarget?.let { target ->
        WifiClassificationBottomSheet(
            target = target,
            onConfirm = { newType ->
                onClassifyNetwork(target.networkKey, target.displayName, newType)
                sheetTarget = null
            },
            onDismiss = { sheetTarget = null }
        )
    }
}

@Composable
private fun ActiveWifiHeroCard(
    assessment: WifiSecurityAssessment,
    onClassifyClick: () -> Unit,
    onOpenDetails: () -> Unit
) {
    val accent = wifiRiskColor(assessment.riskLevel)
    val surfaceTop = MaterialTheme.colorScheme.surfaceContainerLow
    val surfaceBottom = MaterialTheme.colorScheme.surfaceContainerLowest

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            color = if (assessment.isConnectedToWifi) accent.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .drawBehind {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = if (assessment.isConnectedToWifi) {
                            listOf(accent.copy(alpha = 0.12f), surfaceTop, surfaceBottom)
                        } else {
                            listOf(surfaceTop, surfaceBottom)
                        },
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
            }
            .testTag("saved_wifi_hero_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!assessment.isConnectedToWifi) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WifiOff,
                            contentDescription = "Wi-Fi disconnected",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "No Active Wi-Fi",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Connect to classify and score live",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    RiskScoreRing(
                        score = assessment.riskScore,
                        accent = accent
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(HanThemeExtras.semanticColors.success)
                            )
                            Text(
                                text = "Connected",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = HanThemeExtras.semanticColors.success
                            )
                        }
                        Text(
                            text = assessment.displayName,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WifiClassificationBadge(type = assessment.networkType)
                            WifiRiskBadge(level = assessment.riskLevel)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onClassifyClick,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("saved_wifi_classify_current_button")
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Classify Network", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenDetails,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("saved_wifi_open_details_button")
                    ) {
                        Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Details", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun RiskScoreRing(
    score: Int?,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val targetSweep = ((score ?: 0).coerceIn(0, 100) / 100f) * 360f
    val animatedSweep by animateFloatAsState(
        targetValue = if (score != null) targetSweep else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "risk_score_ring_sweep"
    )
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)

    Box(
        modifier = modifier.size(74.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 7.dp.toPx()
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (animatedSweep > 0f) {
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = score?.toString() ?: "--",
                style = HanMonoStyles.Large.copy(fontWeight = FontWeight.Bold),
                color = if (score != null) accent else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "RISK",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SummaryFilterTile(
    label: String,
    count: Int,
    accent: Color,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.14f)
        else MaterialTheme.colorScheme.surfaceContainerLowest,
        animationSpec = tween(150),
        label = "summary_tile_bg"
    )
    val border by animateColorAsState(
        targetValue = if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(150),
        label = "summary_tile_border"
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, border),
        modifier = modifier
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = count.toString(),
                style = HanMonoStyles.Medium.copy(fontWeight = FontWeight.Bold),
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SavedWifiNetworkCard(
    network: WifiNetworkBaseline,
    isCurrentlyConnected: Boolean,
    securityLabel: String,
    riskScore: Int?,
    riskLevel: WifiRiskLevel,
    onClassifyClick: () -> Unit,
    onRemoveClick: (() -> Unit)?
) {
    val typeAccent = wifiNetworkTypeColor(network.networkType)
    val riskAccent = wifiRiskColor(riskLevel)
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = 1.dp,
            color = if (isCurrentlyConnected) typeAccent.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClassifyClick)
            .testTag("saved_wifi_card_${network.networkKey}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(typeAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = wifiNetworkTypeIcon(network.networkType),
                        contentDescription = network.networkType.label,
                        tint = typeAccent,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = network.displayName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isCurrentlyConnected) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(HanThemeExtras.semanticColors.success)
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WifiClassificationBadge(type = network.networkType)
                        Text(
                            text = securityLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = riskScore?.let { "$it/100" } ?: "--",
                        style = HanMonoStyles.Medium.copy(fontWeight = FontWeight.Bold),
                        color = riskAccent
                    )
                    Text(
                        text = riskLevel.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = riskAccent,
                        maxLines = 1
                    )
                }
            }

            // Sleek horizontal risk bar
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
            ) {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(color = trackColor, cornerRadius = radius)
                val fraction = ((riskScore ?: 0).coerceIn(0, 100)) / 100f
                if (fraction > 0f && riskScore != null) {
                    drawRoundRect(
                        color = riskAccent,
                        size = Size(width = size.width * fraction, height = size.height),
                        cornerRadius = radius
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (network.lastSeenMillis > 0L) {
                        formatTimestamp(network.lastSeenMillis)
                    } else {
                        "Saved locally"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Tap to classify",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (onRemoveClick != null) {
                        IconButton(
                            onClick = onRemoveClick,
                            modifier = Modifier.testTag("saved_wifi_remove_${network.networkKey}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Remove saved network",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedWifiEmptyState(
    hasAnySaved: Boolean,
    onResetFilter: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("saved_wifi_empty_state")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Wifi,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = if (hasAnySaved) "No Matching Networks" else "No Saved Wi-Fi Networks",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (hasAnySaved) {
                    "Try clearing your filter or search."
                } else {
                    "Networks you connect to are scored and listed locally."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (hasAnySaved) {
                OutlinedButton(
                    onClick = onResetFilter,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Show All")
                }
            }
        }
    }
}
