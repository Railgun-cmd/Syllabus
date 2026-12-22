package com.example.demo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 狮课表「现代学院纸感（Modern Editorial）」主题：
 * - 浅色模式：暖纸白画布 (#F7F6F2) + 纯白卡片 (#FFFFFF) + 沉稳群青蓝主色 (#2E5CC8)
 * - 深色模式：深墨灰画布 (#12141A) + 抬升表面 (#1B1F2A) + 柔和雾蓝主色 (#8AB0FF)
 */
object EditorialColors {
    val PaperCanvas = Color(0xFFF7F6F2)
    val PaperSurface = Color(0xFFFFFFFF)
    val PaperSurfaceSoft = Color(0xFFF0EFEA)
    val PaperOutline = Color(0xFFE3E1D9)
    val InkPrimary = Color(0xFF1A1C22)
    val InkSecondary = Color(0xFF5E626E)

    val NightCanvas = Color(0xFF12141A)
    val NightSurface = Color(0xFF1B1F2A)
    val NightSurfaceSoft = Color(0xFF232836)
    val NightOutline = Color(0xFF2D3342)
    val NightInkPrimary = Color(0xFFE9ECF2)
    val NightInkSecondary = Color(0xFF9AA1B2)

    val NowIndicator = Color(0xFFE5484D)
    val BrandBlue = Color(0xFF2E5CC8)
    val BrandBlueDark = Color(0xFF8AB0FF)
    val WarmAmber = Color(0xFFD97706)
    val WarmAmberDark = Color(0xFFF59E0B)
}

private val LightColors = lightColorScheme(
    primary = EditorialColors.BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3ECFF),
    onPrimaryContainer = Color(0xFF163273),
    secondary = EditorialColors.WarmAmber,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFF1DA),
    onSecondaryContainer = Color(0xFF6B3900),
    background = EditorialColors.PaperCanvas,
    onBackground = EditorialColors.InkPrimary,
    surface = EditorialColors.PaperCanvas,
    onSurface = EditorialColors.InkPrimary,
    surfaceContainerLowest = EditorialColors.PaperSurface,
    surfaceContainerLow = EditorialColors.PaperSurface,
    surfaceContainer = EditorialColors.PaperSurfaceSoft,
    surfaceContainerHigh = Color(0xFFEAE8E1),
    surfaceVariant = EditorialColors.PaperSurfaceSoft,
    onSurfaceVariant = EditorialColors.InkSecondary,
    outline = EditorialColors.PaperOutline,
    outlineVariant = Color(0xFFEBE9E2),
    error = Color(0xFFD63B3B),
    onError = Color.White,
    errorContainer = Color(0xFFFDECEC),
    onErrorContainer = Color(0xFF7D1D1D),
)

private val DarkColors = darkColorScheme(
    primary = EditorialColors.BrandBlueDark,
    onPrimary = Color(0xFF0A2359),
    primaryContainer = Color(0xFF1D356B),
    onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = EditorialColors.WarmAmberDark,
    onSecondary = Color(0xFF422100),
    secondaryContainer = Color(0xFF3E2B10),
    onSecondaryContainer = Color(0xFFFFE5B8),
    background = EditorialColors.NightCanvas,
    onBackground = EditorialColors.NightInkPrimary,
    surface = EditorialColors.NightCanvas,
    onSurface = EditorialColors.NightInkPrimary,
    surfaceContainerLowest = Color(0xFF161922),
    surfaceContainerLow = EditorialColors.NightSurface,
    surfaceContainer = EditorialColors.NightSurfaceSoft,
    surfaceContainerHigh = Color(0xFF2A3040),
    surfaceVariant = EditorialColors.NightSurfaceSoft,
    onSurfaceVariant = EditorialColors.NightInkSecondary,
    outline = EditorialColors.NightOutline,
    outlineVariant = Color(0xFF242937),
    error = Color(0xFFF27474),
    onError = Color(0xFF5C1010),
    errorContainer = Color(0xFF421C1C),
    onErrorContainer = Color(0xFFFFD6D6),
)

private val EditorialTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
fun ScheduleTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = EditorialTypography,
        content = content,
    )
}
