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
 * Hysteresis: down one step when the EMA sits above the slow threshold for
 * 2 consecutive evaluations; up one step when it sits below the fast
 * threshold for 4 consecutive evaluations. The EMA spans ~30 samples
 * (alpha = 1/30) so a single hitch cannot move the decision, and the
 * asymmetric streaks make the scale stingy about giving quality back only
 * after real headroom proves stable.
 *
 * Thresholds are relative to the panel's target frame time, not fixed
 * magic numbers: with `maxFps` paced to the refresh rate, a 60 Hz panel
 * floors at 16.7 ms/frame, so a fixed 13 ms "fast" threshold could never
 * trigger and DRS never gave resolution back on 60 Hz devices (the
 * "FPS not on peak" field report). Slow = 1.15x target, fast = 0.82x
 * target — a steady panel-rate frame time sits comfortably in the band.
 *
 * @param ceilingPercent the user's pinned resolution scale (never exceeded)
 * @param minPercent floor the brief fixed at 50%
 * @param stepPercent one decision step (5% per spec)
 * @param targetFrameMs the panel's target frame time (1000 / refresh rate).
 *   When supplied, the slow/fast thresholds are derived from it; when null,
 *   the historical fixed 17.5 / 13.0 ms defaults apply.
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
    /** Panel target frame time (ms). Null keeps the historical fixed thresholds. */
    targetFrameMs: Double? = null,
    val slowFrameMs: Double = targetFrameMs?.let { it * 1.15 } ?: 17.5,
    val fastFrameMs: Double = targetFrameMs?.let { it * 0.82 } ?: 13.0,
    private val downEvalStreak: Int = 2,
    private val upEvalStreak: Int = 4,
    /**
     * Minimum wall-clock gap between two APPLIED steps (0 = no limit, which
     * is what the unit tests use). Production runs with 4 s: without it a
     * device whose steady state sits below the 60 FPS budget (a 30 FPS
     * phone = 33 ms/frame, permanently "slow") fires a down-step every
     * ~2 s — a resize storm of ~13 setFixedSize calls in 30 s. Field
     * report: Galaxy A14 black screen with the FPS chip still counting
     * (the surface died mid-storm while swaps kept succeeding). 4 s keeps
     * the storm away while DRS still reacts in seconds, not a minute.
     */
    val minStepIntervalMs: Long = 0,
    emaAlpha: Float = 1f / 30f
) {
    private val alpha = emaAlpha.toDouble()
    private var emaFrameMs: Double? = null
    private var slowStreak = 0
    private var fastStreak = 0
    private var lastStepAtMs = Long.MIN_VALUE / 2

    /** Current scale step; starts at the ceiling (the pinned slider value). */
    var currentPercent = ceilingPercent.coerceAtLeast(minPercent)
        private set

    /**
     * Kryon 1.0 — thermal ceiling layered under the user's pinned ceiling.
     * The effective ceiling is `min(ceilingPercent, thermalCeilingPercent)`;
     * DRS never steps up past it. Thermal caps only ever *borrow* resolution
     * away while the SoC is hot and hand it back (gradually, via the normal
     * up-step logic) once [ThermalTracker] reports cooling — the pinned
     * slider itself is never mutated.
     */
    private var thermalCeilingPercent: Int = ceilingPercent

    /** The ceiling DRS currently respects: user ceiling, lowered by heat. */
    val effectiveCeilingPercent: Int get() = minOf(ceilingPercent, thermalCeilingPercent)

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
                        stepDown(nowMs)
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

    /**
     * Lower the effective ceiling to [capPercent] (already translated from a
     * thermal budget). Returns a new scale to apply immediately when the
     * current step sits above the cap, or null when no resize is needed.
     * The step cooldown does not apply here — heat is not a frame-time
     * signal and must act on the next tick, not the next 10 s.
     */
    fun applyThermalCap(capPercent: Int): Int? {
        thermalCeilingPercent = capPercent.coerceIn(minPercent, ceilingPercent)
        if (currentPercent > thermalCeilingPercent) {
            currentPercent = thermalCeilingPercent
            lastStepAtMs = System.currentTimeMillis()
            return currentPercent
        }
        return null
    }

    /**
     * Release the thermal cap. DRS steps back up gradually through the
     * normal hysteresis path — never a jump — so a cooling device regains
     * quality only after real headroom proves stable.
     */
    fun clearThermalCap() {
        thermalCeilingPercent = ceilingPercent
    }

    /** Resume a persisted scale (still bounded by the current ceiling). */
    fun resumeAt(percent: Int): Int {
        val bounded = percent.coerceIn(minPercent, ceilingPercent)
        currentPercent = bounded
        return bounded
    }

    private fun stepDown(nowMs: Long): Int? {
        if (currentPercent <= minPercent) return null
        currentPercent = (currentPercent - stepPercent).coerceAtLeast(minPercent)
        lastStepAtMs = nowMs
        return currentPercent
    }

    private fun stepUp(nowMs: Long): Int? {
        if (currentPercent >= effectiveCeilingPercent) return null
        currentPercent = (currentPercent + stepPercent).coerceAtMost(effectiveCeilingPercent)
        lastStepAtMs = nowMs
        return currentPercent
    }
}
