package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.security.WifiNetworkType
import com.example.security.WifiRiskLevel
import com.example.ui.theme.HanMonoStyles

/**
 * Target model passed into [WifiClassificationBottomSheet] so both the currently connected
 * network and any saved network card can reuse the exact same polished sheet.
 */
data class WifiClassificationTarget(
    val networkKey: String,
    val displayName: String,
    val securityLabel: String,
    val riskScore: Int?,
    val riskLevel: WifiRiskLevel,
    val currentType: WifiNetworkType,
    val isCurrentlyConnected: Boolean
)

/**
 * Modern Material 3 ModalBottomSheet allowing users to manually classify a Wi-Fi network
 * as Trusted, Public, or Unknown.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiClassificationBottomSheet(
    target: WifiClassificationTarget,
    onConfirm: (WifiNetworkType) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedType by remember(target.networkKey, target.currentType) {
        mutableStateOf(target.currentType)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier.testTag("wifi_classification_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet Header with target network summary
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Wifi,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (target.isCurrentlyConnected) "Classify Connected Wi-Fi" else "Classify Saved Wi-Fi",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${target.displayName} • ${target.securityLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = wifiRiskColor(target.riskLevel).copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, wifiRiskColor(target.riskLevel).copy(alpha = 0.35f))
                ) {
                    Text(
                        text = target.riskScore?.let { "$it/100" } ?: "--",
                        style = HanMonoStyles.Small.copy(fontWeight = FontWeight.SemiBold),
                        color = wifiRiskColor(target.riskLevel),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 3 Clear Classification Options
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ClassificationOptionCard(
                    type = WifiNetworkType.TRUSTED_PERSONAL,
                    title = "Trusted",
                    subtitle = "Home or personal network",
                    icon = Icons.Filled.GppGood,
                    selected = selectedType == WifiNetworkType.TRUSTED_PERSONAL,
                    testTag = "sheet_classify_option_trusted",
                    onClick = { selectedType = WifiNetworkType.TRUSTED_PERSONAL }
                )
                ClassificationOptionCard(
                    type = WifiNetworkType.PUBLIC,
                    title = "Public",
                    subtitle = "Shared hotspot or venue",
                    icon = Icons.Filled.Public,
                    selected = selectedType == WifiNetworkType.PUBLIC,
                    testTag = "sheet_classify_option_public",
                    onClick = { selectedType = WifiNetworkType.PUBLIC }
                )
                ClassificationOptionCard(
                    type = WifiNetworkType.UNKNOWN,
                    title = "Unknown",
                    subtitle = "Unclassified — review later",
                    icon = Icons.AutoMirrored.Filled.HelpOutline,
                    selected = selectedType == WifiNetworkType.UNKNOWN,
                    testTag = "sheet_classify_option_unknown",
                    onClick = { selectedType = WifiNetworkType.UNKNOWN }
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Primary Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("sheet_classify_cancel_button")
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onConfirm(selectedType) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 48.dp)
                        .testTag("sheet_classify_save_button")
                ) {
                    Text("Save Classification")
                }
            }
        }
    }
}

@Composable
private fun ClassificationOptionCard(
    type: WifiNetworkType,
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val accent = wifiNetworkTypeColor(type)
    val bgColor by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.12f)
        else MaterialTheme.colorScheme.surfaceContainerLowest,
        animationSpec = tween(160),
        label = "classify_option_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(160),
        label = "classify_option_border"
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = if (selected) 0.22f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            RadioButton(
                selected = selected,
                onClick = null,
                colors = RadioButtonDefaults.colors(
                    selectedColor = accent,
                    unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
            Spacer(modifier = Modifier.width(2.dp))
        }
    }
}
