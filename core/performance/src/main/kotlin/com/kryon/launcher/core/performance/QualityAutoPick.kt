package com.kryon.launcher.core.performance

import java.io.File

/**
 * Measured-FPS auto quality ladder: render scale and render distance for the next launch.
 *
 * The 60-second benchmark window runs in the `:game` process, which writes the ladder next
 * to it; the launcher applies it on the following launch, because video settings cannot
 * change between sessions. Steps are relative to the tuning that was measured, and the file
 * carries absolute values, so re-applying is idempotent:
 *
 * - average at or above [stepUpFps] and not already past this phone's proven ceiling → +1
 *   step (scale +8%, render distance +1 chunk).
 * - below [stepDownFps] on [LOW_STREAK_TO_STEP_DOWN] sessions in a row → -1 step. One slow
 *   session is usually a world load, not a verdict.
 * - a *severe* miss (under half the panel, e.g. ~20 FPS on a 60 Hz phone) skips the
 *   strike rule and steps down **twice** in one window (1.3.18): at that frame rate
 *   another 60-second session at the same tuning is two minutes of slideshow to
 *   learn what the first minute already proved.
 * - in between → hold.
 *
 * Both thresholds are relative to the panel's rate, never absolute FPS. A raise that is
 * immediately undone lowers [State.maxStep], so the ladder cannot ping-pong. Deleting
 * `quality_ladder.txt` resets it and lets the next launch re-measure.
 *
 * Bottleneck awareness (1.3.20): the ladder now remembers the last measured window
 * and, via [BottleneckClassifier], watches how frame time answered the previous
 * scale change. On CPU-bound evidence a step-down holds the scale and spends itself
 * on render distance instead of shrinking the picture for nothing, and a step-up
 * raises only the scale. A session whose 1 % low collapses (worst seconds under
 * half the panel) counts as slow even when its average passes.
 *
 * File format (plain `key=value`, written by `:game`, read by the launcher):
 *
 * ```
 * version=1
 * scalePercent=47
 * renderDistance=5
 * step=-1
 * lowStreak=0
 * maxStep=2
 * measurements=3
 * lastAction=down
 * ```
 */
object QualityAutoPick {

    const val FILE_NAME = "quality_ladder.txt"

    /**
     * Fallback "headroom" threshold, used only when the panel rate is unknown.
     *
     * The real thresholds come from [stepUpFps] / [stepDownFps], which scale with the
     * panel. As absolute numbers these were wrong on every screen: on a 60 Hz phone a
     * 45 FPS session counted as *headroom* and the ladder happily added another 8 % scale
     * and a chunk — which is how a profile ends up stuck at 30-50 FPS while reporting more
     * and more work per launch. A 60 Hz panel's own budget is the only honest reference.
     */
    const val STEP_UP_FPS = 40

    /** Fallback "too slow" threshold when the panel rate is unknown (see [stepUpFps]). */
    const val STEP_DOWN_FPS = 25

    /**
     * Measured average at or above which the device has headroom, for a panel of [panelHz].
     *
     * 95 % of the panel: anything less is not headroom, it is the normal cost of the scene.
     * A 60 Hz phone therefore needs 57 FPS before the ladder raises anything, instead of 40.
     */
    fun stepUpFps(panelHz: Int): Int =
        if (panelHz in 30..240) maxOf(STEP_UP_FPS, Math.round(panelHz * 0.95f)) else STEP_UP_FPS

    /**
     * Measured average below which the tuning is too heavy for this panel.
     *
     * 80 % of the panel (48 FPS on a 60 Hz screen): a device that cannot hold four frames
     * in five is visibly slow, and one slow window is still not enough to act on — the
     * existing two-strike rule stays.
     */
    fun stepDownFps(panelHz: Int): Int =
        if (panelHz in 30..240) maxOf(STEP_DOWN_FPS, Math.round(panelHz * 0.80f)) else STEP_DOWN_FPS

    /** Consecutive slow sessions before a step down, so loading spikes do not count. */
    const val LOW_STREAK_TO_STEP_DOWN = 2

    /** How far the ladder may walk in either direction. */
    const val MIN_STEP = -2
    const val MAX_STEP = 2

    const val SCALE_STEP = 8
    const val RD_STEP = 1

