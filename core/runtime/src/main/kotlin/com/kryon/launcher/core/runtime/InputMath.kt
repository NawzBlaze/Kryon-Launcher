package com.kryon.launcher.core.runtime

import kotlin.math.hypot

/**
 * Kryon 1.0 wave 3 — pure touch-input math.
 *
 * The joystick, D-pad, look-drag and hotbar handlers each re-implemented
 * the same decisions inline (deadzone thresholds, mask bits, tap-vs-hold
 * timing, sensitivity clamping). One shared, unit-tested implementation
 * keeps every control behaving identically and makes timing changes
 * (tap 260 ms, hold 300 ms, menu long-press 380 ms) a single edit instead
 * of a hunt through four composables.
 *
 * Mask bit convention (shared by joystick and D-pad):
 * 1 = forward (W), 2 = left (A), 4 = back (S), 8 = right (D),
 * 16 = sprint (Left Ctrl).
 */
object InputMath {

    const val MASK_FORWARD = 1
    const val MASK_LEFT = 2
    const val MASK_BACK = 4
    const val MASK_RIGHT = 8
    const val MASK_SPRINT = 16

    /** Normalized stick reading: clamped delta, mask for the current direction. */
    data class StickReading(
        val deltaX: Float,
        val deltaY: Float,
        val mask: Int,
        val magnitude: Float
    )

    /**
     * Clamp a stick delta to [maxMove] px and derive the movement mask.
     * Axes beyond the (coerced) deadzone set their bit; diagonals set two.
     */
    fun stickReading(
        deltaX: Float,
        deltaY: Float,
        maxMove: Float,
        deadzone: Float = 0.25f
    ): StickReading {
        val max = maxMove.coerceAtLeast(1f)
        val dist = hypot(deltaX, deltaY)
        val scale = if (dist > max && dist > 0f) max / dist else 1f
        val cx = deltaX * scale
        val cy = deltaY * scale
        val dz = deadzone.coerceIn(0.05f, 0.5f)
        var mask = 0
        if (cy < -dz * max) mask = mask or MASK_FORWARD
        if (cx < -dz * max) mask = mask or MASK_LEFT
        if (cy > dz * max) mask = mask or MASK_BACK
        if (cx > dz * max) mask = mask or MASK_RIGHT
        return StickReading(cx, cy, mask, (dist * scale).coerceAtMost(max) / max)
    }

    /**
     * Key transitions needed to move from [oldMask] to [newMask]:
     * (GLFW key, pressed) pairs, in stable bit order. Bit 16 maps to
     * Left Ctrl (341), matching the joystick's sprint handling.
     */
    fun maskChanges(oldMask: Int, newMask: Int): List<Pair<Int, Boolean>> {
        val diff = oldMask xor newMask
        if (diff == 0) return emptyList()
        val changes = mutableListOf<Pair<Int, Boolean>>()
        if (diff and MASK_FORWARD != 0) changes += 87 to ((newMask and MASK_FORWARD) != 0)
        if (diff and MASK_LEFT != 0) changes += 65 to ((newMask and MASK_LEFT) != 0)
        if (diff and MASK_BACK != 0) changes += 83 to ((newMask and MASK_BACK) != 0)
        if (diff and MASK_RIGHT != 0) changes += 68 to ((newMask and MASK_RIGHT) != 0)
        if (diff and MASK_SPRINT != 0) changes += 341 to ((newMask and MASK_SPRINT) != 0)
        return changes
    }

    /** Look-drag delta in game pixels, scaled and Y-flipped when [invertY]. */
    fun lookDelta(
        rawDx: Float,
        rawDy: Float,
        gameWidth: Int,
        viewWidth: Float,
        gameHeight: Int,
        viewHeight: Float,
        sensitivity: Float,
        invertY: Boolean
    ): Pair<Float, Float> {
        val s = clampSensitivity(sensitivity)
        val dx = rawDx * (gameWidth.coerceAtLeast(1) / viewWidth.coerceAtLeast(1f)) * s
        val dy = rawDy * (gameHeight.coerceAtLeast(1) / viewHeight.coerceAtLeast(1f)) * s
        return dx to (if (invertY) -dy else dy)
    }

    fun clampSensitivity(sensitivity: Float): Float = sensitivity.coerceIn(0.1f, 5.0f)

    /** Quick-menu ± step: clamp to 0.1..5.0 and snap to one decimal. */
    fun stepSensitivity(current: Float, delta: Float): Float =
        Math.round((current + delta).coerceIn(0.1f, 5.0f) * 10f) / 10f

    /** Hotbar slot (0..8) for a touch at [x] on a strip [stripWidth] px wide. */
    fun hotbarSlotAt(x: Float, stripWidth: Float): Int =
        ((x / stripWidth.coerceAtLeast(1f)) * 9f).toInt().coerceIn(0, 8)

    sealed interface TapDecision {
        /** Quick tap in world: use / place / interact (right click). */
        data object Use : TapDecision

        /** Held still past the hold threshold: mine / attack (left click hold). */
        data object MineHold : TapDecision

        data object Ignore : TapDecision
    }

    /** What a released world touch means. Tap window is 260 ms by default. */
    fun tapDecision(
        elapsedMs: Long,
        moved: Boolean,
        miningActive: Boolean,
        touchToInteract: Boolean,
        tapMs: Long = 260L
    ): TapDecision = when {
        !touchToInteract || moved || miningActive || elapsedMs >= tapMs -> TapDecision.Ignore
        else -> TapDecision.Use
    }

    /** True when a still-held world touch should start mining (300 ms default). */
    fun shouldStartMineHold(
        elapsedMs: Long,
        moved: Boolean,
        miningActive: Boolean,
        touchToInteract: Boolean,
        holdMs: Long = 300L
    ): Boolean = touchToInteract && !moved && !miningActive && elapsedMs >= holdMs

    /** Menu long-press (right click, e.g. split stack) threshold in ms. */
    const val MENU_LONG_PRESS_MS = 380L
    const val TAP_MS = 260L
    const val HOLD_MS = 300L
}
