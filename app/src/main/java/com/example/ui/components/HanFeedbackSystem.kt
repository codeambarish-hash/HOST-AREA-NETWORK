package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.HanThemeExtras
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * Semantic category for HAN's Global Minimalist Feedback System.
 */
enum class FeedbackType {
    SUCCESS,
    ERROR,
    WARNING,
    INFO,
    LOADING
}

/**
 * Immutable feedback payload rendered by [HanGlobalFeedbackHost].
 */
data class HanFeedbackMessage(
    val id: Long,
    val message: String,
    val type: FeedbackType = FeedbackType.INFO,
    val durationMillis: Long? = DEFAULT_DURATION_MS
) {
    companion object {
        const val DEFAULT_DURATION_MS = 2400L
        const val WARNING_DURATION_MS = 2800L
        const val ERROR_DURATION_MS = 3000L
    }
}

/**
 * Centralized notification manager shared across all HAN modules and screens.
 * Prevents stacking duplicate notifications and manages auto-dismiss vs active loading states.
 */
class HanFeedbackManager {
    private val idCounter = AtomicLong(1L)
    private val _currentFeedback = MutableStateFlow<HanFeedbackMessage?>(null)
    val currentFeedback: StateFlow<HanFeedbackMessage?> = _currentFeedback.asStateFlow()

    fun show(
        message: String,
        type: FeedbackType = FeedbackType.INFO,
        durationMillis: Long? = when (type) {
            FeedbackType.SUCCESS -> HanFeedbackMessage.DEFAULT_DURATION_MS
            FeedbackType.INFO -> HanFeedbackMessage.DEFAULT_DURATION_MS
            FeedbackType.WARNING -> HanFeedbackMessage.WARNING_DURATION_MS
            FeedbackType.ERROR -> HanFeedbackMessage.ERROR_DURATION_MS
            FeedbackType.LOADING -> null
        }
    ) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        val existing = _currentFeedback.value
        // Avoid stacking or flickering identical active notifications
        if (existing != null && existing.message == clean && existing.type == type) {
            return
        }
        _currentFeedback.value = HanFeedbackMessage(
            id = idCounter.incrementAndGet(),
            message = clean,
            type = type,
            durationMillis = durationMillis
        )
    }

    fun showSuccess(message: String) = show(message, FeedbackType.SUCCESS)
    fun showError(message: String) = show(message, FeedbackType.ERROR)
    fun showWarning(message: String) = show(message, FeedbackType.WARNING)
    fun showInfo(message: String) = show(message, FeedbackType.INFO)
    fun showLoading(message: String) = show(message, FeedbackType.LOADING, durationMillis = null)

    fun dismiss(id: Long? = null) {
        val current = _currentFeedback.value ?: return
        if (id == null || current.id == id) {
            _currentFeedback.value = null
        }
    }

    fun dismissLoadingIfActive() {
        val current = _currentFeedback.value
        if (current?.type == FeedbackType.LOADING) {
            _currentFeedback.value = null
        }
    }
}

/**
 * Single reusable global notification host used across the entire HAN application.
 * Displays compact, subtle icon + short message pills with consistent placement and animation.
 */
@Composable
fun HanGlobalFeedbackHost(
    feedback: HanFeedbackMessage?,
    onDismiss: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(feedback?.id) {
        val current = feedback ?: return@LaunchedEffect
        val duration = current.durationMillis ?: return@LaunchedEffect
        delay(duration)
        onDismiss(current.id)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = feedback != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 2 }
        ) {
            feedback?.let { item ->
                HanFeedbackPill(
                    feedback = item,
                    onClick = {
                        if (item.type != FeedbackType.LOADING) {
                            onDismiss(item.id)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun HanFeedbackPill(
    feedback: HanFeedbackMessage,
    onClick: () -> Unit
) {
    val semantic = HanThemeExtras.semanticColors
    val containerColor = when (feedback.type) {
        FeedbackType.SUCCESS -> semantic.successContainer
        FeedbackType.ERROR -> semantic.errorContainer
        FeedbackType.WARNING -> semantic.warningContainer
        FeedbackType.INFO, FeedbackType.LOADING -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when (feedback.type) {
        FeedbackType.SUCCESS -> semantic.onSuccessContainer
        FeedbackType.ERROR -> semantic.onErrorContainer
        FeedbackType.WARNING -> semantic.onWarningContainer
        FeedbackType.INFO, FeedbackType.LOADING -> MaterialTheme.colorScheme.onSurface
    }
    val accentColor = when (feedback.type) {
        FeedbackType.SUCCESS -> semantic.success
        FeedbackType.ERROR -> semantic.error
        FeedbackType.WARNING -> semantic.warning
        FeedbackType.INFO, FeedbackType.LOADING -> MaterialTheme.colorScheme.secondary
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        shadowElevation = 4.dp,
        modifier = Modifier
            .widthIn(max = 420.dp)
            .clickable(onClick = onClick)
            .testTag("han_global_feedback")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (feedback.type) {
                FeedbackType.LOADING -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = accentColor
                    )
                }
                FeedbackType.SUCCESS -> {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                FeedbackType.ERROR -> {
                    Icon(
                        imageVector = Icons.Filled.Error,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                FeedbackType.WARNING -> {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                FeedbackType.INFO -> {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = feedback.message,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
