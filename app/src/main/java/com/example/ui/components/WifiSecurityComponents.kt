package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.security.WifiNetworkType
import com.example.security.WifiRiskLevel
import com.example.security.WifiSecurityAssessment
import com.example.ui.theme.HanThemeExtras

@Composable
fun wifiRiskColor(level: WifiRiskLevel): Color {
    val semantic = HanThemeExtras.semanticColors
    return when (level) {
        WifiRiskLevel.LOW -> semantic.success
        WifiRiskLevel.MODERATE -> MaterialTheme.colorScheme.secondary
        WifiRiskLevel.ELEVATED -> semantic.warning
        WifiRiskLevel.HIGH, WifiRiskLevel.CRITICAL -> semantic.error
        WifiRiskLevel.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

fun wifiRiskIcon(level: WifiRiskLevel): ImageVector = when (level) {
    WifiRiskLevel.LOW -> Icons.Filled.GppGood
    WifiRiskLevel.MODERATE, WifiRiskLevel.ELEVATED -> Icons.Filled.Shield
    WifiRiskLevel.HIGH, WifiRiskLevel.CRITICAL -> Icons.Filled.GppMaybe
    WifiRiskLevel.UNKNOWN -> Icons.Filled.Security
}

fun wifiNetworkTypeIcon(type: WifiNetworkType): ImageVector = when (type) {
    WifiNetworkType.TRUSTED_PERSONAL -> Icons.Filled.GppGood
    WifiNetworkType.PUBLIC -> Icons.Filled.Public
    WifiNetworkType.UNKNOWN -> Icons.Filled.Security
}

@Composable
fun wifiNetworkTypeColor(type: WifiNetworkType): Color {
    val semantic = HanThemeExtras.semanticColors
    return when (type) {
        WifiNetworkType.TRUSTED_PERSONAL -> semantic.success
        WifiNetworkType.PUBLIC -> semantic.warning
        WifiNetworkType.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

/**
 * Compact pill badge displaying a network ownership classification (Trusted / Public / Unknown).
 */
@Composable
fun WifiClassificationBadge(
    type: WifiNetworkType,
    modifier: Modifier = Modifier
) {
    val color = wifiNetworkTypeColor(type)
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Text(
            text = type.shortLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1
        )
    }
}

/**
 * Compact pill badge displaying a Phase 13 / 13.1 Wi-Fi risk classification.
 */
@Composable
fun WifiRiskBadge(
    level: WifiRiskLevel,
    modifier: Modifier = Modifier
) {
    val color = wifiRiskColor(level)
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Text(
            text = level.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1
        )
    }
}

/**
 * Minimal Progressive Disclosure summary card for OverviewScreen (Phase 13.1 Section 8).
 *
 * Default display:
 * - Wi-Fi Security
 * - Network Type (Trusted Network / Public Wi-Fi / Unknown Wi-Fi)
 * - Risk Classification (Low Risk / Moderate Risk / etc.)
 * - [View Details]
 */
@Composable
fun WifiSecuritySummaryCard(
    assessment: WifiSecurityAssessment,
    onOpenDetails: () -> Unit,
    onClassifyClick: (() -> Unit)? = null,
    onOpenSavedNetworks: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accent = wifiRiskColor(assessment.riskLevel)
    val typeLabel = if (assessment.isConnectedToWifi) assessment.networkType.label else "Not Connected"
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = 1.dp,
            color = if (assessment.riskLevel.isHighOrCritical) accent.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetails)
            .testTag("wifi_security_summary_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (assessment.isConnectedToWifi) {
                            wifiNetworkTypeIcon(assessment.networkType)
                        } else {
                            Icons.Filled.Security
                        },
                        contentDescription = "Wi-Fi Security",
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Wi-Fi Security",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                WifiRiskBadge(level = assessment.riskLevel)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = typeLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                TextButton(
                    onClick = onOpenDetails,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("wifi_security_view_details_button")
                ) {
                    Text(
                        text = "View Details",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (onOpenSavedNetworks != null || (onClassifyClick != null && assessment.isConnectedToWifi)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onClassifyClick != null && assessment.isConnectedToWifi) {
                        TextButton(
                            onClick = onClassifyClick,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("wifi_summary_classify_button")
                        ) {
                            Text("Classify", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (onOpenSavedNetworks != null) {
                        TextButton(
                            onClick = onOpenSavedNetworks,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("wifi_summary_saved_networks_button")
                        ) {
                            Text("Saved Networks", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}
