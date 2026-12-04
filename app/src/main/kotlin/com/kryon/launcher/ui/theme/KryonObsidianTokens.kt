package com.kryon.launcher.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Design tokens transcribed from `kryon_launcher_design_system.md` (Stitch export,
 * "Kryon Obsidian HUD").
 *
 * These are *shared* tokens, not a replacement colour scheme. The launcher lets the user pick one
 * of the existing [com.kryon.launcher.core.model.ThemePreset]s, so screens keep drawing their
 * semantic colours from `MaterialTheme.colorScheme` and only use these tokens for the parts of the
 * Stitch layout that are palette-independent: the 8px spatial grid, the faceted corner radii, the
 * 1px crystal hairlines, and the fixed telemetry/label typography sizes.
 *
 * Only the two accent hues are taken from the palette, because the design reserves them by meaning
 * (ice-cyan = primary launch action, amethyst = modloader/Java metadata). They are used as
 * *accents* on top of the active preset rather than replacing it, so a user on Rose Pine or
 * Daylight Crisp keeps their chosen theme.
 */
object KryonTokens {

    // --- Colour accents (design system: accent / crystal-violet / success / warning) ---
    /** `#5CC8FF` — primary launch action, active navigation indicator, focus ring. */
    val AccentIceCyan = Color(0xFF5CC8FF)
    /** `#B794FF` — modloader, Java runtime and shader metadata. */
    val AccentAmethyst = Color(0xFFB794FF)
    /** `#34D399` — "ready"/success state. */
    val AccentSuccess = Color(0xFF34D399)
    /** `#FBBF24` — runtime warnings, Java memory alerts. */
    val AccentWarning = Color(0xFFFBBF24)

    // --- Light-surface variants ---
    //
    // The four accents above are tuned for a dark surface. Applied to the light presets
    // (e.g. Catppuccin Latte, surface #E6E9EF) they measure 1.37-1.99:1, far below the 3:1 floor
    // for non-text UI, so the active navigation indicator and status tints effectively vanished for
    // anyone using a light theme. These are the same hues darkened until each clears 3:1 against a
    // light surface while staying recognisably the same colour.
    /** `#0277BD` — light-surface counterpart of [AccentIceCyan]; measures 3.95:1 on #E6E9EF. */
    val AccentIceCyanOnLight = Color(0xFF0277BD)
    /** `#6D28D9` — light-surface counterpart of [AccentAmethyst]. */
    val AccentAmethystOnLight = Color(0xFF6D28D9)
    /** `#00796B` — light-surface counterpart of [AccentSuccess]. */
    val AccentSuccessOnLight = Color(0xFF00796B)
    /** `#B45309` — light-surface counterpart of [AccentWarning]. */
    val AccentWarningOnLight = Color(0xFFB45309)

    /**
     * Picks the accent that is actually legible on [surface].
     *
     * Uses the surface's relative luminance rather than a theme-preset name so a future preset
     * cannot silently reintroduce the invisible-accent bug.
     */
    fun accentFor(darkForm: Color, lightForm: Color, surface: Color): Color =
        if (surface.luminance() > 0.45f) lightForm else darkForm

    /** Semantic roles, so call sites do not have to remember which pair goes together. */
    enum class Accent { ICE, AMETHYST, SUCCESS, WARNING }

    /** Resolves [role] for the current surface. Call inside a @Composable. */
    @androidx.compose.runtime.Composable
    fun accent(role: Accent): Color {
        val surface = androidx.compose.material3.MaterialTheme.colorScheme.surface
        return when (role) {
            Accent.ICE -> accentFor(AccentIceCyan, AccentIceCyanOnLight, surface)
            Accent.AMETHYST -> accentFor(AccentAmethyst, AccentAmethystOnLight, surface)
            Accent.SUCCESS -> accentFor(AccentSuccess, AccentSuccessOnLight, surface)
            Accent.WARNING -> accentFor(AccentWarning, AccentWarningOnLight, surface)
        }
    }

    // --- Spacing: strict 8px grid with a 4px micro-step ---
    val GutterXs = 4.dp
    val GutterSm = 8.dp
    val GutterMd = 16.dp
    val GutterLg = 24.dp
    val GutterXl = 32.dp
    val Section = 48.dp

    // --- Shapes: faceted precision ---
    val CornerSm = 6.dp
    val CornerDefault = 8.dp
    val CornerMd = 12.dp
    val CornerLg = 16.dp
    val CornerXl = 20.dp

    /** Thickness of the crystal-edge hairline that separates surfaces. */
    val HairlineDp = 1.dp
    /** Thickness of the active-focus ring. */
    val FocusRingDp = 2.dp

    /**
     * Fixed height of the single primary action on a screen.
     *
     * Fixed rather than padding-derived so the touch target never shrinks or grows with font scale,
     * and so the Play button is the same size on every screen that uses it.
     */
    val PrimaryActionHeight = 52.dp

    // --- Motion (design system: state-change 100ms, surface-enter 220ms) ---
    const val MotionStateChangeMs = 100
    const val MotionSurfaceEnterMs = 220
}
