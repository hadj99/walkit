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

private val LightColorScheme = lightColorScheme(
    primary = DeepPine,
    onPrimary = Color.White,
    primaryContainer = SoftMint,
    onPrimaryContainer = DeepPine,
    secondary = TrailEmerald,
    onSecondary = Color.White,
    secondaryContainer = SoftSageSurface,
    onSecondaryContainer = InkCharcoal,
    tertiary = SunlitAmber,
    onTertiary = Color.White,
    tertiaryContainer = SoftAmber,
    onTertiaryContainer = Color(0xFF4A2006),
    background = WarmAlabaster,
    onBackground = InkCharcoal,
    surface = CrispSurface,
    onSurface = InkCharcoal,
    surfaceVariant = SoftSageSurface,
    onSurfaceVariant = SlateSecondary,
    outline = MutedSageOutline,
    outlineVariant = Color(0xFFE2E8E1)
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkMintPrimary,
    onPrimary = DarkPineBg,
    primaryContainer = ForestPine,
    onPrimaryContainer = SoftMint,
    secondary = BrightMint,
    onSecondary = DarkPineBg,
    secondaryContainer = DarkPineCard,
    onSecondaryContainer = LightInk,
    tertiary = DarkAmberAccent,
    onTertiary = Color(0xFF3A1602),
    tertiaryContainer = Color(0xFF54280D),
    onTertiaryContainer = SoftAmber,
    background = DarkPineBg,
    onBackground = LightInk,
    surface = DarkPineSurface,
    onSurface = LightInk,
    surfaceVariant = DarkPineCard,
    onSurfaceVariant = MutedLightInk,
    outline = Color(0xFF2D4539),
    outlineVariant = Color(0xFF20342A)
)

val StrideShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun StrideMapTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = StrideTypography,
        shapes = StrideShapes,
        content = content
    )
}
