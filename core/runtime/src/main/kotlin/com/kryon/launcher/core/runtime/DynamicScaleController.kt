package com.kryon.launcher.core.runtime

/**
 * P1 Dynamic Resolution Scaling — decision logic (pure Kotlin, unit-tested).
 *
 * Why: the field brief's biggest remaining lever on 2-3 GB phones. The render
 * scale is the single largest knob on GPU fill-rate, but a static cut costs
 * quality in scenes that never needed it. DRS only borrows resolution while
 * the frame budget is actually blown, and hands it back when the scene calms.
 *
 * Quality guard (hard rule from the brief): the controller NEVER exceeds the
 * user's pinned scale — the Settings slider stays a ceiling, not a suggestion.
 * Range is [minPercent, ceilingPercent] in 5% steps.
 *
 * Signal: the caller feeds frame time in ms. Kryon's engine already exposes
 * REAL rendered frames via CallbackBridge.getCurrentFps (the same source the
 * FPS chip and the auto-benchmark sample), so no native swap hook is needed —
 * one sample per evaluation, measured, zero bridge changes.
 *
 * Hysteresis (per spec): down one step when the EMA sits above 16.6 ms
 * (60 FPS budget) for 2 consecutive evaluations; up one step when it sits
 * below 13 ms for 4 consecutive evaluations. The EMA spans ~30 samples
 * (alpha = 1/30) so a single hitch cannot move the decision, and the
 * asymmetric streaks make the scale stingy about giving quality back only
 * after real headroom proves stable.
 *
 * @param ceilingPercent the user's pinned resolution scale (never exceeded)
 * @param minPercent floor the brief fixed at 50%
 * @param stepPercent one decision step (5% per spec)
 */
class DynamicScaleController(
    val ceilingPercent: Int,
    val minPercent: Int = 50,
    val stepPercent: Int = 5,
    val slowFrameMs: Double = 16.6,
    val fastFrameMs: Double = 13.0,
    private val downEvalStreak: Int = 2,
    private val upEvalStreak: Int = 4,
    emaAlpha: Float = 1f / 30f
) {
    private val alpha = emaAlpha.toDouble()
    private var emaFrameMs: Double? = null
    private var slowStreak = 0
    private var fastStreak = 0

    /** Current scale step; starts at the ceiling (the pinned slider value). */
    var currentPercent = ceilingPercent.coerceAtLeast(minPercent)
        private set

    /**
     * Feed one frame-time sample (ms) and get back a new scale percent, or
     * null when nothing should change this evaluation.
     *
     * Samples above 500 ms are ignored: pause menus, world-load stalls and
     * orientation churn are not rendering load, and letting them into the EMA
     * would drop the scale during loading screens and fight the user's own
     * perception of quality the moment the world appears.
     */
    fun onSample(frameTimeMs: Double): Int? {
        if (frameTimeMs <= 0.0 || frameTimeMs > 500.0) return null
        val prev = emaFrameMs
        val ema = if (prev == null) frameTimeMs else prev + alpha * (frameTimeMs - prev)
        emaFrameMs = ema

        return when {
            ema > slowFrameMs -> {
                fastStreak = 0
                slowStreak++
                if (slowStreak >= downEvalStreak) {
                    slowStreak = 0
                    stepDown()
                } else {
                    null
                }
            }
            ema < fastFrameMs -> {
                slowStreak = 0
                fastStreak++
                if (fastStreak >= upEvalStreak) {
                    fastStreak = 0
                    stepUp()
                } else {
                    null
                }
            }
            else -> {
                // Comfortable middle band: neither streak counts.
                slowStreak = 0
                fastStreak = 0
                null
            }
        }
    }

    /** Resume a persisted scale (still bounded by the current ceiling). */
    fun resumeAt(percent: Int): Int {
        val bounded = percent.coerceIn(minPercent, ceilingPercent)
        currentPercent = bounded
        return bounded
    }

    private fun stepDown(): Int? {
        if (currentPercent <= minPercent) return null
        currentPercent = (currentPercent - stepPercent).coerceAtLeast(minPercent)
        return currentPercent
    }

    private fun stepUp(): Int? {
        if (currentPercent >= ceilingPercent) return null
        currentPercent = (currentPercent + stepPercent).coerceAtMost(ceilingPercent)
        return currentPercent
    }
}
