package com.kryon.launcher.game

/**
 * Keeps a draggable HUD panel inside the area it was given.
 *
 * I-36 in `docs/INTERFACE_AUDIT_2026-12.md`: the chat bar's drag handle accepted every
 * pixel of movement, so a long drag parked the bar (and with it the only text input in the
 * game) somewhere off-screen, with no way back except restarting the session. Clamping is
 * done on the *resulting position* rather than on the delta, so a drag that is already out
 * of bounds pulls the panel back instead of drifting further.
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
