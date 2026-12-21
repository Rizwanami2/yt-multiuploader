package com.ytmultiuploader.app.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ==============================================================================
// Studio Obsidian (Dark Mode) — Creator-Pro Aesthetic
// ==============================================================================
val ObsidianCanvas = Color(0xFF09090B)
val ObsidianSurface = Color(0xFF121217)
val ObsidianSurfaceRaised = Color(0xFF18181F)
val ObsidianSurfaceInput = Color(0xFF1D1D26)
val ObsidianBorder = Color(0x17FFFFFF) // Subtle 9% hairline glass border
val ObsidianBorderStrong = Color(0x28FFFFFF)
val ObsidianTextPrimary = Color(0xFFF6F7FB)
val ObsidianTextMuted = Color(0xFF9CA3B5)

// ==============================================================================
// Porcelain Studio (Light Mode)
// ==============================================================================
val PorcelainCanvas = Color(0xFFF4F5F9)
val PorcelainSurface = Color(0xFFFFFFFF)
val PorcelainSurfaceRaised = Color(0xFFF0F2F7)
val PorcelainSurfaceInput = Color(0xFFF5F7FB)
val PorcelainBorder = Color(0xFFE4E7EE)
val PorcelainBorderStrong = Color(0xFFD0D5E0)
val PorcelainTextPrimary = Color(0xFF0E1117)
val PorcelainTextMuted = Color(0xFF5C6478)

// ==============================================================================
// Electric Creator Brand Accents & Gradients
// ==============================================================================
val BrandCrimsonDark = Color(0xFFFF4D42)
val BrandCoralDark = Color(0xFFFF7A59)
val BrandOnCrimsonDark = Color(0xFFFFFFFF)
val BrandCrimsonContainerDark = Color(0xFF331414)
val BrandOnCrimsonContainerDark = Color(0xFFFFC5BF)

val BrandCrimsonLight = Color(0xFFE11D38)
val BrandCoralLight = Color(0xFFFF5238)
val BrandOnCrimsonLight = Color(0xFFFFFFFF)
val BrandCrimsonContainerLight = Color(0xFFFFE7EA)
val BrandOnCrimsonContainerLight = Color(0xFF5B0714)

val BrandSecondaryDark = Color(0xFFA8B3C7)
val BrandSecondaryLight = Color(0xFF475467)

// ==============================================================================
// Semantic Telemetry Accents
// ==============================================================================
val StatusEmerald = Color(0xFF10B981)
val StatusAmber = Color(0xFFF59E0B)
val StatusSky = Color(0xFF38BDF8)
val StatusRose = Color(0xFFF43F5E)
val StatusViolet = Color(0xFFA78BFA)

// Legacy alias kept for compatibility across screens
val StatusBlue = StatusSky

val BrandGradientDark = Brush.horizontalGradient(listOf(BrandCrimsonDark, BrandCoralDark))
val BrandGradientLight = Brush.horizontalGradient(listOf(BrandCrimsonLight, BrandCoralLight))
val ActiveProgressGradient = Brush.horizontalGradient(listOf(StatusSky, Color(0xFF818CF8)))
val SuccessProgressGradient = Brush.horizontalGradient(listOf(Color(0xFF059669), StatusEmerald))
val WarningProgressGradient = Brush.horizontalGradient(listOf(Color(0xFFD97706), StatusAmber))
val ErrorProgressGradient = Brush.horizontalGradient(listOf(Color(0xFFDC2626), StatusRose))
