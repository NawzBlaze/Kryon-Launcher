package com.kryon.launcher.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.kryon.launcher.core.model.ThemePreset

private val CatppuccinMochaColors = darkColorScheme(
    primary = Color(0xFF5CC8FF),
    onPrimary = Color(0xFF00344A),
    primaryContainer = Color(0xFF005271),
    onPrimaryContainer = Color(0xFFADDFFF),
    secondary = Color(0xFFD2BBFF),
    onSecondary = Color(0xFF3D147E),
    secondaryContainer = Color(0xFF563398),
    onSecondaryContainer = Color(0xFFC6AAFF),
    tertiary = Color(0xFFFFD19D),
    onTertiary = Color(0xFF472A00),
    background = Color(0xFF0F1417),
    onBackground = Color(0xFFDFE3E7),
    surface = Color(0xFF171C20),
    onSurface = Color(0xFFDFE3E7),
    surfaceVariant = Color(0xFF262B2E),
    onSurfaceVariant = Color(0xFFBEC8D0),
    outline = Color(0xFF3E484F),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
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
    background = Color(0xFF14121E),
    onBackground = Color(0xFFE0DEF4),
    surface = Color(0xFF1C1A2A),
    onSurface = Color(0xFFE0DEF4),
    surfaceVariant = Color(0xFF26233A),
    onSurfaceVariant = Color(0xFF908CAA),
    outline = Color(0xFF524F67),
    error = Color(0xFFEB6F92)
)

private val FluentDarkColors = darkColorScheme(
    primary = Color(0xFF60CDFF),
    onPrimary = Color(0xFF002030),
    primaryContainer = Color(0xFF252830),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF9CDCFE),
    onSecondary = Color(0xFF141414),
    tertiary = Color(0xFF6CCB5F),
    background = Color(0xFF121317),
    onBackground = Color(0xFFF3F3F3),
    surface = Color(0xFF1B1D23),
    onSurface = Color(0xFFF3F3F3),
    surfaceVariant = Color(0xFF262932),
    onSurfaceVariant = Color(0xFFC8C8C8),
    outline = Color(0xFF454A59),
    error = Color(0xFFFF99A4)
)

private val AmoledPotatoColors = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF12161B),
    onPrimaryContainer = Color(0xFFECFDF5),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF000000),
    tertiary = Color(0xFFFACC15),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF090B0F),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF141820),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF2B3240),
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
