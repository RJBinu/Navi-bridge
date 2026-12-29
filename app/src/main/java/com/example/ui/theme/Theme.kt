package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val NavBridgeDarkColorScheme = darkColorScheme(
    primary = SignalEmerald,
    onPrimary = SignalEmeraldDark,
    primaryContainer = SignalEmeraldContainer,
    onPrimaryContainer = SignalEmeraldOnContainer,
    secondary = TelemetryCyan,
    onSecondary = Color(0xFF002029),
    secondaryContainer = TelemetryCyanContainer,
    onSecondaryContainer = TelemetryCyanOnContainer,
    tertiary = CautionAmber,
    onTertiary = Color(0xFF2B1900),
    tertiaryContainer = CautionAmberContainer,
    onTertiaryContainer = CautionAmberOnContainer,
    error = AlertCoral,
    onError = Color(0xFF420608),
    errorContainer = AlertCoralContainer,
    onErrorContainer = AlertCoralOnContainer,
    background = ObsidianBackground,
    onBackground = CockpitTextPrimary,
    surface = CockpitSurface,
    onSurface = CockpitTextPrimary,
    surfaceVariant = CockpitSurfaceVariant,
    onSurfaceVariant = CockpitTextSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = CockpitSurface,
    surfaceContainer = CockpitSurfaceVariant,
    surfaceContainerHigh = CockpitSurfaceHigh,
    surfaceContainerHighest = Color(0xFF253545),
    outline = CockpitOutline,
    outlineVariant = CockpitOutlineVariant
)

private val NavBridgeLightColorScheme = lightColorScheme(
    primary = LightEmerald,
    onPrimary = Color.White,
    primaryContainer = LightEmeraldContainer,
    onPrimaryContainer = LightEmeraldOnContainer,
    secondary = LightCyan,
    onSecondary = Color.White,
    secondaryContainer = LightCyanContainer,
    onSecondaryContainer = LightCyanOnContainer,
    tertiary = LightAmber,
    onTertiary = Color.White,
    tertiaryContainer = LightAmberContainer,
    onTertiaryContainer = LightAmberOnContainer,
    error = LightCoral,
    onError = Color.White,
    errorContainer = LightCoralContainer,
    onErrorContainer = LightCoralOnContainer,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = Color(0xFFF8FBFA),
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFE0E9E6),
    surfaceContainerHighest = Color(0xFFD5E1DD),
    outline = LightOutline,
    outlineVariant = LightOutlineVariant
)

val NavBridgeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NavBridgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) NavBridgeDarkColorScheme else NavBridgeLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NavBridgeTypography,
        shapes = NavBridgeShapes,
        content = content
    )
}
