package com.pxl.txt2voice.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

// 纸感暖色 + 墨绿强调，朗读类应用低刺激配色
private val PaperLight = lightColorScheme(
    primary = Color(0xFF2E6B5E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBFE3D6),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF8A6A3C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFBDFB8),
    onSecondaryContainer = Color(0xFF2A1F0A),
    tertiary = Color(0xFF5A6B78),
    background = Color(0xFFFAF5EC),
    onBackground = Color(0xFF1C1B17),
    surface = Color(0xFFFAF5EC),
    onSurface = Color(0xFF1C1B17),
    surfaceVariant = Color(0xFFEDE5D6),
    onSurfaceVariant = Color(0xFF4D463B),
    outline = Color(0xFF7F7768),
    outlineVariant = Color(0xFFD0C8B9),
    error = Color(0xFF9C3B2E),
)

private val PaperDark = darkColorScheme(
    primary = Color(0xFF7FD8C4),
    onPrimary = Color(0xFF00382E),
    primaryContainer = Color(0xFF134E43),
    onPrimaryContainer = Color(0xFFB6F5E2),
    secondary = Color(0xFFE3C08D),
    onSecondary = Color(0xFF3D2D12),
    secondaryContainer = Color(0xFF54432A),
    onSecondaryContainer = Color(0xFFF8DDB2),
    tertiary = Color(0xFFB6C4D0),
    background = Color(0xFF14161A),
    onBackground = Color(0xFFE5E2DB),
    surface = Color(0xFF14161A),
    onSurface = Color(0xFFE5E2DB),
    surfaceVariant = Color(0xFF1F2228),
    onSurfaceVariant = Color(0xFFC8C4BC),
    outline = Color(0xFF94908A),
    outlineVariant = Color(0xFF494741),
    error = Color(0xFFFF9A8B),
)

val ReadingSerif = FontFamily.Serif

val Typography = Typography(
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp),
)

@Composable
fun Txt2VoiceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val scheme = if (darkTheme) PaperDark else PaperLight
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    MaterialTheme(colorScheme = scheme, typography = Typography, content = content)
}
