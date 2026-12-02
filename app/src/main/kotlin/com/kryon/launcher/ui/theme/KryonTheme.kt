package com.kryon.launcher.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.kryon.launcher.core.model.ThemePreset

private val CatppuccinMochaColors = darkColorScheme(
    primary = Color(0xFFCBA6F7),
    onPrimary = Color(0xFF1E1E2E),
    primaryContainer = Color(0xFF313244),
    onPrimaryContainer = Color(0xFFCDD6F4),
    secondary = Color(0xFF89B4FA),
    onSecondary = Color(0xFF1E1E2E),
    tertiary = Color(0xFFA6E3A1),
    background = Color(0xFF1E1E2E),
    onBackground = Color(0xFFCDD6F4),
    surface = Color(0xFF181825),
    onSurface = Color(0xFFCDD6F4),
    surfaceVariant = Color(0xFF313244),
    onSurfaceVariant = Color(0xFFBAC2DE),
    outline = Color(0xFF585B70),
    error = Color(0xFFF38BA8)
)

private val CatppuccinLatteColors = lightColorScheme(
    primary = Color(0xFF8839EF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCD0DA),
    onPrimaryContainer = Color(0xFF4C4F69),
    secondary = Color(0xFF1E66F5),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF40A02B),
    background = Color(0xFFEFF1F5),
    onBackground = Color(0xFF4C4F69),
    surface = Color(0xFFE6E9EF),
    onSurface = Color(0xFF4C4F69),
    surfaceVariant = Color(0xFFDCE0E8),
    onSurfaceVariant = Color(0xFF5C5F77),
    outline = Color(0xFF9CA0B0),
    error = Color(0xFFD20F39)
)

private val RosePineColors = darkColorScheme(
    primary = Color(0xFFEBBCBA),
    onPrimary = Color(0xFF191724),
    primaryContainer = Color(0xFF26233A),
    onPrimaryContainer = Color(0xFFE0DEF4),
    secondary = Color(0xFF9CCFD8),
    onSecondary = Color(0xFF191724),
    tertiary = Color(0xFFC4A7E7),
    background = Color(0xFF191724),
    onBackground = Color(0xFFE0DEF4),
    surface = Color(0xFF1F1D2E),
    onSurface = Color(0xFFE0DEF4),
    surfaceVariant = Color(0xFF26233A),
    onSurfaceVariant = Color(0xFF908CAA),
    outline = Color(0xFF524F67),
    error = Color(0xFFEB6F92)
)

private val FluentDarkColors = darkColorScheme(
    primary = Color(0xFF60CDFF),
    onPrimary = Color(0xFF002030),
    primaryContainer = Color(0xFF2B2B2B),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF9CDCFE),
    onSecondary = Color(0xFF141414),
    tertiary = Color(0xFF6CCB5F),
    background = Color(0xFF1B1B1B),
    onBackground = Color(0xFFF3F3F3),
    surface = Color(0xFF202020),
    onSurface = Color(0xFFF3F3F3),
    surfaceVariant = Color(0xFF2D2D2D),
    onSurfaceVariant = Color(0xFFC8C8C8),
    outline = Color(0xFF454545),
    error = Color(0xFFFF99A4)
)

private val AmoledPotatoColors = darkColorScheme(
    primary = Color(0xFFA6E3A1),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF141414),
    onPrimaryContainer = Color(0xFFEAEAEA),
    secondary = Color(0xFF89B4FA),
    onSecondary = Color(0xFF000000),
    tertiary = Color(0xFFF9E2AF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFEEEEEE),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFEEEEEE),
    surfaceVariant = Color(0xFF181818),
    onSurfaceVariant = Color(0xFFB5B5B5),
    outline = Color(0xFF333333),
    error = Color(0xFFFF6B81)
)

fun ThemePreset.toColorScheme(): ColorScheme = when (this) {
    ThemePreset.CATPPUCCIN_MOCHA -> CatppuccinMochaColors
    ThemePreset.CATPPUCCIN_LATTE -> CatppuccinLatteColors
    ThemePreset.ROSE_PINE -> RosePineColors
    ThemePreset.FLUENT_DARK -> FluentDarkColors
    ThemePreset.AMOLED_POTATO -> AmoledPotatoColors
}

@Composable
fun KryonTheme(
    preset: ThemePreset = ThemePreset.CATPPUCCIN_MOCHA,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = preset.toColorScheme(),
        content = content
    )
}
