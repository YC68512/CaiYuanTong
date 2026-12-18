package com.caityuantong.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.caityuantong.app.data.personalization.AppPalette
import com.caityuantong.app.data.personalization.FontSizeLevel

// 财院通用色：稳重蓝为主色（校名题字蓝），金色作强调（财经/财经政法）
val BrandBlue = Color(0xFF1F5FBF)
val BrandBlueDark = Color(0xFF164896)
val BrandSoft = Color(0xFFE8F0FE)
val BrandGold = Color(0xFFC79A2E)
val OkGreen = Color(0xFF1B8F5A)
val OkSoft = Color(0xFFE6F5EC)
val WarnOrange = Color(0xFFB3631A)
val WarnSoft = Color(0xFFFFF3E3)
val DangerRed = Color(0xFFBA1A1A)
val DangerSoft = Color(0xFFFFE9E7)

// 深色模式下的语义色提亮版：只用于文字/图标，保证深底上的对比度
val WarnOrangeDark = Color(0xFFFFB77A)
val DangerRedDark = Color(0xFFFF8A80)

private data class PaletteSpec(
    val lightPrimary: Color, val lightOnPrimary: Color, val lightContainer: Color, val lightOnContainer: Color,
    val lightSecondary: Color, val lightOnSecondary: Color,
    val darkPrimary: Color, val darkOnPrimary: Color, val darkContainer: Color, val darkOnContainer: Color,
    val darkSecondary: Color, val darkOnSecondary: Color,
    val mono: Boolean = false,
)

private fun customSpec(hue: Int): PaletteSpec {
    val h = hue.coerceIn(0, 359).toFloat()
    // 浅色主题的主色常被用作白底上的文字/图标：自动压暗高亮度色相（黄、绿、青），保证白底对比度足够
    var value = 0.74f
    var lightPrimary = Color.hsv(h, 0.70f, value)
    while (value > 0.26f && 1.05f / (lightPrimary.luminance() + 0.05f) < 4.5f) {
        value -= 0.03f
        lightPrimary = Color.hsv(h, 0.70f, value)
    }
    val lightOnPrimary = if (lightPrimary.luminance() > 0.42f) Color(0xFF201A16) else Color.White
    val lightContainer = lerp(Color.White, lightPrimary, 0.16f)
    val lightOnContainer = lerp(Color(0xFF141210), lightPrimary, 0.32f)
    val darkPrimary = Color.hsv(h, 0.52f, 0.96f)
    val darkOnPrimary = Color.hsv(h, 0.78f, 0.20f)
    val darkContainer = lerp(Color(0xFF181A20), darkPrimary, 0.34f)
    val darkOnContainer = lerp(Color.White, darkPrimary, 0.16f)
    return PaletteSpec(
        lightPrimary, lightOnPrimary, lightContainer, lightOnContainer, Color(0xFF8A6A1A), Color.White,
        darkPrimary, darkOnPrimary, darkContainer, darkOnContainer, Color(0xFFE6C46A), Color(0xFF3C2F00),
    )
}

private fun specOf(p: AppPalette, customHue: Int = 215): PaletteSpec = when (p) {
    AppPalette.BLUE -> PaletteSpec(
        Color(0xFF1F5FBF), Color.White, Color(0xFFE8F0FE), Color(0xFF164896), Color(0xFF8A6A1A), Color.White,
        Color(0xFF9FC2FF), Color(0xFF0A2E66), Color(0xFF1B3F7A), Color(0xFFD6E3FF), Color(0xFFE6C46A), Color(0xFF3C2F00),
    )
    AppPalette.TEAL -> PaletteSpec(
        Color(0xFF117D74), Color.White, Color(0xFFD5F3EF), Color(0xFF004F48), Color(0xFF8A6A1A), Color.White,
        Color(0xFF7EDACE), Color(0xFF003731), Color(0xFF16544F), Color(0xFFA6F2E8), Color(0xFFE6C46A), Color(0xFF3C2F00),
    )
    AppPalette.ORANGE -> PaletteSpec(
        Color(0xFFA84E0A), Color.White, Color(0xFFFFE1C9), Color(0xFF5A2900), Color(0xFF556B2F), Color.White,
        Color(0xFFFFB77A), Color(0xFF522300), Color(0xFF713700), Color(0xFFFFDCC4), Color(0xFFC6D08F), Color(0xFF293500),
    )
    AppPalette.PURPLE -> PaletteSpec(
        Color(0xFF6C49B8), Color.White, Color(0xFFECE1FF), Color(0xFF371E70), Color(0xFF8A6A1A), Color.White,
        Color(0xFFD0BCFF), Color(0xFF361E71), Color(0xFF4E318C), Color(0xFFEADCFF), Color(0xFFE6C46A), Color(0xFF3C2F00),
    )
    AppPalette.MONO -> PaletteSpec(
        Color(0xFF2F353D), Color.White, Color(0xFFE4E8ED), Color(0xFF1B2027), Color(0xFF5E6875), Color.White,
        Color(0xFFD5DBE3), Color(0xFF20262D), Color(0xFF3C444F), Color(0xFFE8EDF4), Color(0xFFBFC8D2), Color(0xFF2A3038),
        mono = true,
    )
    AppPalette.CUSTOM -> customSpec(customHue)
}

