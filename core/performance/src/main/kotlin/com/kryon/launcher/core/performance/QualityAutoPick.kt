package com.kryon.launcher.core.performance

import java.io.File

/**
 * Measured-FPS auto quality ladder.
 *
 * The launcher already measures a real 60-second window of engine frames on
 * first launch ([com.kryon.launcher.core.runtime.BenchmarkRecorder]). Until now
 * that number only fed the renderer A/B and the performance card — the player
 * still had to guess at the right render scale. This closes the loop: the
 * `:game` process writes the ladder state next to the benchmark, and the
 * launcher applies it on the following launch (video settings can only change
 * between sessions).
 *
 * Steps are relative to the tuning the phone was actually measured at, and the
 * state file carries the absolute values so re-applying is idempotent:
 *
 * - avg >= [STEP_UP_FPS] and not already raised past what this phone has
 *   proven stable -> +1 step (scale +8%, render distance +1 chunk).
 * - avg < [STEP_DOWN_FPS] on [LOW_STREAK_TO_STEP_DOWN] sessions in a row -> -1 step.
 * - anything in between -> hold. That band is deliberate: a single slow session
 *   is usually a world load, not a permanent verdict.
 *
 * A raise that is immediately followed by a drop lowers [State.maxStep], so the
 * ladder cannot ping-pong between a setting that looked fine in a quiet moment
 * and one that collapses in a village. Deleting `quality_ladder.txt` resets
 * everything and lets a future build re-measure from scratch.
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

    /** Measured average at or above this is headroom: spend it. */
    const val STEP_UP_FPS = 40

    /** Measured average below this is a slideshow: cut. */
    const val STEP_DOWN_FPS = 25

    /** Consecutive slow sessions before a step down, so loading spikes do not count. */
    const val LOW_STREAK_TO_STEP_DOWN = 2

    /** How far the ladder may walk in either direction. */
    const val MIN_STEP = -2
    const val MAX_STEP = 2

    const val SCALE_STEP = 8
    const val RD_STEP = 1

    const val MIN_SCALE = 45
    const val MAX_SCALE = 100
    const val MIN_RD = 4
    const val MAX_RD = 12

    /** Stop measuring after this many windows; the ladder has found its level. */
    const val MAX_MEASUREMENTS = 4

    enum class Action { STEP_UP, HOLD, STEP_DOWN }

    data class State(
        val scalePercent: Int,
        val renderDistance: Int,
        val step: Int = 0,
        val lowStreak: Int = 0,
        val maxStep: Int = MAX_STEP,
        val measurements: Int = 0,
        val lastAction: String = "none"
    ) {
        /** True while another measurement window could still change something. */
        val wantsAnotherMeasurement: Boolean
            get() = measurements < MAX_MEASUREMENTS &&
                (step < maxStep || step > MIN_STEP)

        fun toFile(): String = buildString {
            appendLine("version=1")
            appendLine("scalePercent=$scalePercent")
            appendLine("renderDistance=$renderDistance")
            appendLine("step=$step")
            appendLine("lowStreak=$lowStreak")
            appendLine("maxStep=$maxStep")
            appendLine("measurements=$measurements")
            appendLine("lastAction=$lastAction")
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
                    lastAction = map["lastAction"] ?: "none"
                )
            }
        }
    }

    data class Result(val state: State, val action: Action)

    /**
     * Fold one measured window into the ladder. Pure — the caller decides
     * whether to persist the result (an unreadable/crashed session never calls
     * this at all).
     */
    fun fold(previous: State, averageFps: Int): Result {
        val measured = previous.copy(measurements = previous.measurements + 1)
        return when {
            averageFps >= STEP_UP_FPS && measured.step < measured.maxStep -> {
                val next = measured.copy(
                    scalePercent = clampScale(measured.scalePercent + SCALE_STEP),
                    renderDistance = clampRd(measured.renderDistance + RD_STEP),
                    step = measured.step + 1,
                    lowStreak = 0,
                    lastAction = "up"
                )
                Result(next, Action.STEP_UP)
            }

            averageFps < STEP_DOWN_FPS -> {
                val streak = measured.lowStreak + 1
                if (streak >= LOW_STREAK_TO_STEP_DOWN && measured.step > MIN_STEP) {
                    val next = measured.copy(
                        scalePercent = clampScale(measured.scalePercent - SCALE_STEP),
                        renderDistance = clampRd(measured.renderDistance - RD_STEP),
                        step = measured.step - 1,
                        lowStreak = 0,
                        // A raise we had to undo is a ceiling for this phone: do
                        // not walk back into the setting that just collapsed.
                        maxStep = if (measured.lastAction == "up") measured.step - 1 else measured.maxStep,
                        lastAction = "down"
                    )
                    Result(next, Action.STEP_DOWN)
                } else {
                    Result(
                        measured.copy(lowStreak = streak.coerceAtMost(LOW_STREAK_TO_STEP_DOWN)),
                        Action.HOLD
                    )
                }
            }

            else -> Result(measured.copy(lowStreak = 0), Action.HOLD)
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
    fun describe(result: Result, averageFps: Int): String {
        val s = result.state
        return when (result.action) {
            Action.STEP_UP ->
                "Measured $averageFps FPS — headroom found, next launch renders at " +
                    "${s.scalePercent}% scale and ${s.renderDistance} chunks."

            Action.STEP_DOWN ->
                "Measured $averageFps FPS — too slow, next launch renders at " +
                    "${s.scalePercent}% scale and ${s.renderDistance} chunks."

            Action.HOLD ->
                "Measured $averageFps FPS — holding ${s.scalePercent}% scale and " +
                    "${s.renderDistance} chunks."
        }
    }
}
