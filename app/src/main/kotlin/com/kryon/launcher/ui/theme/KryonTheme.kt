package com.kryon.launcher.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.kryon.launcher.core.model.ThemePreset

// Kryon's modern dark game-launcher palette: deep obsidian surfaces, crisp emerald
// primary actions, and sky-blue secondary accents for high contrast and zero visual mud.
private val KryonSignatureColors = darkColorScheme(
    primary = Color(0xFF4ADE80),
    onPrimary = Color(0xFF062111),
    primaryContainer = Color(0xFF143824),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF082332),
    secondaryContainer = Color(0xFF13364B),
    onSecondaryContainer = Color(0xFFD9F2FF),
    tertiary = Color(0xFFF59E0B),
    onTertiary = Color(0xFF2B1900),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF131922),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E2633),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    error = Color(0xFFFB7185),
    errorContainer = Color(0xFF5C1925),
    onErrorContainer = Color(0xFFFFD9DF)
)

private val CatppuccinLatteColors = lightColorScheme(
    primary = Color(0xFF52724C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE9D4),
    onPrimaryContainer = Color(0xFF1D351C),
    secondary = Color(0xFF96652D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF4E0BF),
    onSecondaryContainer = Color(0xFF39240C),
    tertiary = Color(0xFF985D54),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF3F1E8),
    onBackground = Color(0xFF222820),
    surface = Color(0xFFFFFDF7),
    onSurface = Color(0xFF222820),
    surfaceVariant = Color(0xFFE7E9DE),
    onSurfaceVariant = Color(0xFF535E50),
    outline = Color(0xFF9AA394),
    error = Color(0xFFBA3325),
    errorContainer = Color(0xFFFFDAD3),
    onErrorContainer = Color(0xFF410001)
)

private val RosePineColors = darkColorScheme(
    primary = Color(0xFFEBBCBA),
    onPrimary = Color(0xFF191724),
    primaryContainer = Color(0xFF3A3449),
    onPrimaryContainer = Color(0xFFE0DEF4),
    secondary = Color(0xFF9CCFD8),
    onSecondary = Color(0xFF191724),
    secondaryContainer = Color(0xFF2D4650),
    onSecondaryContainer = Color(0xFFD5F2F5),
    tertiary = Color(0xFFC4A7E7),
    background = Color(0xFF14121E),
    onBackground = Color(0xFFE0DEF4),
    surface = Color(0xFF1C1A2A),
    onSurface = Color(0xFFE0DEF4),
    surfaceVariant = Color(0xFF26233A),
    onSurfaceVariant = Color(0xFFB9B4D0),
    outline = Color(0xFF524F67),
    error = Color(0xFFEB6F92)
)

private val FluentDarkColors = darkColorScheme(
    primary = Color(0xFFB7C6B2),
    onPrimary = Color(0xFF20291F),
    primaryContainer = Color(0xFF303A31),
    onPrimaryContainer = Color(0xFFE0E9DC),
    secondary = Color(0xFFDBB47C),
    onSecondary = Color(0xFF34250F),
    tertiary = Color(0xFFB9C8D9),
    background = Color(0xFF151715),
    onBackground = Color(0xFFF1F2EC),
    surface = Color(0xFF20231F),
    onSurface = Color(0xFFF1F2EC),
    surfaceVariant = Color(0xFF2C302A),
    onSurfaceVariant = Color(0xFFC6CBC1),
    outline = Color(0xFF4B5148),
    error = Color(0xFFFFB4A8)
)

private val AmoledPotatoColors = darkColorScheme(
    primary = Color(0xFFAED49C),
    onPrimary = Color(0xFF091006),
    primaryContainer = Color(0xFF1B281A),
    onPrimaryContainer = Color(0xFFDCEBD5),
    secondary = Color(0xFFE5BD7C),
    onSecondary = Color(0xFF1E1608),
    tertiary = Color(0xFFD6A19A),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF4F3EC),
    surface = Color(0xFF090C09),
    onSurface = Color(0xFFF4F3EC),
    surfaceVariant = Color(0xFF151B14),
    onSurfaceVariant = Color(0xFFB8C1B3),
    outline = Color(0xFF303B2E),
    error = Color(0xFFFF8E82)
)

fun ThemePreset.toColorScheme(): ColorScheme = when (this) {
    ThemePreset.CATPPUCCIN_MOCHA -> KryonSignatureColors
    ThemePreset.CATPPUCCIN_LATTE -> CatppuccinLatteColors
    ThemePreset.ROSE_PINE -> RosePineColors
    ThemePreset.FLUENT_DARK -> FluentDarkColors
    ThemePreset.AMOLED_POTATO -> AmoledPotatoColors
}

val LocalReducedAnimations = staticCompositionLocalOf { false }

@Composable
fun KryonTheme(
    preset: ThemePreset = ThemePreset.CATPPUCCIN_MOCHA,
    reducedAnimations: Boolean = false,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalReducedAnimations provides reducedAnimations) {
        MaterialTheme(
            colorScheme = preset.toColorScheme(),
            content = content
        )
    }
}
