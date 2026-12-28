package com.kryon.launcher.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kryon.launcher.core.model.ThemePreset

/**
 * Kryon's colour system.
 *
 * Every preset used to be a hand-written `darkColorScheme(...)` with the roles the
 * screens actually use left out — most importantly the `surfaceContainer*` ramp.
 * Material then filled those in from its own baseline palette, so cards, banners and
 * dividers came out in M3's default grey-purple no matter which theme was selected.
 * The result looked "themed" in the accent and untouched everywhere else.
 *
 * [withSurfaceRamp] derives the whole container ramp from the preset's own
 * background and foreground, so a card is always *that theme's* card. AMOLED is the
 * exception and gets a hand-placed ramp: on a true-black screen the steps have to be
 * barely-there greys, not percentages of a tinted background.
 */
private fun ColorScheme.withSurfaceRamp(): ColorScheme {
    val base = background
    val ink = onBackground
    fun step(fraction: Float): Color = lerp(base, ink, fraction)
    return copy(
        surfaceContainerLowest = step(0.01f),
        surfaceContainerLow = step(0.03f),
        surfaceContainer = step(0.05f),
        surfaceContainerHigh = step(0.08f),
        surfaceContainerHighest = step(0.11f),
        surfaceDim = base,
        surfaceBright = step(0.16f),
        surfaceTint = primary,
        outlineVariant = lerp(outline, base, 0.45f),
        inverseSurface = ink,
        inverseOnSurface = base,
        scrim = Color.Black
    )
}

/**
 * AMOLED Black — the default theme.
 *
 * True black (#000000) everywhere a large area is drawn, because that is literally
 * pixels-off on an OLED panel: it saves battery and removes the grey wash that makes
 * a launcher look like a settings menu. Accent stays the Kryon emerald, with a sky
 * secondary and amber tertiary so status tones keep their meanings.
 *
 * The greys below are hand-picked, not derived: on pure black the card ramp has to
 * be *visible* (0x08, 0x0C, 0x13, 0x1A) or every card melts into the background.
 */
private val KryonAmoledColors = darkColorScheme(
    primary = Color(0xFF4ADE80),
    onPrimary = Color(0xFF04150B),
    primaryContainer = Color(0xFF0E2A1B),
    onPrimaryContainer = Color(0xFFD3FAE1),
    inversePrimary = Color(0xFF1B7A44),
    secondary = Color(0xFF7DD3FC),
    onSecondary = Color(0xFF04141F),
    secondaryContainer = Color(0xFF0C2836),
    onSecondaryContainer = Color(0xFFD6F1FF),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF241800),
    tertiaryContainer = Color(0xFF3A2A05),
    onTertiaryContainer = Color(0xFFFFEDBE),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF4F6F4),
    surface = Color(0xFF050506),
    onSurface = Color(0xFFF4F6F4),
    surfaceVariant = Color(0xFF141417),
    onSurfaceVariant = Color(0xFFA8AEB8),
    outline = Color(0xFF2E2E33),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF2A0505),
    errorContainer = Color(0xFF4A1113),
    onErrorContainer = Color(0xFFFFDAD6)
).copy(
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF08080A),
    surfaceContainer = Color(0xFF0C0C0E),
    surfaceContainerHigh = Color(0xFF131316),
    surfaceContainerHighest = Color(0xFF1A1A1E),
    surfaceDim = Color(0xFF000000),
    surfaceBright = Color(0xFF26262B),
    outlineVariant = Color(0xFF232327)
)

// Kryon Signature: deep botanical neutrals with sage and warm amber accents.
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
    tertiaryContainer = Color(0xFF3F2A02),
    onTertiaryContainer = Color(0xFFFFE7B8),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF131922),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E2633),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    error = Color(0xFFFB7185),
    onError = Color(0xFF3B0713),
    errorContainer = Color(0xFF5C1925),
    onErrorContainer = Color(0xFFFFD9DF)
).withSurfaceRamp()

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
    tertiaryContainer = Color(0xFFF6DDD8),
    onTertiaryContainer = Color(0xFF3B0A04),
    background = Color(0xFFF3F1E8),
    onBackground = Color(0xFF222820),
    surface = Color(0xFFFFFDF7),
    onSurface = Color(0xFF222820),
    surfaceVariant = Color(0xFFE7E9DE),
    onSurfaceVariant = Color(0xFF535E50),
    outline = Color(0xFF9AA394),
    error = Color(0xFFBA3325),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD3),
    onErrorContainer = Color(0xFF410001)
).withSurfaceRamp()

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
    onTertiary = Color(0xFF1D1530),
    tertiaryContainer = Color(0xFF352B45),
    onTertiaryContainer = Color(0xFFF0E6FF),
    background = Color(0xFF14121E),
    onBackground = Color(0xFFE0DEF4),
    surface = Color(0xFF1C1A2A),
    onSurface = Color(0xFFE0DEF4),
    surfaceVariant = Color(0xFF26233A),
    onSurfaceVariant = Color(0xFFB9B4D0),
    outline = Color(0xFF524F67),
    error = Color(0xFFEB6F92),
    onError = Color(0xFF2A0713),
    errorContainer = Color(0xFF4A1226),
    onErrorContainer = Color(0xFFFFD9E2)
).withSurfaceRamp()

