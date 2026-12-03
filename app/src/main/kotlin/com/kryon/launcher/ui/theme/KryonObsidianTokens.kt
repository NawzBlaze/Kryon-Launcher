package com.kryon.launcher.ui.theme

import androidx.compose.ui.graphics.Color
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

    // --- Motion (design system: state-change 100ms, surface-enter 220ms) ---
    const val MotionStateChangeMs = 100
    const val MotionSurfaceEnterMs = 220
}
