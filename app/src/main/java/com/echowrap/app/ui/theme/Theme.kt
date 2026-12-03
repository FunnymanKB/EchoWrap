package com.echowrap.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object EchoColors {
    val BgDark = Color(0xFF0A0B10)
    val SurfaceCard = Color(0xFF141622)
    val SurfaceElevated = Color(0xFF1C1F30)
    val AccentGreen = Color(0xFF1DB954)
    val AccentMint = Color(0xFF34D399)
    val AccentCoral = Color(0xFFFF4D6D)
    val AccentViolet = Color(0xFF8B5CF6)
    val AccentAmber = Color(0xFFFBBF24)
    val AccentCyan = Color(0xFF22D3EE)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val BorderSubtle = Color(0xFF262A3E)
}

private val DarkScheme = darkColorScheme(
    primary = EchoColors.AccentGreen,
    onPrimary = Color(0xFF041209),
    secondary = EchoColors.AccentViolet,
    onSecondary = Color.White,
    tertiary = EchoColors.AccentCoral,
    background = EchoColors.BgDark,
    onBackground = EchoColors.TextPrimary,
    surface = EchoColors.SurfaceCard,
    onSurface = EchoColors.TextPrimary,
    surfaceVariant = EchoColors.SurfaceElevated,
    onSurfaceVariant = EchoColors.TextSecondary,
    outline = EchoColors.BorderSubtle
)

private val EchoTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 30.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun EchoWrapTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        typography = EchoTypography,
        content = content
    )
}
