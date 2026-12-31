package com.kryon.launcher.core.runtime

/**
 * Dynamic resolution scaling: decides when the render scale steps down and back up.
 *
 * Rules:
 * - The profile's scale is a ceiling; the controller never exceeds it. Range is
 *   [minPercent, ceilingPercent] in [stepPercent] steps.
 * - Input is frame time in ms, sampled from `CallbackBridge.getCurrentFps` — the same
 *   source as the FPS chip, so no native swap hook is involved.
 * - Hysteresis on a ~30-sample EMA (alpha 1/30): one step down after 2 consecutive
 *   evaluations above the slow threshold, one step up after 4 below the fast threshold.
 *   A single hitch cannot move the decision.
 * - A normal step is 5%; a scene at 2x the slow threshold double-steps, one at 3x drops
 *   to a step above the floor. The streak and cooldown gates still apply to every step.
 * - Thresholds derive from the panel's target frame time: fast = 1.05x, slow = 1.25x.
 *   They must sit above the panel rate, or a paced session can never look recoverable and
 *   the scale never comes back.
 *
 * @param ceilingPercent the profile's resolution scale (never exceeded)
 * @param minPercent floor for this device
 * @param stepPercent one decision step
 * @param targetFrameMs the panel's target frame time (1000 / refresh rate); null keeps the
 *   fixed 17.5 / 13.0 ms defaults.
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
    val minPercent: Int = minOf(
        ceilingPercent,
        minOf(50, (ceilingPercent - 10).coerceAtLeast(25))
    ),
    /**
     * Quality guard: the floor a *routine* 5% step may reach. The deep
     * [minPercent] is reserved for proven heavy scenes (double-step) and
     * catastrophic ones (panic drop) — a mild dip on a capable device
     * should not slowly grind a 100% render scale down to 50% and blur a
     * viewport that was never the problem. Null keeps legacy behaviour
     * (routine steps may reach [minPercent]).
     */
    val routineFloorPercent: Int? = null,
    val stepPercent: Int = 5,
    /** Panel target frame time (ms). Null keeps the historical fixed thresholds. */
    targetFrameMs: Double? = null,
    val slowFrameMs: Double = targetFrameMs?.let { it * 1.25 } ?: 17.5,
    val fastFrameMs: Double = targetFrameMs?.let { it * 1.05 } ?: 13.0,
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
    emaAlpha: Float = 1f / 30f,
    /**
     * Flap guard: how many down→up round trips are tolerated before the scale is
     * pinned at the last low point for the rest of the session.
     *
     * A controller that steps down, recovers, steps down again reads as the
     * picture breathing — field report (Galaxy A14): "quality keeps changing".
     * The cause is real but unavoidable: the frame budget sits exactly between
     * two scale steps, so any controller with hysteresis will oscillate there.
     * Two flaps prove the device lives on that edge, and pinning is the honest
     * answer: pick the lower scale, keep it, and stop spending frames on resizes.
     * 0 disables the guard (the unit tests' legacy behaviour).
     */
    private val flapGuardLimit: Int = 2
) {
    private val alpha = emaAlpha.toDouble()
    private var emaFrameMs: Double? = null
    private var slowStreak = 0
    private var fastStreak = 0
    private var lastStepAtMs = Long.MIN_VALUE / 2

    /** Number of down→up round trips seen this session (see [flapGuardLimit]). */
    private var flaps = 0

    /** Last scale a down-step landed on, so a pin has a sane target. */
    private var lastDownStepPercent: Int? = null

    /**
     * True once the controller has proved the device sits on the boundary between
     * two steps: DRS then holds the lower scale instead of breathing.
     */
    var isPinned = false
        private set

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
                        val drop = dropSizeFor(ema)
                        stepDown(drop, nowMs, routine = drop <= stepPercent)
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
        // An explicit resume (a reverted step that killed the surface, or a new
        // shader profile) starts the flap count over — but a pinned controller
        // stays pinned: it was pinned because the device cannot hold the ceiling,
        // and the ceiling is what just got re-applied.
        flaps = 0
        lastDownStepPercent = null
        return bounded
    }

    /**
     * How far a proven down-step travels, from how bad the EMA really is:
     * a catastrophic scene (> 3x slow) drops to one step above the floor,
     * a heavy scene (> 2x slow) double-steps, anything else steps once.
     * Returns 0 when already at/below the target — no resize is issued.
     */
    private fun dropSizeFor(ema: Double): Int = when {
        // Panic only while there is room above floor+step; at floor+step the
        // double-step band below still lets a catastrophic scene reach the
        // floor itself instead of stalling one step above it.
        ema > slowFrameMs * 3.0 && currentPercent > minPercent + stepPercent ->
            currentPercent - (minPercent + stepPercent)
        ema > slowFrameMs * 2.0 -> stepPercent * 2
        else -> stepPercent
    }.coerceAtLeast(0)

    private fun stepDown(size: Int, nowMs: Long, routine: Boolean = false): Int? {
        // Routine steps stop at the quality guard; heavy/catastrophic ones
        // (sized by dropSizeFor) may spend the deep floor.
        val floor = if (routine) (routineFloorPercent ?: minPercent).coerceIn(minPercent, ceilingPercent)
        else minPercent
        if (size <= 0 || currentPercent <= floor) return null
        currentPercent = (currentPercent - size).coerceAtLeast(floor)
        lastStepAtMs = nowMs
        lastDownStepPercent = currentPercent
        return currentPercent
    }

    private fun stepUp(nowMs: Long): Int? {
        if (currentPercent >= effectiveCeilingPercent) return null
        // A pinned controller has already proved the device straddles two steps;
        // climbing back is exactly the oscillation the pin exists to stop.
        if (isPinned) return null
        // Recovering from a down-step is the second half of a flap. Count it
        // before applying, and pin once the device has shown the pattern.
        if (lastDownStepPercent != null) {
            flaps++
            lastDownStepPercent = null
            if (flapGuardLimit > 0 && flaps > flapGuardLimit) {
                isPinned = true
                return null
            }
        }
        currentPercent = (currentPercent + stepPercent).coerceAtMost(effectiveCeilingPercent)
        lastStepAtMs = nowMs
        return currentPercent
    }
}
