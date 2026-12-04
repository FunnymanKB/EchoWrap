package com.echowrap.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.echowrap.app.data.prefs.AccentPreset
import com.echowrap.app.data.prefs.ThemePreset

@Immutable
data class EchoThemeTokens(
    val isDark: Boolean,
    val bgPrimary: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val borderSubtle: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val coral: Color = Color(0xFFFF4D6D),
    val violet: Color = Color(0xFF8B5CF6),
    val amber: Color = Color(0xFFFBBF24),
    val cyan: Color = Color(0xFF22D3EE)
)

object EchoColors {
    val BgDark: Color @Composable get() = LocalEchoTokens.current.bgPrimary
    val SurfaceCard: Color @Composable get() = LocalEchoTokens.current.surfaceCard
    val SurfaceElevated: Color @Composable get() = LocalEchoTokens.current.surfaceElevated
    val AccentGreen: Color @Composable get() = LocalEchoTokens.current.accent
    val AccentMint: Color @Composable get() = LocalEchoTokens.current.accentSoft
    val OnAccent: Color @Composable get() = LocalEchoTokens.current.onAccent
    val AccentCoral: Color @Composable get() = LocalEchoTokens.current.coral
    val AccentViolet: Color @Composable get() = LocalEchoTokens.current.violet
    val AccentAmber: Color @Composable get() = LocalEchoTokens.current.amber
    val AccentCyan: Color @Composable get() = LocalEchoTokens.current.cyan
    val TextPrimary: Color @Composable get() = LocalEchoTokens.current.textPrimary
    val TextSecondary: Color @Composable get() = LocalEchoTokens.current.textSecondary
    val BorderSubtle: Color @Composable get() = LocalEchoTokens.current.borderSubtle
}

val LocalEchoTokens = staticCompositionLocalOf {
    EchoThemeTokens(
        isDark = true,
        bgPrimary = Color(0xFF0E0F14),
        surfaceCard = Color(0xFF171923),
        surfaceElevated = Color(0xFF212434),
        textPrimary = Color(0xFFF8FAFC),
        textSecondary = Color(0xFF94A3B8),
        borderSubtle = Color(0xFF2A2E42),
        accent = Color(0xFF1DB954),
        accentSoft = Color(0xFF34D399),
        onAccent = Color(0xFF041209)
    )
}

private val EchoTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 30.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.6).sp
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
fun EchoWrapTheme(
    themePreset: ThemePreset = ThemePreset.OBSIDIAN,
    accentPreset: AccentPreset = AccentPreset.EMERALD,
    content: @Composable () -> Unit
) {
    val targetAccent = Color(accentPreset.hex)
    val animSpec = tween<Color>(durationMillis = 320)

    val (rawBg, rawCard, rawElev, rawText, rawSub, rawBorder, isDark) = when (themePreset) {
        ThemePreset.OBSIDIAN -> ThemeBase(
            Color(0xFF0E0F14), Color(0xFF171923), Color(0xFF222536),
            Color(0xFFF8FAFC), Color(0xFF94A3B8), Color(0xFF2B3046), true
        )
        ThemePreset.AMOLED -> ThemeBase(
            Color(0xFF000000), Color(0xFF0C0D12), Color(0xFF161822),
            Color(0xFFFFFFFF), Color(0xFF8E96A8), Color(0xFF202330), true
        )
        ThemePreset.MIDNIGHT -> ThemeBase(
            Color(0xFF090D1A), Color(0xFF11182E), Color(0xFF1A2342),
            Color(0xFFF1F5F9), Color(0xFF93A3C4), Color(0xFF26335A), true
        )
        ThemePreset.VINYL -> ThemeBase(
            Color(0xFF14110F), Color(0xFF1E1916), Color(0xFF2B241F),
            Color(0xFFFAF5F0), Color(0xFFB5A99F), Color(0xFF3A312A), true
        )
        ThemePreset.LIGHT -> ThemeBase(
            Color(0xFFF5F6FA), Color(0xFFFFFFFF), Color(0xFFEAECEF),
            Color(0xFF0F172A), Color(0xFF526077), Color(0xFFD5DBE6), false
        )
    }

    val bgPrimary by animateColorAsState(rawBg, animSpec, label = "bg")
    val surfaceCard by animateColorAsState(rawCard, animSpec, label = "card")
    val surfaceElevated by animateColorAsState(rawElev, animSpec, label = "elev")
    val textPrimary by animateColorAsState(rawText, animSpec, label = "text")
    val textSecondary by animateColorAsState(rawSub, animSpec, label = "sub")
    val borderSubtle by animateColorAsState(rawBorder, animSpec, label = "border")
    val accent by animateColorAsState(targetAccent, animSpec, label = "accent")
    val accentSoft = if (isDark) accent.copy(alpha = 0.85f) else accent
    val onAccent = if (accentPreset == AccentPreset.AMBER || accentPreset == AccentPreset.CYAN) {
        Color(0xFF081014)
    } else if (accentPreset == AccentPreset.EMERALD) {
        Color(0xFF041209)
    } else {
        Color.White
    }

    val tokens = EchoThemeTokens(
        isDark = isDark,
        bgPrimary = bgPrimary,
        surfaceCard = surfaceCard,
        surfaceElevated = surfaceElevated,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        borderSubtle = borderSubtle,
        accent = accent,
        accentSoft = accentSoft,
        onAccent = onAccent
    )

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            secondary = tokens.violet,
            onSecondary = Color.White,
            tertiary = tokens.coral,
            background = bgPrimary,
            onBackground = textPrimary,
            surface = surfaceCard,
            onSurface = textPrimary,
            surfaceVariant = surfaceElevated,
            onSurfaceVariant = textSecondary,
            outline = borderSubtle
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            secondary = tokens.violet,
            onSecondary = Color.White,
            tertiary = tokens.coral,
            background = bgPrimary,
            onBackground = textPrimary,
            surface = surfaceCard,
            onSurface = textPrimary,
            surfaceVariant = surfaceElevated,
            onSurfaceVariant = textSecondary,
            outline = borderSubtle
        )
    }

    CompositionLocalProvider(LocalEchoTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = EchoTypography,
            content = content
        )
    }
}

private data class ThemeBase(
    val bg: Color,
    val card: Color,
    val elev: Color,
    val text: Color,
    val sub: Color,
    val border: Color,
    val isDark: Boolean
)
