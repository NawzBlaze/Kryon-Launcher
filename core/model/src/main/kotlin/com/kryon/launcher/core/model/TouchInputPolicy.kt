package com.kryon.launcher.core.model

/**
 * Pure touch-input decision logic shared by the in-game HUD and JVM unit tests.
 * Deliberately free of Android types so it can be tested without a device.
 */
object TouchInputPolicy {
    const val MAX_TAP_TRAVEL_PX = 12f
    const val MAX_TAP_DURATION_MS = 220L

    /** A short, nearly motionless touch in the world = attack (MCPE behaviour). */
    fun isAttackTap(travelPx: Float, durationMs: Long): Boolean =
        travelPx <= MAX_TAP_TRAVEL_PX && durationMs <= MAX_TAP_DURATION_MS
}

/**
 * Deadzone with hysteresis: press at [deadzone], release only at 70% of it.
 * Prevents W/A/S/D flicker when a thumb rests exactly on the boundary.
 */
class AxisHysteresis(private val deadzone: Float) {
    /**
     * @param magnitude how far toward that direction (0..1); pass -nx for left,
     *        ny for down, etc.
     * @param wasActive whether this direction was pressed on the previous frame.
     */
    fun pressed(magnitude: Float, wasActive: Boolean): Boolean =
        if (wasActive) magnitude > deadzone * 0.7f else magnitude > deadzone
}

/**
 * Double-flick forward sprint, retriggerable while the thumb stays forward.
 * A flick only counts as the second push when it happens within [windowMs].
 */
class SprintFlickDetector(private val windowMs: Long = 320L) {
    private var lastPushMs: Long? = null
    private var armed = true

    /** @return true when sprint should engage on this frame. */
    fun onDepth(forwardDepth01: Float, nowMs: Long): Boolean {
        if (forwardDepth01 <= 0.45f) armed = true
        if (armed && forwardDepth01 >= 0.85f) {
            val previous = lastPushMs
            val engage = previous != null && nowMs - previous <= windowMs
            lastPushMs = nowMs
            armed = false
            return engage
        }
        return false
    }

    /** @return true when sprint should be released. */
    fun shouldRelease(forwardDepth01: Float): Boolean = forwardDepth01 <= 0.2f

    /** Clears the flick history (on thumb lift or HUD dispose). */
    fun reset() {
        lastPushMs = null
        armed = true
    }
}
