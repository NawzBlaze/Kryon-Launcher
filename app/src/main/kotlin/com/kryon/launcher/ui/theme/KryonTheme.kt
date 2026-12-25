package com.kryon.launcher.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
}.withDerivedSurfaces()

/**
 * Fill the Material 3 tonal-surface slots every component actually reads.
 *
 * Theme bug found in the 2026-12 audit: none of the five schemes defined
 * `surfaceContainer`, `surfaceContainerHigh/Low` or `outlineVariant`, so
 * `darkColorScheme()`/`lightColorScheme()` fell back to **baseline Material
 * grey** for them. Every card ([KryonCard] uses `surfaceContainer`), every
 * divider and every nested panel therefore ignored the theme — most visibly
 * on AMOLED, where a #1C1C1C baseline card sat on a #000000 background and
 * looked like a different app.
 *
 * The derived tones interpolate the scheme's own surface/variant/outline
 * colours, so a new preset only has to define the base palette and the
 * container ladder stays coherent. Error containers are derived too: three
 * of the five schemes never defined them.
 */
private fun ColorScheme.withDerivedSurfaces(): ColorScheme {
    fun mix(a: Color, b: Color, t: Float): Color = lerp(a, b, t)
    return copy(
        surfaceContainerLowest = mix(background, surface, 0.40f),
        surfaceContainerLow = mix(background, surface, 0.70f),
        // Perceptibly above `surface` so cards read as raised in every theme.
        surfaceContainer = mix(surface, surfaceVariant, 0.55f),
        surfaceContainerHigh = surfaceVariant,
        surfaceContainerHighest = mix(surfaceVariant, onSurface, 0.08f),
        // Dividers: quiet, palette-derived, never baseline grey.
        outlineVariant = mix(outline, surface, 0.55f),
        // Baseline error containers are a pink/red that clashes with Rose Pine
        // and Fluent; derive them from this scheme's own error colour.
        errorContainer = mix(background, error, 0.20f),
        onErrorContainer = mix(onSurface, error, 0.25f),
        surfaceTint = primary,
        inverseSurface = onSurface,
        inverseOnSurface = surface,
        inversePrimary = mix(primary, background, 0.45f)
    )
}

val LocalReducedAnimations = staticCompositionLocalOf { false }

/**
 * Kryon 1.0 design system — one type scale, one shape language, one motion
 * vocabulary, shared by every screen. Previously each screen reached for
 * ad-hoc `titleSmall`/`RoundedCornerShape(18.dp)` values; a single source
 * of truth keeps the remaster coherent and makes the next screen free.
 */
val KryonTypography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp)
)

val KryonShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * Motion tokens. Every animation in the app reads these instead of magic
 * numbers; [reduced] collapses durations to instant so Potato-tier devices
 * and users who asked for reduced animations get a still, snappy UI.
 */
data class KryonMotion(val reduced: Boolean = false) {
    val fastMillis: Int get() = if (reduced) 0 else 150
    val standardMillis: Int get() = if (reduced) 0 else 300
    val slowMillis: Int get() = if (reduced) 0 else 450
    val easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val pressSpring = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
    fun <T> tween(durationMillis: Int = if (reduced) 0 else 300): TweenSpec<T> =
        // Fully qualified: the unqualified name would resolve to this member
        // and recurse forever.
        androidx.compose.animation.core.tween(durationMillis = durationMillis, easing = easing)
}

val LocalKryonMotion = staticCompositionLocalOf { KryonMotion() }

/** Signature gradients: primary → secondary, used by heroes and accent bars. */
object KryonGradients {
    fun accent(colorScheme: ColorScheme): Brush = Brush.horizontalGradient(
        listOf(colorScheme.primary, colorScheme.secondary)
    )
    fun hero(colorScheme: ColorScheme): Brush = Brush.linearGradient(
        listOf(colorScheme.primaryContainer, colorScheme.secondaryContainer)
    )
}

@Composable
fun KryonTheme(
    preset: ThemePreset = ThemePreset.CATPPUCCIN_MOCHA,
    reducedAnimations: Boolean = false,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalReducedAnimations provides reducedAnimations,
        LocalKryonMotion provides KryonMotion(reduced = reducedAnimations)
    ) {
        MaterialTheme(
            colorScheme = preset.toColorScheme(),
            typography = KryonTypography,
            shapes = KryonShapes,
            content = content
        )
    }
}
