package com.tgsticker.converter.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AccentPurple = Color(0xFF6C5CE7)
val AccentPurpleDark = Color(0xFF5647C8)
val AccentContainer = Color(0xFFEDE9FE)
val SurfaceBg = Color(0xFFF5F4FB)
val CardBg = Color(0xFFFFFFFF)
val TextPrimary = Color(0xFF232136)
val TextMuted = Color(0xFF6B6B80)
val ErrorRed = Color(0xFFC92A2A)
val ErrorBg = Color(0xFFFFF0F0)
val SuccessGreen = Color(0xFF2B8A3E)
val SuccessBg = Color(0xFFEBFBEE)
val WarnAmber = Color(0xFF8C5E00)
val WarnBg = Color(0xFFFFF8E6)
val LogDarkBg = Color(0xFF1E1E2E)
val LogTextLight = Color(0xFFE0DEF4)
val LogTextDim = Color(0xFF9B99B8)
val LogTextErr = Color(0xFFFF6B6B)
val LogTextWarn = Color(0xFFFFD166)
val LogTextOk = Color(0xFF7EE787)

private val AppColorScheme = lightColorScheme(
    primary = AccentPurple,
    onPrimary = Color.White,
    primaryContainer = AccentContainer,
    onPrimaryContainer = Color(0xFF2D2266),
    secondary = Color(0xFF8B7CF6),
    onSecondary = Color.White,
    background = SurfaceBg,
    onBackground = TextPrimary,
    surface = CardBg,
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFFECEAF6),
    onSurfaceVariant = TextMuted,
    error = ErrorRed,
    onError = Color.White,
    errorContainer = ErrorBg,
    onErrorContainer = ErrorRed
)

@Composable
fun TGStickerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppColorScheme,
        content = content
    )
}
