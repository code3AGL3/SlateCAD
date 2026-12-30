package com.s25cad.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object CadColors {
    val VoidBlack = Color(0xFF000000)         // AMOLED True Black drafting canvas
    val SurfaceDark = Color(0xFF0C1016)       // Floating toolbars / sheets
    val SurfaceElevated = Color(0xFF141B24)   // Chips / dialogs / active pills
    val Hairline = Color(0xFF222D3B)          // Subtle dividers
    val GridMinor = Color(0xFF111822)
    val GridMajor = Color(0xFF1E2B3A)
    val AxisX = Color(0xFF8C3B3B)
    val AxisY = Color(0xFF3A7D56)
    val AccentCyan = Color(0xFF38BDF8)        // Active tool / selection highlight
    val AccentAmber = Color(0xFFF59E0B)       // Snap marker / warning
    val SnapEndpoint = Color(0xFF22C55E)      // Green square
    val SnapMidpoint = Color(0xFF38BDF8)      // Cyan triangle
    val SnapCenter = Color(0xFFF59E0B)        // Amber circle
    val SnapIntersection = Color(0xFFF43F5E)  // Rose X
    val SnapPerp = Color(0xFFA78BFA)          // Violet right-angle
    val Crosshair = Color(0xCC94A3B8)
    val RubberBand = Color(0xFF38BDF8)
    val TextPrimary = Color(0xFFEAF0F7)
    val TextSecondary = Color(0xFF8B9AB0)
    val Danger = Color(0xFFEF4444)
    val GripFill = Color(0xFF38BDF8)
    val GripBorder = Color(0xFF000000)
}

private val AmoledColorScheme = darkColorScheme(
    primary = CadColors.AccentCyan,
    onPrimary = Color(0xFF031826),
    secondary = CadColors.AccentAmber,
    onSecondary = Color(0xFF1F1200),
    background = CadColors.VoidBlack,
    onBackground = CadColors.TextPrimary,
    surface = CadColors.SurfaceDark,
    onSurface = CadColors.TextPrimary,
    surfaceVariant = CadColors.SurfaceElevated,
    onSurfaceVariant = CadColors.TextSecondary,
    outline = CadColors.Hairline,
    error = CadColors.Danger,
    onError = Color.White,
)

@Composable
fun S25CadTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AmoledColorScheme,
        content = content,
    )
}
