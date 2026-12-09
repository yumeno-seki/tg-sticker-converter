package com.tgsticker.converter.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// 主色调：紫罗兰（TG 贴纸 & 本地转换）
val AccentPurple = Color(0xFF6C5CE7)
val AccentPurpleDark = Color(0xFF5343C6)
val AccentContainer = Color(0xFFEDE9FE)

// 双主题辅助色：B 站樱花粉（B 站视频下载专区）
val BiliPink = Color(0xFFFB7299)
val BiliPinkDark = Color(0xFFD64572)
val BiliPinkContainer = Color(0xFFFFEBF1)

// 表面与边框层级
val SurfaceBg = Color(0xFFF6F5FC)
val SurfaceBgBili = Color(0xFFFFF8FA)
val CardBg = Color(0xFFFFFFFF)
val CardBorder = Color(0xFFE9E6F5)
val CardBorderBili = Color(0xFFF9DAE6)
val DividerLight = Color(0xFFF0EEF7)

// 文字层级
val TextPrimary = Color(0xFF1F1D36)
val TextSecondary = Color(0xFF4B4963)
val TextMuted = Color(0xFF73718A)

// 状态语义色
val ErrorRed = Color(0xFFC92A2A)
val ErrorBg = Color(0xFFFFF0F0)
val SuccessGreen = Color(0xFF2B8A3E)
val SuccessBg = Color(0xFFEBFBEE)
val WarnAmber = Color(0xFF8C5E00)
val WarnBg = Color(0xFFFFF8E6)

// 日志终端配色
val LogDarkBg = Color(0xFF1A1A2B)
val LogTextLight = Color(0xFFE2E0F5)
val LogTextDim = Color(0xFF9694B5)
val LogTextErr = Color(0xFFFF6B6B)
val LogTextWarn = Color(0xFFFFD166)
val LogTextOk = Color(0xFF7EE787)

private val AppColorScheme = lightColorScheme(
    primary = AccentPurple,
    onPrimary = Color.White,
    primaryContainer = AccentContainer,
    onPrimaryContainer = Color(0xFF2D2266),
    secondary = BiliPink,
    onSecondary = Color.White,
    secondaryContainer = BiliPinkContainer,
    onSecondaryContainer = BiliPinkDark,
    background = SurfaceBg,
    onBackground = TextPrimary,
    surface = CardBg,
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFFECEAF6),
    onSurfaceVariant = TextMuted,
    outlineVariant = CardBorder,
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