private val FluentDarkColors = darkColorScheme(
    primary = Color(0xFFB7C6B2),
    onPrimary = Color(0xFF20291F),
    primaryContainer = Color(0xFF303A31),
    onPrimaryContainer = Color(0xFFE0E9DC),
    secondary = Color(0xFFDBB47C),
    onSecondary = Color(0xFF34250F),
    secondaryContainer = Color(0xFF3E2E14),
    onSecondaryContainer = Color(0xFFFFE7C2),
    tertiary = Color(0xFFB9C8D9),
    onTertiary = Color(0xFF1B2530),
    tertiaryContainer = Color(0xFF2A3844),
    onTertiaryContainer = Color(0xFFDCEAF7),
    background = Color(0xFF151715),
    onBackground = Color(0xFFF1F2EC),
    surface = Color(0xFF20231F),
    onSurface = Color(0xFFF1F2EC),
    surfaceVariant = Color(0xFF2C302A),
    onSurfaceVariant = Color(0xFFC6CBC1),
    outline = Color(0xFF4B5148),
    error = Color(0xFFFFB4A8),
    onError = Color(0xFF3A0A05),
    errorContainer = Color(0xFF5C1B12),
    onErrorContainer = Color(0xFFFFDAD3)
).withSurfaceRamp()

/**
 * Themes are listed in the order the theme picker shows them: the AMOLED default
 * first, then the other dark palettes, then the single light one.
 */
fun ThemePreset.toColorScheme(): ColorScheme = when (this) {
    ThemePreset.AMOLED_POTATO -> KryonAmoledColors
    ThemePreset.CATPPUCCIN_MOCHA -> KryonSignatureColors
    ThemePreset.ROSE_PINE -> RosePineColors
    ThemePreset.FLUENT_DARK -> FluentDarkColors
    ThemePreset.CATPPUCCIN_LATTE -> CatppuccinLatteColors
}

val LocalReducedAnimations = staticCompositionLocalOf { false }

/**
 * Spacing scale. Screens used to mix 5/6/11/13/14/18 dp paddings that read as
 * accidents; four steps plus a screen gutter keep every screen on the same
 * rhythm without rewriting each one.
 */
/**
 * Semantic status tones — one place for "warning", "success" and "danger".
 *
 * These were hardcoded hex (`#E8B44A`, `#4FD08B`, `#F5B942`) in five cards. On the dark
 * presets that read fine; on the light Catppuccin Latte preset the amber measured
 * 1.6–1.9:1 against the card, which is not "low contrast" but invisible (audit §8).
 * Taking the tone from the active scheme keeps every preset above AA: the dark presets
 * answer with their amber `tertiary`, Latte answers with its dark terracotta.
 */
object KryonStatus {
    /** Warning / "playable but not smooth". */
    val warning: Color
        @Composable get() = MaterialTheme.colorScheme.tertiary

    /** Success / "running smooth". */
    val success: Color
        @Composable get() = MaterialTheme.colorScheme.primary

    /** Blocker / hard failure. */
    val danger: Color
        @Composable get() = MaterialTheme.colorScheme.error
}

object KryonSpacing {
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val screenGutter = 18.dp
}

/**
 * Tabular figures for anything that counts (FPS, MB, chunks, progress).
 *
 * Proportional digits make a live number jitter left and right as it changes;
 * a launcher that reports performance should look like an instrument.
 */
val TextStyle.tabular: TextStyle
    get() = copy(fontFeatureSettings = "tnum")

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
    val easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    fun <T> tween(durationMillis: Int = if (reduced) 0 else 300): TweenSpec<T> =
        // Fully qualified: the unqualified name would resolve to this member
        // and recurse forever.
        androidx.compose.animation.core.tween(durationMillis = durationMillis, easing = easing)
}

val LocalKryonMotion = staticCompositionLocalOf { KryonMotion() }

@Composable
fun KryonTheme(
    preset: ThemePreset = ThemePreset.AMOLED_POTATO,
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