    /**
     * Lowest scale the ladder may walk to.
     *
     * 35 was chosen before the comfort GUI plan settled at a 30 % floor for weak panels
     * (v1.3.13). With a 35 % clamp the ladder silently *raised* a 30 % launch back to 35 %
     * on the next boot — the auto-tuning undoing the launcher's own optimisation, adding
     * ~36 % more pixels to exactly the phones that cannot afford them.
     */
    const val MIN_SCALE = 30
    const val MAX_SCALE = 100

    /**
     * Lowest render distance the ladder may walk to. Was 3: with sim distance
     * floored at 3 by the game, RD3 was already "render what you tick". RD2 is
     * the ladder's last resort (1.3.18) for a profile that still cannot hold
     * even 80 % of its panel at RD3 — meshing/drawing 25 chunks instead of 49 is
     * the single biggest CPU cut left, and a player at 20 FPS would rather see
     * 32 blocks clearly than 48 blocks as a slideshow. Simulation stays at the
     * game's 3-chunk floor, so ticking cost does not grow.
     */
    const val MIN_RD = 2
    const val MAX_RD = 12

    /** Stop measuring after this many windows; the ladder has found its level. */
    const val MAX_MEASUREMENTS = 4

    /**
     * A quality cut must buy at least this many FPS (or 5%, whichever is larger)
     * before the adaptive Potato policy considers another cut justified.
     */
    const val MIN_ADAPTIVE_FPS_GAIN = 2
    const val ADAPTIVE_FPS_GAIN_RATIO = 0.05

    enum class Action { STEP_UP, HOLD, STEP_DOWN }

