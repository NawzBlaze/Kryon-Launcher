package com.kryon.launcher.game

import androidx.compose.ui.graphics.Color

/**
 * Single palette for every in-game overlay (controls, HUD chrome, keyboard,
 * boot overlay). Opaque entries carry their hex; translucent entries suffix
 * the alpha byte (e.g. `Sky66` is Sky at 0x66 alpha) so a look retune is
 * one file instead of 159 literals scattered over four composables.
 *
 * Generated from the pre-remaster literals; values are unchanged.
 */
object HudPalette {
    val Amber = Color(0xFFFBBF24)
    val Black66 = Color(0x66000000)
    val Danger66 = Color(0x667F1D1D)
    val Danger88 = Color(0x887F1D1D)
    val Emerald = Color(0xFF34D399)
    val EmeraldCC = Color(0xCC34D399)
    val Ice = Color(0xFFBAE6FD)
    val Indigo = Color(0xFF818CF8)
    val InkA6 = Color(0xA60B0F17)
    val InkDeep = Color(0xFF111827)
    val InkEC = Color(0xEC0B0F17)
    val InkNight = Color(0xFF151926)
    val InkPanelAlt99 = Color(0x990B0D14)
    val InkPanelAltF2 = Color(0xF20B0D14)
    val InkSurface = Color(0xFF151E2C)
    val InkVoid = Color(0xFF06080C)
    val Mint = Color(0xFF4ADE80)
    val Peach = Color(0xFFFED7AA)
    val Rose = Color(0xFFFB7185)
    // --- Glass button gradients (P2 HUD restyle) ---
    // Light/highlight stops for the frosted-glass control buttons; the
    // helper draws a radial sheen from the top-left over a dark glass base
    // so the controls read as physical buttons, not flat translucent squares.
    // SkyLight already lives with the Sky family below (same value).
    val SkyDeep = Color(0xFF0369A1)
    val EmeraldLight = Color(0xFF6EE7B7)
    val EmeraldDeep = Color(0xFF047857)
    val GlassHi = Color(0xB32A3648)
    val GlassMid = Color(0x8A121722)
    val GlassLo = Color(0x660B0F17)
    val RimLight = Color(0xB3FFFFFF)
    val RimDark = Color(0x33000000)
    val RoseCC = Color(0xCCFB7185)
    val RoseTint = Color(0xFFFECACA)
    val RoseTint2F = Color(0x2FFECACA)
    val RoseTint52 = Color(0x52FECACA)
    val RustCC = Color(0xCC7C2D12)
    val Salmon = Color(0xFFFCA5A5)
    val Sky = Color(0xFF38BDF8)
    val Sky33 = Color(0x3338BDF8)
    val Sky66 = Color(0x6638BDF8)
    val Sky73 = Color(0x7338BDF8)
    val SkyCC = Color(0xCC38BDF8)
    val SkyLight = Color(0xFF7DD3FC)
    val Slate400 = Color(0xFF94A3B8)
    val Slate40044 = Color(0x4494A3B8)
    val Slate4004D = Color(0x4D94A3B8)
    val Slate40064 = Color(0x6494A3B8)
    val Slate40066 = Color(0x6694A3B8)
    val Slate500 = Color(0xFF64748B)
    val Slate50033 = Color(0x3364748B)
    val Slate600 = Color(0xFF475569)
    val Slate70044 = Color(0x44334155)
    val Slate70055 = Color(0x55334155)
    val Slate70066 = Color(0x66334155)
    val Slate800 = Color(0xFF1E293B)
    val Slate800B3 = Color(0xB31E293B)
    val SlateBlue70055 = Color(0x5533475F)
    val SlateBlue70066 = Color(0x6633475F)
    val SlateBlue70077 = Color(0x7733475F)
    val SlateBlue80066 = Color(0x661E3A5F)
    val TextBright = Color(0xFFF8FAFC)
    val TextDim = Color(0xFFA8B3CF)
    val TextMuted = Color(0xFFCBD5E1)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSoft = Color(0xFFE2E8F0)
    val Violet66 = Color(0x66B794F6)
    val White12 = Color(0x12FFFFFF)
    val White1A = Color(0x1AFFFFFF)
    val White1F = Color(0x1FFFFFFF)
}
