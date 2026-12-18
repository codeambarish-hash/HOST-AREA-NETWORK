package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.HanMonoStyles
import com.example.ui.theme.HanThemeExtras
import com.example.widget.HanWidgetKind
import com.example.widget.HanWidgetPinHelper
import com.example.widget.PinRequestResult
import kotlin.math.cos
import kotlin.math.sin

/**
 * Reusable in-app Home Screen Widgets gallery letting users preview and pin all 4 native
 * Android widgets (Mini, Network Monitor, Speed Test, Speedometer) directly from HAN.
 */
@Composable
fun HomeScreenWidgetsCard(
    onShowFeedback: (String, FeedbackType) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pinSupported = remember(context) { HanWidgetPinHelper.isPinSupported(context) }
    var placedCounts by remember(context) { mutableStateOf(HanWidgetPinHelper.installedCountsMap(context)) }

    HanCard(modifier = modifier.testTag("home_screen_widgets_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Widgets,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Home Screen Widgets",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (pinSupported) {
                        "Tap Add to place any HAN widget directly on your home screen."
                    } else {
                        "Long-press your home screen → Widgets → HAN to add widgets."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HanWidgetKind.entries.forEach { kind ->
                WidgetOptionRow(
                    kind = kind,
                    installedCount = placedCounts[kind] ?: 0,
                    pinSupported = pinSupported,
                    onAddClick = {
                        when (HanWidgetPinHelper.requestPin(context, kind)) {
                            PinRequestResult.REQUESTED -> {
                                onShowFeedback("Add widget confirmed", FeedbackType.SUCCESS)
                                placedCounts = HanWidgetPinHelper.installedCountsMap(context)
                            }
                            PinRequestResult.UNSUPPORTED_LAUNCHER -> {
                                onShowFeedback("Add via home screen", FeedbackType.WARNING)
                            }
                            PinRequestResult.FAILED -> {
                                onShowFeedback("Unable to pin widget", FeedbackType.ERROR)
                            }
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreenWidgetsSheet(
    onDismiss: () -> Unit,
    onShowFeedback: (String, FeedbackType) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("home_screen_widgets_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HomeScreenWidgetsCard(onShowFeedback = onShowFeedback)
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Done")
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun WidgetOptionRow(
    kind: HanWidgetKind,
    installedCount: Int,
    pinSupported: Boolean,
    onAddClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("widget_option_${kind.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WidgetMiniPreview(kind = kind)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = kind.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (installedCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = HanThemeExtras.semanticColors.success.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "Added ($installedCount)",
                                style = MaterialTheme.typography.labelSmall,
                                color = HanThemeExtras.semanticColors.success,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = kind.sizeLabel,
                    style = HanMonoStyles.Small,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = kind.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onAddClick,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (pinSupported) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (pinSupported) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_widget_button_${kind.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.AddToHomeScreen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (pinSupported) "Add to Home" else "How to Add",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetMiniPreview(kind: HanWidgetKind) {
    val navyBg = Color(0xFF061B36)
    val navyBorder = Color(0xFF1F3E68)
    val cyan = Color(0xFF38BDF8)
    val green = Color(0xFF34D399)
    val pillBg = Color(0xFF0F2849)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = navyBg,
        border = BorderStroke(1.dp, navyBorder),
        modifier = Modifier.size(width = 76.dp, height = 64.dp)
    ) {
        when (kind) {
            HanWidgetKind.MINI -> {
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("HAN", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(green))
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(pillBg)
                    )
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(cyan.copy(alpha = 0.7f))
                    )
                }
            }
            HanWidgetKind.MONITOR -> {
                Column(
                    modifier = Modifier.padding(7.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(modifier = Modifier.width(28.dp).height(5.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.85f)))
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(green))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(4.dp)).background(pillBg))
                        Box(modifier = Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(4.dp)).background(pillBg))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.weight(1f).height(9.dp).clip(RoundedCornerShape(3.dp)).background(cyan.copy(alpha = 0.35f)))
                        Box(modifier = Modifier.width(18.dp).height(9.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF2563EB)))
                    }
                }
            }
            HanWidgetKind.SPEED_TEST -> {
                Column(
                    modifier = Modifier.padding(7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(5.dp)).background(pillBg))
                        Box(modifier = Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(5.dp)).background(pillBg))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.width(24.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.45f)))
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(13.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0xFF2563EB))
                        )
                    }
                }
            }
            HanWidgetKind.SPEEDOMETER -> {
                Canvas(modifier = Modifier.padding(6.dp).size(52.dp)) {
                    val stroke = 5.5f
                    val pad = 4f
                    val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                    val topLeft = Offset(pad, pad + 4f)
                    drawArc(
                        color = Color(0xFF1D3B63),
                        startAngle = 145f,
                        sweepAngle = 250f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = cyan,
                        startAngle = 145f,
                        sweepAngle = 165f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    val center = Offset(topLeft.x + arcSize.width / 2f, topLeft.y + arcSize.height / 2f)
                    val needleRad = Math.toRadians(310.0)
                    val r = arcSize.width * 0.36f
                    drawLine(
                        color = green,
                        start = center,
                        end = Offset(center.x + (r * cos(needleRad)).toFloat(), center.y + (r * sin(needleRad)).toFloat()),
                        strokeWidth = 3f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = cyan, radius = 3.2f, center = center)
                }
            }
        }
    }
}
