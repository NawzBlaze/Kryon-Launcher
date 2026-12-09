package com.kryon.launcher.core.model

/**
 * One HUD control's anchor: its touch-target size and the position of its CENTRE,
 * measured in dp from a screen edge.
 */
data class HudAnchor(
    val sizeDp: Float,
    val centerXDp: Float,
    val centerYDp: Float,
    /** true = [centerXDp] is measured from the RIGHT edge, false = from the LEFT edge. */
    val fromRight: Boolean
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

    /** Accessibility floor for every touch target, even at buttonScale 0.6. */
    const val MIN_TOUCH_DP = 56f

    /** The attack button is the thumb rest: it never drops below its 64 dp base. */
    const val MIN_ATTACK_DP = 64f

    private val BASE: Map<String, HudAnchor> = mapOf(
        "joystick" to HudAnchor(112f, 96f, 96f, fromRight = false),
        "attack" to HudAnchor(64f, 56f, 58f, fromRight = true),
        "jump" to HudAnchor(58f, 54f, 150f, fromRight = true),
        "use" to HudAnchor(58f, 150f, 66f, fromRight = true),
        "crouch" to HudAnchor(50f, 154f, 154f, fromRight = true),
        // Optional buttons keep their previous placement and stay hidden by default.
        "offhand" to HudAnchor(42f, 41f, 151f, fromRight = true),
        "sprint" to HudAnchor(42f, 97f, 151f, fromRight = true),
        "voice" to HudAnchor(42f, 141f, 151f, fromRight = true)
    )

    /**
     * Anchors for the current orientation of the thumb.
     * [buttonScale] multiplies sizes only (never the centres), with an accessibility
     * floor; [leftHanded] mirrors every anchor to the opposite screen edge.
     */
    fun anchors(leftHanded: Boolean, buttonScale: Float): Map<String, HudAnchor> {
        val scale = buttonScale.coerceIn(0.6f, 1.35f)
        return BASE.mapValues { (id, anchor) ->
            val floor = if (id == "attack") MIN_ATTACK_DP else MIN_TOUCH_DP
            val size = (anchor.sizeDp * scale).coerceAtLeast(floor)
            if (leftHanded) anchor.copy(sizeDp = size, fromRight = !anchor.fromRight)
            else anchor.copy(sizeDp = size)
        }
    }

    /** Converts anchors into top-left rectangles for a screen of the given dp size. */
    fun rectsFor(
        anchors: Map<String, HudAnchor>,
        screenWidthDp: Float,
        screenHeightDp: Float
    ): Map<String, HudRect> = anchors.mapValues { (_, anchor) ->
        val centerX = if (anchor.fromRight) screenWidthDp - anchor.centerXDp else anchor.centerXDp
        val centerY = screenHeightDp - anchor.centerYDp
        HudRect(
            xDp = centerX - anchor.sizeDp / 2f,
            yDp = centerY - anchor.sizeDp / 2f,
            widthDp = anchor.sizeDp,
            heightDp = anchor.sizeDp
        )
    }
}