/** 供个性化设置页展示主题色圆点用。 */
fun palettePreviewColor(palette: AppPalette, dark: Boolean = false, customHue: Int = 215): Color {
    val s = specOf(palette, customHue)
    return if (dark) s.darkPrimary else s.lightPrimary
}

private fun schemeOf(palette: AppPalette, dark: Boolean, customHue: Int = 215): ColorScheme {
    val s = specOf(palette, customHue)
    return if (!dark) lightColorScheme(
        primary = s.lightPrimary, onPrimary = s.lightOnPrimary,
        primaryContainer = s.lightContainer, onPrimaryContainer = s.lightOnContainer,
        secondary = s.lightSecondary, onSecondary = s.lightOnSecondary,
        background = if (s.mono) Color(0xFFF4F5F7) else Color(0xFFEEF2F7), onBackground = Color(0xFF1A1B20),
        surface = Color.White, onSurface = Color(0xFF1A1B20),
        surfaceVariant = if (s.mono) Color(0xFFECEEF2) else Color(0xFFEEF2F8), onSurfaceVariant = Color(0xFF454B57),
        outline = if (s.mono) Color(0xFFB8BEC7) else Color(0xFFC4CAD6), outlineVariant = if (s.mono) Color(0xFFD8DCE3) else Color(0xFFDDE2EC),
        error = DangerRed, onError = Color.White, errorContainer = DangerSoft, onErrorContainer = Color(0xFF410002),
    ) else darkColorScheme(
        primary = s.darkPrimary, onPrimary = s.darkOnPrimary,
        primaryContainer = s.darkContainer, onPrimaryContainer = s.darkOnContainer,
        secondary = s.darkSecondary, onSecondary = s.darkOnSecondary,
        background = if (s.mono) Color(0xFF111315) else Color(0xFF13161C), onBackground = Color(0xFFE4E6EC),
        surface = if (s.mono) Color(0xFF191C20) else Color(0xFF1B1F27), onSurface = Color(0xFFE4E6EC),
        surfaceVariant = if (s.mono) Color(0xFF262A30) else Color(0xFF262B35), onSurfaceVariant = Color(0xFFBEC5D2),
        outline = if (s.mono) Color(0xFF5B636D) else Color(0xFF5C6371), outlineVariant = if (s.mono) Color(0xFF343A42) else Color(0xFF333945),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    )
}

private val AppTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 10.sp, lineHeight = 13.sp),
)

@Composable
fun CaiYuanTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    palette: AppPalette = AppPalette.BLUE,
    fontSizeLevel: FontSizeLevel = FontSizeLevel.STANDARD,
    customHue: Int = 215,
    content: @Composable () -> Unit,
) {
    // 强制浅色/深色时同步状态栏、导航栏图标明暗，避免图标和背景同色看不见
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
    // 字号分级：只放大字体（sp），dp 布局尺寸保持不变；仍会叠加系统字体缩放
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * fontSizeLevel.scale)) {
        MaterialTheme(colorScheme = schemeOf(palette, darkTheme, customHue), typography = AppTypography, content = content)
    }
}
