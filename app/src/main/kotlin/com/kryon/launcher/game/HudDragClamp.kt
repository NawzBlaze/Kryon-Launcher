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
