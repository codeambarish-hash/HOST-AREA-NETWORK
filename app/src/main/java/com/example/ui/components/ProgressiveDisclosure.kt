package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.HanMonoStyles

/**
 * Shared design tokens for HAN's Progressive Disclosure system (Phase 12).
 * Single source of truth for spacing, corner radii, sizing, and animation cadence.
 */
object HanDisclosureTokens {
    const val EXPAND_DURATION_MS = 180
    const val COLLAPSE_DURATION_MS = 150
    val CardRadius: Dp = 16.dp
    val PanelRadius: Dp = 12.dp
    val CardPadding: Dp = 16.dp
    val RowVerticalPadding: Dp = 10.dp
    val MinTouchHeight: Dp = 48.dp
    val ChevronSize: Dp = 20.dp
    val LeadingIconSize: Dp = 20.dp
    val ItemSpacing: Dp = 10.dp

    fun expandTransition() =
        expandVertically(animationSpec = tween(EXPAND_DURATION_MS, easing = FastOutSlowInEasing)) +
            fadeIn(animationSpec = tween(EXPAND_DURATION_MS, easing = FastOutSlowInEasing))

    fun collapseTransition() =
        shrinkVertically(animationSpec = tween(COLLAPSE_DURATION_MS, easing = FastOutSlowInEasing)) +
            fadeOut(animationSpec = tween(COLLAPSE_DURATION_MS, easing = FastOutSlowInEasing))
}

/**
 * Primary reusable progressive-disclosure card.
 * Default state is strictly collapsed: displays title, optional value/status, and a rotating chevron.
 * Secondary technical metadata and actions are revealed smoothly on tap.
 */
@Composable
fun ExpandableInfoCard(
    title: String,
    modifier: Modifier = Modifier,
    valueText: String? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = MaterialTheme.colorScheme.secondary,
    trailingBadge: (@Composable () -> Unit)? = null,
    initiallyExpanded: Boolean = false,
    headerTestTag: String? = null,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    ExpandableInfoCard(
        title = title,
        expanded = expanded,
        onToggle = { expanded = !expanded },
        modifier = modifier,
        valueText = valueText,
        valueColor = valueColor,
        leadingIcon = leadingIcon,
        leadingIconTint = leadingIconTint,
        trailingBadge = trailingBadge,
        headerTestTag = headerTestTag,
        borderColor = borderColor,
        containerColor = containerColor,
        content = content
    )
}

/**
 * Controlled overload for [ExpandableInfoCard] when parent state coordinates expansion
 * (e.g., single-open accordions or external reset).
 */
@Composable
fun ExpandableInfoCard(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    valueText: String? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = MaterialTheme.colorScheme.secondary,
    trailingBadge: (@Composable () -> Unit)? = null,
    headerTestTag: String? = null,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    content: @Composable ColumnScope.() -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(HanDisclosureTokens.EXPAND_DURATION_MS, easing = FastOutSlowInEasing),
        label = "expandable_card_chevron"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HanDisclosureTokens.CardRadius),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HanDisclosureTokens.MinTouchHeight)
                    .then(if (headerTestTag != null) Modifier.testTag(headerTestTag) else Modifier)
                    .semantics {
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    }
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = HanDisclosureTokens.CardPadding, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = leadingIconTint,
                        modifier = Modifier.size(HanDisclosureTokens.LeadingIconSize)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (valueText != null) {
                    Text(
                        text = valueText,
                        style = HanMonoStyles.Small,
                        color = valueColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                trailingBadge?.invoke()
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(HanDisclosureTokens.ChevronSize)
                        .rotate(chevronRotation)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = HanDisclosureTokens.expandTransition(),
                exit = HanDisclosureTokens.collapseTransition()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = HanDisclosureTokens.CardPadding,
                            end = HanDisclosureTokens.CardPadding,
                            bottom = HanDisclosureTokens.CardPadding
                        ),
                    verticalArrangement = Arrangement.spacedBy(HanDisclosureTokens.ItemSpacing)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    content()
                }
            }
        }
    }
}

/**
 * Compact collapsible row intended inside cards (e.g., Wi-Fi & Cellular rows on the Dashboard).
 * Default state shows only title, concise primary value, optional visual meter, and chevron.
 */
@Composable
fun ExpandableRow(
    title: String,
    valueText: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = MaterialTheme.colorScheme.secondary,
    trailingBadge: (@Composable () -> Unit)? = null,
    alwaysVisibleBottom: (@Composable () -> Unit)? = null,
    initiallyExpanded: Boolean = false,
    testTag: String? = null,
    expandedContent: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(HanDisclosureTokens.EXPAND_DURATION_MS, easing = FastOutSlowInEasing),
        label = "expandable_row_chevron"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(HanDisclosureTokens.PanelRadius))
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .semantics {
                stateDescription = if (expanded) "Expanded" else "Collapsed"
            }
            .clickable(role = Role.Button) { expanded = !expanded }
            .padding(vertical = HanDisclosureTokens.RowVerticalPadding, horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = leadingIconTint,
                    modifier = Modifier.size(HanDisclosureTokens.LeadingIconSize)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            trailingBadge?.invoke()
            Text(
                text = valueText,
                style = HanMonoStyles.Medium,
                color = valueColor,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(HanDisclosureTokens.ChevronSize)
                    .rotate(chevronRotation)
            )
        }

        alwaysVisibleBottom?.invoke()

        AnimatedVisibility(
            visible = expanded,
            enter = HanDisclosureTokens.expandTransition(),
            exit = HanDisclosureTokens.collapseTransition()
        ) {
            DetailPanel(content = expandedContent)
        }
    }
}

/**
 * Lightweight collapsible section for grouping secondary cards or controls (e.g., Settings categories).
 */
@Composable
fun ExpandableSection(
    title: String,
    modifier: Modifier = Modifier,
    summaryText: String? = null,
    initiallyExpanded: Boolean = false,
    testTag: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    ExpandableInfoCard(
        title = title,
        valueText = summaryText,
        valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
        initiallyExpanded = initiallyExpanded,
        headerTestTag = testTag,
        modifier = modifier,
        content = content
    )
}

/**
 * Standardized surface container for secondary technical details revealed inside an expanded row or card.
 */
@Composable
fun DetailPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HanDisclosureTokens.PanelRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

/**
 * Compact setting item displaying category title + current value/status; reveals controls on tap.
 */
@Composable
fun CompactSettingItem(
    title: String,
    currentValue: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    initiallyExpanded: Boolean = false,
    testTag: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    ExpandableInfoCard(
        title = title,
        valueText = currentValue,
        valueColor = MaterialTheme.colorScheme.secondary,
        leadingIcon = leadingIcon,
        initiallyExpanded = initiallyExpanded,
        headerTestTag = testTag,
        modifier = modifier,
        content = content
    )
}

/**
 * Minimal dot + short label status indicator shared across collapsed headers.
 */
@Composable
fun InlineStatusIndicator(
    label: String,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * Minimal key/value detail row used inside expanded [DetailPanel] views.
 */
@Composable
fun CompactDetailRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = HanMonoStyles.Small,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Helper spacer for consistent inline button spacing inside disclosure cards.
 */
@Composable
fun DisclosureGap() {
    Spacer(modifier = Modifier.width(6.dp))
}
