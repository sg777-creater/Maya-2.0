package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val MayaDarkColorScheme = darkColorScheme(
    primary = SaffronGold,
    onPrimary = ObsidianBg,
    primaryContainer = Color(0xFF3A2914),
    onPrimaryContainer = Color(0xFFFFDDA3),
    secondary = MintTeal,
    onSecondary = ObsidianBg,
    secondaryContainer = Color(0xFF10332A),
    onSecondaryContainer = Color(0xFF8EF4D4),
    tertiary = CoralGlow,
    onTertiary = ObsidianBg,
    tertiaryContainer = Color(0xFF3D1F18),
    onTertiaryContainer = CoralSoft,
    background = ObsidianBg,
    onBackground = WarmIvoryText,
    surface = ObsidianSurface,
    onSurface = WarmIvoryText,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = WarmMutedText,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = ObsidianElevated,
    surfaceContainerHighest = Color(0xFF2B3042),
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF232736),
    error = CrimsonStop,
    onError = Color.White,
    errorContainer = Color(0xFF42161D),
    onErrorContainer = Color(0xFFFFB4BC),
)

private val MayaLightColorScheme = lightColorScheme(
    primary = SaffronDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5D0),
    onPrimaryContainer = Color(0xFF4A1D03),
    secondary = MintDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFF7E9),
    onSecondaryContainer = Color(0xFF003828),
    tertiary = Color(0xFFD94F30),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDBD2),
    onTertiaryContainer = Color(0xFF4B1206),
    background = SandBg,
    onBackground = CharcoalInk,
    surface = SandSurface,
    onSurface = CharcoalInk,
    surfaceVariant = SandCard,
    onSurfaceVariant = StoneMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = SandBg,
    surfaceContainer = SandCard,
    surfaceContainerHigh = SandElevated,
    surfaceContainerHighest = Color(0xFFDDD4C6),
    outline = SandBorder,
    outlineVariant = Color(0xFFE6DDD0),
    error = CrimsonDeep,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD9),
    onErrorContainer = Color(0xFF410008),
)

val MayaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun MayaTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) MayaDarkColorScheme else MayaLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MayaTypography,
        shapes = MayaShapes,
        content = content,
    )
}
