package com.kryon.launcher.core.model

/**
 * One HUD control's anchor as fractions of the safe area, with its touch-target size in dp
 * at scale 1.0. Fractions (not absolute dp) keep the same thumb-relative layout on a
 * 6" phone and a tablet.
 */
data class HudAnchor(
    val xFraction: Float,
    val yFraction: Float,
    val baseSizeDp: Float
)

/** Top-left based rectangle in dp. */
data class HudRect(
    val xDp: Float,
    val yDp: Float,
    val widthDp: Float,
    val heightDp: Float
)

/**
 * Default touch-HUD geometry as pure data so it can be unit-tested without a device.
 * The HUD is drawn in landscape only (the game Activity is sensorLandscape).
 */
object HudLayoutSpec {

    const val MIN_SCALE = 0.60f
    const val MAX_SCALE = 1.15f

    private val BASE: Map<String, HudAnchor> = mapOf(
        "joystick" to HudAnchor(0.17f, 0.62f, 100f),
        "crouch" to HudAnchor(0.07f, 0.87f, 52f),
        "sprint" to HudAnchor(0.27f, 0.87f, 52f),
        "use" to HudAnchor(0.73f, 0.86f, 56f),
        // Largest right-side control: the right thumb rests here.
        "attack" to HudAnchor(0.90f, 0.66f, 72f),
        "jump" to HudAnchor(0.90f, 0.87f, 56f),
        // Optional extras keep their previous positions; they are hidden by default.
        "offhand" to HudAnchor(0.73f, 0.68f, 48f),
        "voice" to HudAnchor(0.55f, 0.50f, 48f)
    )

    /** Scales sizes only, clamped to 60..115%; mirrors x fractions for left-handed play. */
    fun anchors(leftHanded: Boolean, buttonScale: Float): Map<String, HudAnchor> {
        val scale = buttonScale.coerceIn(MIN_SCALE, MAX_SCALE)
        return BASE.mapValues { (_, anchor) ->
            HudAnchor(
                xFraction = if (leftHanded) 1f - anchor.xFraction else anchor.xFraction,
                yFraction = anchor.yFraction,
                baseSizeDp = anchor.baseSizeDp * scale
            )
        }
    }

    /** Converts fractional anchors into top-left rectangles for a screen of the given dp size. */
    fun rectsFor(
        anchors: Map<String, HudAnchor>,
        screenWidthDp: Float,
        screenHeightDp: Float
    ): Map<String, HudRect> = anchors.mapValues { (_, anchor) ->
        val size = anchor.baseSizeDp
        HudRect(
            xDp = anchor.xFraction * screenWidthDp - size / 2f,
            yDp = anchor.yFraction * screenHeightDp - size / 2f,
            widthDp = size,
            heightDp = size
        )
    }
}