    data class State(
        val scalePercent: Int,
        val renderDistance: Int,
        val step: Int = 0,
        val lowStreak: Int = 0,
        val maxStep: Int = MAX_STEP,
        val measurements: Int = 0,
        val lastAction: String = "none",
        /** Last measured window's FPS (0 = never measured): classifier memory. */
        val lastMeasuredFps: Int = 0,
        /** Render scale that produced [lastMeasuredFps]. */
        val lastMeasuredScale: Int = 0,
        /** Render distance that produced [lastMeasuredFps]. */
        val lastMeasuredRd: Int = 0,
        /** [BottleneckClassifier.Bottleneck] name from the last fold ("unknown" until proven). */
        val bottleneck: String = "unknown"
    ) {
        /** True while another measurement window could still change something. */
        val wantsAnotherMeasurement: Boolean
            get() = measurements < MAX_MEASUREMENTS &&
                (step < maxStep || step > MIN_STEP)

        /** The stored measurement, or null when no window has been folded yet. */
        fun lastMeasurement(): BottleneckClassifier.Measurement? =
            if (lastMeasuredFps > 0 && lastMeasuredScale > 0) {
                BottleneckClassifier.Measurement(
                    scalePercent = lastMeasuredScale,
                    averageFps = lastMeasuredFps,
                    renderDistance = lastMeasuredRd
                )
            } else {
                null
            }

        fun toFile(): String = buildString {
            appendLine("version=1")
            appendLine("scalePercent=$scalePercent")
            appendLine("renderDistance=$renderDistance")
            appendLine("step=$step")
            appendLine("lowStreak=$lowStreak")
            appendLine("maxStep=$maxStep")
            appendLine("measurements=$measurements")
            appendLine("lastAction=$lastAction")
            appendLine("lastMeasuredFps=$lastMeasuredFps")
            appendLine("lastMeasuredScale=$lastMeasuredScale")
            appendLine("lastMeasuredRd=$lastMeasuredRd")
            appendLine("bottleneck=$bottleneck")
        }

        companion object {
            /** Fresh ladder anchored at the tuning this session will run with. */
            fun of(scalePercent: Int, renderDistance: Int): State = State(
                scalePercent = clampScale(scalePercent),
                renderDistance = clampRd(renderDistance)
            )

            fun parse(text: String): State? {
                val map = text.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
                    .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
                val scale = map["scalePercent"]?.toIntOrNull() ?: return null
                val rd = map["renderDistance"]?.toIntOrNull() ?: return null
                return State(
                    scalePercent = clampScale(scale),
                    renderDistance = clampRd(rd),
                    step = (map["step"]?.toIntOrNull() ?: 0).coerceIn(MIN_STEP, MAX_STEP),
                    lowStreak = (map["lowStreak"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
                    maxStep = (map["maxStep"]?.toIntOrNull() ?: MAX_STEP).coerceIn(MIN_STEP, MAX_STEP),
                    measurements = (map["measurements"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
                    lastAction = map["lastAction"] ?: "none",
                    lastMeasuredFps = (map["lastMeasuredFps"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
                    lastMeasuredScale = (map["lastMeasuredScale"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
                    lastMeasuredRd = (map["lastMeasuredRd"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
                    bottleneck = map["bottleneck"] ?: "unknown"
                )
            }
        }
    }

    data class Result(
        val state: State,
        val action: Action,
        val bottleneck: BottleneckClassifier.Bottleneck = BottleneckClassifier.Bottleneck.UNKNOWN
    )

    /**
     * Fold one measured window into the ladder. Pure — the caller decides
     * whether to persist the result (an unreadable/crashed session never calls
     * this at all).
     *
     * [holdScaleSteps] is the internal-scaling hold: while the Render Scale
     * mod owns the pixels (surface pinned at 100%), the ladder must not
     * resize anything — two systems scaling at once fight, and the surface
     * scale the classifier would compare against never changes anyway, so
     * its evidence is meaningless in that mode. Scale steps are suppressed
     * (a step-down spends itself on render distance instead, exactly like
     * the CPU-bound spend); render-distance steps still move.
     *
     * [leastQualityLoss] enables the adaptive Potato policy. It takes one rung
     * at a time and, after a cut, requires a meaningful FPS gain before spending
     * another rung. The default remains the original ladder for other tiers and
     * for callers that explicitly want the old aggressive behavior.
     */
    fun fold(
        previous: State,
        averageFps: Int,
        panelHz: Int = 0,
        p1LowFps: Int = averageFps,
        holdScaleSteps: Boolean = false,
        leastQualityLoss: Boolean = false
    ): Result {
        // Stutter-aware slow check: the average can pass while the worst
        // seconds collapse. A 1% low under half the panel (and below the
        // average) counts as a slow session. Callers without percentile data
        // pass p1 == average and get no strikes from this rule.
        val stutterSlow = panelHz in 30..240 && p1LowFps > 0 &&
            p1LowFps < averageFps && p1LowFps * 2 < panelHz
        // What limited the window just measured, from how frame time answered
        // the last scale change. A same-scale window carries no signal and
        // classifies UNKNOWN; the last proven verdict stays in force then
        // (it is one session old, and fresh evidence supersedes it).
        val freshBottleneck = BottleneckClassifier.classify(
            previous = previous.lastMeasurement(),
            current = BottleneckClassifier.Measurement(
                scalePercent = previous.scalePercent,
                averageFps = averageFps,
                renderDistance = previous.renderDistance
            ),
            panelHz = panelHz
        )
        val bottleneck = if (freshBottleneck != BottleneckClassifier.Bottleneck.UNKNOWN) {
            freshBottleneck
        } else {
            runCatching {
                BottleneckClassifier.Bottleneck.valueOf(previous.bottleneck.uppercase())
            }.getOrDefault(BottleneckClassifier.Bottleneck.UNKNOWN)
        }
        val headroomFps = stepUpFps(panelHz)
        val tooSlowFps = stepDownFps(panelHz)
        val previousMeasurement = previous.lastMeasurement()
        val gainSinceLastCut = previousMeasurement?.let { averageFps - it.averageFps } ?: 0
        val requiredGain = previousMeasurement?.let {
            maxOf(MIN_ADAPTIVE_FPS_GAIN, Math.ceil(it.averageFps * ADAPTIVE_FPS_GAIN_RATIO).toInt())
        } ?: MIN_ADAPTIVE_FPS_GAIN
        val currentCutIsCheaper = previousMeasurement?.let {
            previous.scalePercent < it.scalePercent || previous.renderDistance < it.renderDistance
        } == true
        // A previous gain_hold keeps its evidence: the next window measured the
        // same tuning, so its zero gain must not accidentally re-enable cutting.
        val cutDidNotPay = leastQualityLoss &&
            ((previous.lastAction == "down" && currentCutIsCheaper) ||
                previous.lastAction == "gain_hold") &&
            gainSinceLastCut < requiredGain
        // A gain_hold is evidence about one tuning, not a permanent tier-wide ban.
        // Once that tuning has produced the required gain, clear the hold before
        // choosing the next action; otherwise a later ordinary hold would inherit
        // gain_hold and block the next justified cut forever.
        val gainHoldSatisfied = leastQualityLoss && previous.lastAction == "gain_hold" &&
            gainSinceLastCut >= requiredGain
        val measured = previous.copy(
            measurements = previous.measurements + 1,
            lastMeasuredFps = averageFps,
            lastMeasuredScale = previous.scalePercent,
            lastMeasuredRd = previous.renderDistance,
            bottleneck = bottleneck.name.lowercase(),
            lastAction = if (gainHoldSatisfied) "hold" else previous.lastAction
        )
        return when {
            averageFps >= headroomFps && measured.step < measured.maxStep -> {
                // CPU-bound evidence: pixels are not the limit, so the
                // raise spends itself on resolution only. Raising render
                // distance would add meshing work to the side that is
                // already the wall. Under the internal-scaling hold the
                // resolution half is suppressed the same way.
                val raisedScale = if (holdScaleSteps) {
                    measured.scalePercent
                } else {
                    clampScale(measured.scalePercent + SCALE_STEP)
                }
                val raisedRd = if (bottleneck == BottleneckClassifier.Bottleneck.CPU_SIM) {
                    measured.renderDistance
                } else {
                    clampRd(measured.renderDistance + RD_STEP)
                }
                if (holdScaleSteps &&
                    raisedScale == measured.scalePercent && raisedRd == measured.renderDistance
                ) {
                    // Under the internal-scaling hold there is nowhere
                    // legal to spend the headroom (held scale on a
                    // CPU-bound verdict): record the measurement, move
                    // nothing, and do not burn ladder steps pretending.
                    // Without the hold the historical behaviour stands:
                    // clamped raises still count as steps (the ladder's
                    // memory of proven headroom, gated by maxStep).
                    Result(measured.copy(lowStreak = 0), Action.HOLD, bottleneck)
                } else {
                    val next = measured.copy(
                        scalePercent = raisedScale,
                        renderDistance = raisedRd,
                        step = measured.step + 1,
                        lowStreak = 0,
                        lastAction = "up"
                    )
                    Result(next, Action.STEP_UP, bottleneck)
                }
            }

            cutDidNotPay -> {
                // The last cut did not buy enough frames. Keep the current tuning
                // and stop spending quality on another rung until a later window
                // proves headroom or a meaningful gain. This is intentionally a
                // hold, not a blind restoration that can ping-pong between two settings.
                Result(
                    measured.copy(lowStreak = 0, lastAction = "gain_hold"),
                    Action.HOLD,
                    bottleneck
                )
            }

            averageFps < tooSlowFps || stutterSlow -> {
                val streak = measured.lowStreak + 1
                // Severe miss (under half the panel): one window is verdict
                // enough. Waiting for a second 60 s window at ~25 FPS is two
                // minutes of slideshow to learn what the first minute said.
                val severe = panelHz in 30..240 && averageFps * 2 < panelHz
                if ((streak >= LOW_STREAK_TO_STEP_DOWN || severe) && measured.step > MIN_STEP) {
                    // Severe misses step twice (see the class doc): the tuning that
                    // produced ~20 FPS on a 60 Hz panel is not one notch too heavy,
                    // it is two. Clamps keep the double step inside playable bounds.
                    // Adaptive Potato never jumps two quality rungs in one window:
                    // a severe reading is a reason to measure the next rung, not
                    // permission to discard two rungs before seeing any FPS answer.
                    val stepsDown = if (severe && !leastQualityLoss) 2 else 1
                    // Bottleneck-aware spend of the step: when the evidence says
                    // frame time ignored the last scale change, cutting pixels
                    // again only makes the game smaller at the same FPS. Hold
                    // the scale and spend the step on render distance — the
                    // CPU-side lever — instead. At the RD floor there is
                    // nothing left to hold for, so the normal cut takes over.
                    val cpuLimited = bottleneck == BottleneckClassifier.Bottleneck.CPU_SIM &&
                        measured.renderDistance > MIN_RD
                    val next = measured.copy(
                        // The internal-scaling hold spends the step on
                        // render distance exactly like the CPU-bound case:
                        // the scale belongs to the mod this session.
                        scalePercent = if (cpuLimited || holdScaleSteps) {
                            measured.scalePercent
                        } else {
                            clampScale(measured.scalePercent - SCALE_STEP * stepsDown)
                        },
                        renderDistance = clampRd(measured.renderDistance - RD_STEP * stepsDown),
                        step = (measured.step - stepsDown).coerceAtLeast(MIN_STEP),
                        lowStreak = 0,
                        // A raise we had to undo is a ceiling for this phone: do
                        // not walk back into the setting that just collapsed.
                        maxStep = if (measured.lastAction == "up") {
                            (measured.step - stepsDown).coerceIn(MIN_STEP, MAX_STEP)
                        } else {
                            measured.maxStep
                        },
                        lastAction = "down"
                    )
                    Result(next, Action.STEP_DOWN, bottleneck)
                } else {
                    Result(
                        measured.copy(lowStreak = streak.coerceAtMost(LOW_STREAK_TO_STEP_DOWN)),
                        Action.HOLD,
                        bottleneck
                    )
                }
            }

            else -> Result(measured.copy(lowStreak = 0), Action.HOLD, bottleneck)
        }
    }

    fun fileIn(instanceDir: File): File = File(instanceDir, FILE_NAME)

    fun readState(instanceDir: File): State? {
        val file = fileIn(instanceDir)
        if (!file.isFile) return null
        return runCatching { State.parse(file.readText()) }.getOrNull()
    }

    fun writeState(instanceDir: File, state: State): Boolean =
        runCatching {
            fileIn(instanceDir).apply { parentFile?.mkdirs() }.writeText(state.toFile())
            true
        }.getOrDefault(false)

    /**
     * Launcher-side: the tuning this session should actually use. Returns null
     * when there is no ladder or it already matches [scalePercent] /
     * [renderDistance] (nothing to say to the player).
     */
    fun pendingTuning(
        instanceDir: File,
        scalePercent: Int,
        renderDistance: Int
    ): State? = readState(instanceDir)?.takeIf {
        it.scalePercent != scalePercent || it.renderDistance != renderDistance
    }

    fun clampScale(value: Int): Int = value.coerceIn(MIN_SCALE, MAX_SCALE)

    fun clampRd(value: Int): Int = value.coerceIn(MIN_RD, MAX_RD)

    /** Human line for the performance card / banner. */
    fun describe(result: Result, averageFps: Int, panelHz: Int = 0): String {
        val s = result.state
        val tooSlowFps = stepDownFps(panelHz)
        if (s.lastAction == "gain_hold") {
            return "Measured $averageFps FPS — the last quality cut bought too few FPS, " +
                "so Kryon is holding ${s.scalePercent}% scale and ${s.renderDistance} chunks " +
                "instead of taking more quality loss."
        }
        // At the floor there is nothing left to cut. Saying "holding" would hide the one
        // fact the player needs: this profile, on this phone, does not reach the panel.
        if (result.action == Action.HOLD && averageFps < tooSlowFps && s.step <= MIN_STEP) {
            return "Measured $averageFps FPS — already at the heaviest cut Kryon will make " +
                "(${s.scalePercent}% scale, ${s.renderDistance} chunks)" +
                if (panelHz in 30..240) "; this profile does not reach ${panelHz} FPS on this phone." else "."
        }
        return when (result.action) {
            Action.STEP_UP ->
                if (result.bottleneck == BottleneckClassifier.Bottleneck.CPU_SIM) {
                    "Measured $averageFps FPS — headroom found, and resolution is not this " +
                        "phone's limit, so next launch renders at ${s.scalePercent}% scale " +
                        "(render distance held at ${s.renderDistance} chunks)."
                } else {
                    "Measured $averageFps FPS — headroom found, next launch renders at " +
                        "${s.scalePercent}% scale and ${s.renderDistance} chunks."
                }

            Action.STEP_DOWN ->
                if (result.bottleneck == BottleneckClassifier.Bottleneck.CPU_SIM) {
                    "Measured $averageFps FPS — too slow, and resolution cuts stopped " +
                        "helping on this phone (CPU-bound), so next launch holds " +
                        "${s.scalePercent}% scale and trims render distance to " +
                        "${s.renderDistance} chunks."
                } else {
                    "Measured $averageFps FPS — too slow, next launch renders at " +
                        "${s.scalePercent}% scale and ${s.renderDistance} chunks."
                }

            Action.HOLD ->
                "Measured $averageFps FPS — holding ${s.scalePercent}% scale and " +
                    "${s.renderDistance} chunks."
        }
    }
}
