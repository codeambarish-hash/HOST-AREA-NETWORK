package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Light Palette — HAN Design System
val LightPrimary = Color(0xFF001D3F)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFF13325B)
val LightOnPrimaryContainer = Color(0xFFD6E3FF)
val LightSecondary = Color(0xFF0051D5)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFDBE1FF)
val LightOnSecondaryContainer = Color(0xFF00174B)
val LightTertiary = Color(0xFF301600)
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFFFDCC2)
val LightOnTertiaryContainer = Color(0xFF4C2700)
val LightError = Color(0xFFBA1A1A)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFFDAD6)
val LightOnErrorContainer = Color(0xFF93000A)
val LightBackground = Color(0xFFF8F9FF)
val LightOnBackground = Color(0xFF0B1C30)
val LightSurface = Color(0xFFF8F9FF)
val LightOnSurface = Color(0xFF0B1C30)
val LightSurfaceDim = Color(0xFFCBDBF5)
val LightSurfaceBright = Color(0xFFFFFFFF)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFEFF4FF)
val LightSurfaceContainer = Color(0xFFE5EEFF)
val LightSurfaceContainerHigh = Color(0xFFDCE9FF)
val LightSurfaceContainerHighest = Color(0xFFD3E4FE)
val LightSurfaceVariant = Color(0xFFE0E2EC)
val LightOnSurfaceVariant = Color(0xFF43474E)
val LightOutline = Color(0xFF74777F)
val LightOutlineVariant = Color(0xFFC4C6D0)
val LightInverseSurface = Color(0xFF213145)
val LightInverseOnSurface = Color(0xFFEAF1FF)
val LightInversePrimary = Color(0xFFACC7F9)

// Dark Palette — Deep Maritime Slate (never pure black)
val DarkPrimary = Color(0xFFACC7F9)
val DarkOnPrimary = Color(0xFF113059)
val DarkPrimaryContainer = Color(0xFF13325B)
val DarkOnPrimaryContainer = Color(0xFFD6E3FF)
val DarkSecondary = Color(0xFFB4C5FF)
val DarkOnSecondary = Color(0xFF002A78)
val DarkSecondaryContainer = Color(0xFF003EA8)
val DarkOnSecondaryContainer = Color(0xFFDBE1FF)
val DarkTertiary = Color(0xFFF9BA84)
val DarkOnTertiary = Color(0xFF4C2700)
val DarkTertiaryContainer = Color(0xFF4E2800)
val DarkOnTertiaryContainer = Color(0xFFFFDCC2)
val DarkError = Color(0xFFFFB4AB)
val DarkOnError = Color(0xFF690005)
val DarkErrorContainer = Color(0xFF93000A)
val DarkOnErrorContainer = Color(0xFFFFDAD6)
val DarkBackground = Color(0xFF031427)
val DarkOnBackground = Color(0xFFD3E4FE)
val DarkSurface = Color(0xFF031427)
val DarkOnSurface = Color(0xFFD3E4FE)
val DarkSurfaceDim = Color(0xFF000F21)
val DarkSurfaceBright = Color(0xFF2A3A4F)
val DarkSurfaceContainerLowest = Color(0xFF000F21)
val DarkSurfaceContainerLow = Color(0xFF0B1C30)
val DarkSurfaceContainer = Color(0xFF102034)
val DarkSurfaceContainerHigh = Color(0xFF1B2B3F)
val DarkSurfaceContainerHighest = Color(0xFF26364A)
val DarkSurfaceVariant = Color(0xFF43474E)
val DarkOnSurfaceVariant = Color(0xFFC4C6D0)
val DarkOutline = Color(0xFF8E9099)
val DarkOutlineVariant = Color(0xFF43474E)
val DarkInverseSurface = Color(0xFFD3E4FE)
val DarkInverseOnSurface = Color(0xFF213145)
val DarkInversePrimary = Color(0xFF445F8B)

@Immutable
data class HanSemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color
)

val LightHanSemanticColors = HanSemanticColors(
    success = Color(0xFF047857),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFECFDF5),
    onSuccessContainer = Color(0xFF065F46),
    warning = Color(0xFFB45309),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFFBEB),
    onWarningContainer = Color(0xFF92400E),
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer
)

val DarkHanSemanticColors = HanSemanticColors(
    success = Color(0xFF6EE7B7),
    onSuccess = Color(0xFF022C22),
    successContainer = Color(0xFF064E3B),
    onSuccessContainer = Color(0xFFD1FAE5),
    warning = Color(0xFFFCD34D),
    onWarning = Color(0xFF451A03),
    warningContainer = Color(0xFF78350F),
    onWarningContainer = Color(0xFFFEF3C7),
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer
)

val LocalHanSemanticColors = staticCompositionLocalOf { LightHanSemanticColors }

// Dynamic Island-Inspired In-App Network Pill Palette (high-contrast obsidian capsule)
val DynamicIslandBackground = Color(0xFF0A0C10)
val DynamicIslandSurface = Color(0xFF151922)
val DynamicIslandBorder = Color(0xFF283041)
val DynamicIslandOnSurface = Color(0xFFF4F7FC)
val DynamicIslandOnSurfaceMuted = Color(0xFF9BA6B8)
val DynamicIslandConnected = Color(0xFF22C55E)
val DynamicIslandDisconnected = Color(0xFFEF4444)
val DynamicIslandWeak = Color(0xFFF97316)
val DynamicIslandUnstable = Color(0xFFEAB308)
val DynamicIslandInactive = Color(0xFF94A3B8)

