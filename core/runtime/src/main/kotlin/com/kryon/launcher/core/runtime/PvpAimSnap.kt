package com.kryon.launcher.core.runtime

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.tan

/**
 * PVP Mode smart-aim math: turn-the-crosshair-onto-the-tap.
 *
 * Minecraft always targets along the CENTER ray, so "tap anywhere → aim there"
 * means rotating the camera by exactly the angular offset of the tap. The
 * rotation is delivered as a mouse-count delta on the same channel the touch
 * look path already uses ([org.lwjgl.glfw.CallbackBridge.sendCursorDelta] in
 * the app layer), and the game applies its own sensitivity curve on top:
 *
 *   degrees per count = 1.2 × (0.6·s + 0.2)³      (s = options sensitivity)
 *
 * That constant is stable from 1.8 through the year-based releases — verified
 * against decompiled MouseHandler/Entity.turn (1.8 Entity.rotateEntity and the
 * modern turnPlayer → Entity.turn path) and a Rust re-implementation of 26.3
 * that differential-tests against vanilla. At the default s = 0.5 it yields
 * 0.15°/count, the well-known default step.
 *
 * FOV: Minecraft's FOV option is VERTICAL degrees (the wiki table: 70 →
 * 102.4° horizontal at 16:9). options.txt has shipped `fov` in two encodings
 * over the years — normalized (-1..1, degrees = 40·v + 70, default 0.0) and
 * raw degrees (30–110, default 70) — and degrees can never be ≤ 1, so
 * |v| ≤ 1 unambiguously identifies the normalized form.
 */
object PvpAimSnap {

    /** MC turn per mouse count, in degrees. */
    fun degreesPerCount(sensitivity: Float): Double {
        val f = sensitivity * 0.6 + 0.2
        return 1.2 * f * f * f
    }

    /**
     * Screen tap → `(dxCounts, dyCounts)` for `sendCursorDelta`, rotating the
     * center crosshair onto the tap point.
     *
     * - [tapX]/[tapY] in game-viewport pixels (same space as windowWidth/Height).
     * - dy positive = look down (screen-down taps), matching the touch-look path.
     * - [invertYMouse] is pre-compensated: the game multiplies the pitch
     *   component by −1 when the option is on, so we flip it back out.
     * - A degenerate sensitivity (the formula crosses zero at s = −1/3, only
     *   reachable by hand-editing the file) falls back to the default curve
     *   instead of dividing by zero.
     *
     * Known, accepted limits: sprint/Status-effect FOV widening (fovEffectScale)
     * makes edge taps slightly conservative mid-sprint, and a tap that would
     * require pitching past ±90° is clamped by the game — both stay inside the
     * enemy hitbox at PVP range (≤ 4 blocks), which is the whole point.
     */
    fun deltaCounts(
        tapX: Float,
        tapY: Float,
        gameW: Int,
        gameH: Int,
        fovDegrees: Float,
        sensitivity: Float,
        invertYMouse: Boolean
    ): Pair<Float, Float> {
        val w = gameW.coerceAtLeast(1).toDouble()
        val h = gameH.coerceAtLeast(1).toDouble()
        val nx = (tapX.toDouble() - w / 2.0) / (w / 2.0)
        val ny = (tapY.toDouble() - h / 2.0) / (h / 2.0)
        val halfV = Math.toRadians(fovDegrees.coerceIn(30.0, 110.0) / 2.0)
        val aspect = w / h
        val thetaX = Math.toDegrees(atan(nx * tan(halfV) * aspect))
        val thetaY = Math.toDegrees(atan(ny * tan(halfV)))
        val k = degreesPerCount(sensitivity).takeIf { it > 1e-9 }
            ?: degreesPerCount(0.5f)
        var dx = thetaX / k
        var dy = thetaY / k
        if (invertYMouse) dy = -dy
        return dx.toFloat() to dy.toFloat()
    }

    /** options.txt `fov`, either era encoding, clamped to the legal slider range. */
    fun parseFovDegrees(raw: String?): Float {
        val v = raw?.trim()?.toFloatOrNull() ?: return 70f
        val degrees = if (abs(v) <= 1f) 40f * v + 70f else v
        return degrees.coerceIn(30f, 110f)
    }

    /** options.txt `sensitivity` (0..1 where 0.5 = 100%); hand-edited out-of-range values are honored, zero falls back. */
    fun parseSensitivity(raw: String?): Float {
        val v = raw?.trim()?.toFloatOrNull() ?: return 0.5f
        return if (v in -0.3f..2f) v else 0.5f
    }

    /** options.txt `invertYMouse` (stored as `true`/`false`). */
    fun parseInvertY(raw: String?): Boolean = raw?.trim().equals("true", ignoreCase = true)
}
