package com.kryon.launcher.game

/**
 * Keeps a draggable HUD panel inside the area it was given.
 *
 * The clamp works on the *resulting position*, not on the delta, so a panel that is already
 * out of bounds is pulled back by the next drag instead of drifting further out.
 *
 * @param delta movement reported by the pointer this frame
 * @param position the panel's current offset along this axis
 * @param min lowest offset that keeps the panel on screen (usually 0, negative when the
 *   panel is anchored to the bottom edge and can only travel upwards)
 * @param max highest offset that keeps the panel on screen
 * @return the delta that should actually be applied
 */
internal fun clampHudDelta(delta: Float, position: Float, min: Float, max: Float): Float {
    val ceiling = max.coerceAtLeast(min)
    return (position + delta).coerceIn(min, ceiling) - position
}

/**
 * Clamps an absolute panel position to a bounds rectangle.
 *
 * Keyboard panels use this instead of accumulating deltas against a captured offset.
 * A pointer gesture can emit several updates before Compose recomposes; keeping the
 * gesture's start position and applying the whole travel avoids the old "clamp against
 * a stale origin" jump. A panel larger than its bounds is kept at the near edge rather
 * than being allowed to drift completely off screen.
 */
internal fun clampPanelPosition(
    proposedPosition: Float,
    panelExtent: Float,
    boundsExtent: Float
): Float {
    if (panelExtent <= 0f || boundsExtent <= 0f) return proposedPosition
    val maximum = (boundsExtent - panelExtent).coerceAtLeast(0f)
    return proposedPosition.coerceIn(0f, maximum)
}

/** Centre travel for a BottomCenter keyboard panel. */
internal fun clampBottomPanelX(
    proposedPosition: Float,
    panelExtent: Float,
    boundsExtent: Float
): Float {
    if (panelExtent <= 0f || boundsExtent <= 0f) return proposedPosition
    val slack = ((boundsExtent - panelExtent) / 2f).coerceAtLeast(0f)
    return proposedPosition.coerceIn(-slack, slack)
}

/** Upward travel for a BottomCenter keyboard panel; zero is its resting position. */
internal fun clampBottomPanelY(
    proposedUpwardTravel: Float,
    panelExtent: Float,
    boundsExtent: Float
): Float {
    if (panelExtent <= 0f || boundsExtent <= 0f) return proposedUpwardTravel
    val maximum = (boundsExtent - panelExtent).coerceAtLeast(0f)
    return proposedUpwardTravel.coerceIn(0f, maximum)
}
