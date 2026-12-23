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
 * Hysteresis: down one step when the EMA sits above 17.5 ms (below ~57 FPS,
 * so a steady 60 does not cost resolution) for 2 consecutive evaluations; up
 * one step when it sits below 13 ms for 4 consecutive evaluations. The EMA
 * spans ~30 samples
 * (alpha = 1/30) so a single hitch cannot move the decision, and the
 * asymmetric streaks make the scale stingy about giving quality back only
 * after real headroom proves stable.
 *
 * Permanently-slow freeze (documented Galaxy A14 failure mode): when the EMA
 * stays above [freezeFrameMs] (25 ms ≈ below 40 FPS — a device that is slow
 * even at the floor, not one that is merely over the 60 FPS budget) for
 * [freezeAfterSlowSteps] consecutive APPLIED down-steps, the controller
 * freezes at the current scale for the rest of the session. A permanently-slow
 * phone steps down to the floor in a handful of resizes and then keeps firing
 * `setFixedSize` every cooldown interval forever — the resize storm that
 * killed the A14 surface mid-session (black screen, FPS chip still counting).
 * Freezing caps the storm at a few resizes and keeps the surface alive; the
 * floor itself gains nothing on such devices anyway. The freeze is
 * session-scoped on purpose: the next launch (or a resumed scene that really
 * is calmer) starts fresh.
 *
 * @param ceilingPercent the user's pinned resolution scale (never exceeded)
 * @param minPercent floor the brief fixed at 50%
 * @param stepPercent one decision step (5% per spec)
 */
class DynamicScaleController(
    val ceilingPercent: Int,
    /**
     * Floor: the classic 50% — but shader sessions run under a static cap of
     * 40-55% (the shader render-scale caps), where a 50 floor would sit ABOVE
     * the ceiling and freeze the controller. For ceilings below 50 the floor
     * becomes ceiling-10 (never under 30), so DRS keeps a working range while
     * the slider/shader cap stays the hard ceiling.
     */
    val minPercent: Int = minOf(50, (ceilingPercent - 10).coerceAtLeast(30)),
    val stepPercent: Int = 5,
    val slowFrameMs: Double = 17.5,
    val fastFrameMs: Double = 13.0,
    private val downEvalStreak: Int = 2,
    private val upEvalStreak: Int = 4,
    /**
     * Minimum wall-clock gap between two APPLIED steps (0 = no limit, which
     * is what the unit tests use). Production runs with 10 s: without it a
     * device whose steady state sits below the 60 FPS budget (a 30 FPS phone
     * = 33 ms/frame, permanently "slow") fires a down-step every ~2 s — a
     * resize storm of ~13 setFixedSize calls in 30 s. Field report: Galaxy
     * A14 black screen with the FPS chip still counting (the surface died
     * mid-storm while swaps kept succeeding).
     */
    val minStepIntervalMs: Long = 0,
    /**
     * EMA above this for [freezeAfterSlowSteps] consecutive applied steps
     * trips the session freeze (25 ms ≈ ~40 FPS — see the class KDoc).
     */
    val freezeFrameMs: Double = 25.0,
    /** Applied slow steps (EMA above [freezeFrameMs]) that trip the freeze. */
    val freezeAfterSlowSteps: Int = 3,
    emaAlpha: Float = 1f / 30f
) {
    private val alpha = emaAlpha.toDouble()
    private var emaFrameMs: Double? = null
    private var slowStreak = 0
    private var fastStreak = 0
    private var lastStepAtMs = Long.MIN_VALUE / 2
    /** Slow steps actually APPLIED while the EMA sat above [freezeFrameMs]. */
    private var appliedSlowSteps = 0
    private var frozen = false

    /** Current scale step; starts at the ceiling (the pinned slider value). */
    var currentPercent = ceilingPercent.coerceAtLeast(minPercent)
        private set

    /** True once the permanently-slow freeze tripped; the scale never moves again this session. */
    val isFrozen: Boolean
        get() = frozen

    /**
     * Feed one frame-time sample (ms) and get back a new scale percent, or
     * null when nothing should change this evaluation.
     *
     * Samples above 500 ms are ignored: pause menus, world-load stalls and
     * orientation churn are not rendering load, and letting them into the EMA
     * would drop the scale during loading screens and fight the user's own
     * perception of quality the moment the world appears.
     */
    fun onSample(frameTimeMs: Double, nowMs: Long = System.currentTimeMillis()): Int? {
        if (frozen) return null
        if (frameTimeMs <= 0.0 || frameTimeMs > 500.0) return null
        val prev = emaFrameMs
        val ema = if (prev == null) frameTimeMs else prev + alpha * (frameTimeMs - prev)
        emaFrameMs = ema

        return when {
            ema > slowFrameMs -> {
                fastStreak = 0
                slowStreak++
                if (slowStreak >= downEvalStreak) {
                    // Cooldown holds the streak AT the threshold instead of
                    // resetting it: the step retries every evaluation until
                    // the interval has passed, then applies exactly once.
                    if (nowMs - lastStepAtMs >= minStepIntervalMs) {
                        slowStreak = 0
                        stepDown(nowMs, ema)
                    } else {
                        null
                    }
                } else {
                    null
                }
            }
            ema < fastFrameMs -> {
                slowStreak = 0
                fastStreak++
                if (fastStreak >= upEvalStreak) {
                    if (nowMs - lastStepAtMs >= minStepIntervalMs) {
                        fastStreak = 0
                        // A real up-step means the scene calmed enough to render
                        // under 13 ms — the permanently-slow streak is broken.
                        appliedSlowSteps = 0
                        stepUp(nowMs)
                    } else {
                        null
                    }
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

    private fun stepDown(nowMs: Long, ema: Double): Int? {
        if (currentPercent <= minPercent) return null
        currentPercent = (currentPercent - stepPercent).coerceAtLeast(minPercent)
        lastStepAtMs = nowMs
        // Only steps that actually APPLIED count towards the freeze (a held
        // cooldown or a floor-pinned controller applies nothing), and only
        // those applied while the EMA sat above the freeze threshold: a
        // 20 ms device is over the 60 FPS budget but not "permanently slow".
        if (ema > freezeFrameMs) {
            appliedSlowSteps++
            if (appliedSlowSteps >= freezeAfterSlowSteps) {
                // Freeze AFTER the third resize lands: the storm is capped at
                // exactly this many resizes and the scale stays put for the
                // rest of the session (see the class KDoc for the field mode).
                frozen = true
            }
        } else {
            appliedSlowSteps = 0
        }
        return currentPercent
    }

    private fun stepUp(nowMs: Long): Int? {
        if (currentPercent >= ceilingPercent) return null
        currentPercent = (currentPercent + stepPercent).coerceAtMost(ceilingPercent)
        lastStepAtMs = nowMs
        return currentPercent
    }
}
