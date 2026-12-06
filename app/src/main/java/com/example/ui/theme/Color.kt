package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Reference-inspired refined monochrome tokens
val LightBackground = Color(0xFFF4F4F5)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFEFEFF1)
val LightSurfaceElevated = Color(0xFFFFFFFF)
val LightPrimary = Color(0xFF141416)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightSecondary = Color(0xFF3F3F46)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightTextPrimary = Color(0xFF111113)
val LightTextSecondary = Color(0xFF6B6B74)
val LightOutline = Color(0xFFE4E4E7)
val LightOutlineStrong = Color(0xFFD0D0D6)
val LightError = Color(0xFF27272A)
val LightErrorContainer = Color(0xFFE4E4E7)

val DarkBackground = Color(0xFF121213)
val DarkSurface = Color(0xFF161618)
val DarkSurfaceVariant = Color(0xFF1C1C1F)
val DarkSurfaceElevated = Color(0xFF232326)
val DarkPrimary = Color(0xFFF5F5F7)
val DarkOnPrimary = Color(0xFF121213)
val DarkSecondary = Color(0xFFD4D4D8)
val DarkOnSecondary = Color(0xFF161618)
val DarkTextPrimary = Color(0xFFF4F4F6)
val DarkTextSecondary = Color(0xFF94949D)
val DarkOutline = Color(0xFF242427)
val DarkOutlineStrong = Color(0xFF343439)
val DarkError = Color(0xFFE4E4E7)
val DarkErrorContainer = Color(0xFF27272B)

// Exact surface tokens matching the reference workspace screenshots
data class OpenHarnexColors(
    val outerShell: Color,
    val mainFrame: Color,
    val cardSurface: Color,
    val composerDockStrip: Color,
    val composerCard: Color,
    val popoverSurface: Color,
    val activePill: Color,
    val recessedTrack: Color,
    val recessedThumb: Color,
    val hairline: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val dotMatrixTint: Color,
    val statusConnectedBg: Color,
    val statusConnectedFg: Color,
    val statusErrorBg: Color,
    val statusErrorFg: Color
)

val DarkOpenHarnexColors = OpenHarnexColors(
    outerShell = Color(0xFF121213),
    mainFrame = Color(0xFF161618),
    cardSurface = Color(0xFF1C1C1F),
    composerDockStrip = Color(0xFF1B1B1E),
    composerCard = Color(0xFF232326),
    popoverSurface = Color(0xFF232326),
    activePill = Color(0xFF26262A),
    recessedTrack = Color(0xFF17171A),
    recessedThumb = Color(0xFF343439),
    hairline = Color(0xFF242427),
    borderStrong = Color(0xFF343439),
    textPrimary = Color(0xFFF4F4F6),
    textMuted = Color(0xFF8E8E96),
    dotMatrixTint = Color(0xFFE4E4E7),
    statusConnectedBg = Color(0xFF162C22),
    statusConnectedFg = Color(0xFF6EE7B7),
    statusErrorBg = Color(0xFF2D1A1C),
    statusErrorFg = Color(0xFFFCA5A5)
)

val LightOpenHarnexColors = OpenHarnexColors(
    outerShell = Color(0xFFF3F3F5),
    mainFrame = Color(0xFFFFFFFF),
    cardSurface = Color(0xFFF8F8FA),
    composerDockStrip = Color(0xFFF1F1F4),
    composerCard = Color(0xFFFFFFFF),
    popoverSurface = Color(0xFFFFFFFF),
    activePill = Color(0xFFEBEBEF),
    recessedTrack = Color(0xFFE8E8EC),
    recessedThumb = Color(0xFF18181B),
    hairline = Color(0xFFE4E4E8),
    borderStrong = Color(0xFFCFCFD6),
    textPrimary = Color(0xFF111113),
    textMuted = Color(0xFF6B6B74),
    dotMatrixTint = Color(0xFF27272A),
    statusConnectedBg = Color(0xFFE6F4EC),
    statusConnectedFg = Color(0xFF166534),
    statusErrorBg = Color(0xFFFCECEC),
    statusErrorFg = Color(0xFF991B1B)
)
