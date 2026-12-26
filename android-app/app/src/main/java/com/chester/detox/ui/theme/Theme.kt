package com.chester.detox.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Restrained monochrome OLED palette with a single warm terracotta signal accent.
 * Zero neon gradients, zero blue-purple dark-mode tint.
 */
object DetoxColors {
    val Bg = Color(0xFF0B0B0C)
    val PureBlack = Color(0xFF000000)
    val Surface = Color(0xFF141417)
    val SurfaceElevated = Color(0xFF1C1C20)
    val Hairline = Color(0xFF26262B)
    val Track = Color(0xFF232328)

    val Ink = Color(0xFFF5F4F0)
    val InkSecondary = Color(0xFFA0A0A8)
    val InkMuted = Color(0xFF66666E)
    val OnLight = Color(0xFF0B0B0C)

    // Single warm Braun-style signal accent for warnings, limit exceeded, emergency
    val Signal = Color(0xFFE85D3F)
    val SignalSoft = Color(0x22E85D3F)
    val SubtleActive = Color(0x1CF5F4F0)
}

private val DetoxDarkScheme = darkColorScheme(
    primary = DetoxColors.Ink,
    secondary = DetoxColors.InkSecondary,
    tertiary = DetoxColors.Signal,
    background = DetoxColors.Bg,
    surface = DetoxColors.Surface,
    onPrimary = DetoxColors.OnLight,
    onSecondary = DetoxColors.OnLight,
    onBackground = DetoxColors.Ink,
    onSurface = DetoxColors.Ink,
    error = DetoxColors.Signal
)

@Composable
fun ChesterDetoxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DetoxDarkScheme,
        content = content
    )
}
