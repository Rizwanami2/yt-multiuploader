package com.ytmultiuploader.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class StudioTokens(
    val isDark: Boolean,
    val cardBorder: Color,
    val cardBorderStrong: Color,
    val inputSurface: Color,
    val dockSurface: Color,
    val brandGradient: Brush,
    val brandStart: Color,
    val brandEnd: Color
)

private val DarkStudioTokens = StudioTokens(
    isDark = true,
    cardBorder = ObsidianBorder,
    cardBorderStrong = ObsidianBorderStrong,
    inputSurface = ObsidianSurfaceInput,
    dockSurface = Color(0xEC14141B),
    brandGradient = BrandGradientDark,
    brandStart = BrandCrimsonDark,
    brandEnd = BrandCoralDark
)

private val LightStudioTokens = StudioTokens(
    isDark = false,
    cardBorder = PorcelainBorder,
    cardBorderStrong = PorcelainBorderStrong,
    inputSurface = PorcelainSurfaceInput,
    dockSurface = Color(0xF5FFFFFF),
    brandGradient = BrandGradientLight,
    brandStart = BrandCrimsonLight,
    brandEnd = BrandCoralLight
)

val LocalStudioTokens = staticCompositionLocalOf { DarkStudioTokens }

object StudioTheme {
    val tokens: StudioTokens
        @Composable get() = LocalStudioTokens.current
}

private val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val DarkColorScheme = darkColorScheme(
    primary = BrandCrimsonDark,
    onPrimary = BrandOnCrimsonDark,
    primaryContainer = BrandCrimsonContainerDark,
    onPrimaryContainer = BrandOnCrimsonContainerDark,
    secondary = BrandSecondaryDark,
    secondaryContainer = ObsidianSurfaceRaised,
    onSecondaryContainer = ObsidianTextPrimary,
    tertiary = StatusSky,
    background = ObsidianCanvas,
    onBackground = ObsidianTextPrimary,
    surface = ObsidianCanvas,
    onSurface = ObsidianTextPrimary,
    surfaceVariant = ObsidianSurfaceRaised,
    onSurfaceVariant = ObsidianTextMuted,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceRaised,
    surfaceContainerHighest = ObsidianSurfaceInput,
    outline = ObsidianBorderStrong,
    outlineVariant = ObsidianBorder,
    error = StatusRose,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = BrandCrimsonLight,
    onPrimary = BrandOnCrimsonLight,
    primaryContainer = BrandCrimsonContainerLight,
    onPrimaryContainer = BrandOnCrimsonContainerLight,
    secondary = BrandSecondaryLight,
    secondaryContainer = PorcelainSurfaceRaised,
    onSecondaryContainer = PorcelainTextPrimary,
    tertiary = Color(0xFF0284C7),
    background = PorcelainCanvas,
    onBackground = PorcelainTextPrimary,
    surface = PorcelainCanvas,
    onSurface = PorcelainTextPrimary,
    surfaceVariant = PorcelainSurfaceRaised,
    onSurfaceVariant = PorcelainTextMuted,
    surfaceContainerLowest = PorcelainCanvas,
    surfaceContainerLow = PorcelainSurface,
    surfaceContainer = PorcelainSurface,
    surfaceContainerHigh = PorcelainSurfaceRaised,
    surfaceContainerHighest = PorcelainSurfaceInput,
    outline = PorcelainBorderStrong,
    outlineVariant = PorcelainBorder,
    error = StatusRose,
    onError = Color.White
)

@Composable
fun YTMultiUploaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val tokens = if (darkTheme) DarkStudioTokens else LightStudioTokens
    CompositionLocalProvider(LocalStudioTokens provides tokens) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            typography = Typography,
            shapes = StudioShapes,
            content = content
        )
    }
}
