package com.bluey.companion.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object BlueyColors {
    val Void = Color(0xFF060913)
    val Surface = Color(0xFF0D1424)
    val SurfaceElevated = Color(0xFF131D33)
    val Hairline = Color(0xFF213152)
    val Cyan = Color(0xFF38BDF8)
    val CyanDim = Color(0xFF0C2A44)
    val Violet = Color(0xFFA78BFA)
    val VioletDim = Color(0xFF231842)
    val Emerald = Color(0xFF22C55E)
    val EmeraldDim = Color(0xFF0D2B1D)
    val Amber = Color(0xFFF59E0B)
    val AmberDim = Color(0xFF302109)
    val Crimson = Color(0xFFEF4444)
    val CrimsonDim = Color(0xFF351218)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

private val BlueyDarkScheme = darkColorScheme(
    primary = BlueyColors.Cyan,
    onPrimary = Color(0xFF04131D),
    secondary = BlueyColors.Violet,
    onSecondary = Color(0xFF140A29),
    tertiary = BlueyColors.Emerald,
    background = BlueyColors.Void,
    onBackground = BlueyColors.TextPrimary,
    surface = BlueyColors.Surface,
    onSurface = BlueyColors.TextPrimary,
    surfaceVariant = BlueyColors.SurfaceElevated,
    onSurfaceVariant = BlueyColors.TextSecondary,
    outline = BlueyColors.Hairline,
    error = BlueyColors.Crimson,
    onError = Color.White
)

@Composable
fun BlueyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BlueyDarkScheme,
        content = content
    )
}