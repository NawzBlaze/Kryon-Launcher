package com.kryon.launcher.core.runtime

/**
 * When Kryon may give up on a boot that has produced no frame yet.
 *
 * The old fail-safe aborted after 20 s of silence (30 s minimum age). That
 * assumed a healthy boot streams JVM log lines continuously — true on a fast
 * phone, false on the Potato class this launcher exists for: JLI/hand-off,
 * class verification, mod scanning and the first big GCs on slow flash can
 * all sit quiet for far longer than 20 s while making real progress. Killing
 * those launches read as "Starting JVM… then it just closed", and because the
 * abort erased the launch checkpoint, the launcher-side recovery never even
 * learned the launch had failed.
 *
 * The policy here is stage-aware: the quiet stretch *inside* JLI_Launch (no
 * JVM stdout exists yet to reset the clock) gets minutes, early host-side
 * stages get less, and any boot mark or log line resets the silence clock, so
 * a slow-but-progressing device is never aborted. The post-frame leg (frames
 * existed, then the counter sat at 0) gets a longer window too: shader
 * compiles and world loads legitimately pin FPS to 0 for tens of seconds on
 * weak silicon.
 *
 * Pure Kotlin, no Android types — the thresholds are unit-tested, not tuned
 * on a phone.
 */
object BootWatchdogPolicy {

    /** No abort before the activity has even had time to reach the JVM. */
    const val MIN_BOOT_AGE_MS = 30_000L

    /** Silence tolerated in early host-side stages (env, dlopen, exit hook). */
    const val EARLY_SILENT_ABORT_MS = 45_000L

    /**
     * Silence tolerated while the stage is the JLI hand-off. Inside
     * `launchJVM` there is no stdout to stream: VM init, class verification
     * and the first mod scan on a 2 GB phone routinely exceed the old 20 s
     * budget, so this leg waits two full minutes of *complete* silence.
     */
    const val JLI_SILENT_ABORT_MS = 120_000L

    /** Continuous 0 FPS (with focus) tolerated after the first frame. */
    const val POST_FRAME_ZERO_FPS_MS = 45_000L

    /**
     * A pre-frame checkpoint with no heartbeat for this long is treated as a
     * dead game process even if the OS still lists `:game` (zombie entries
     * outlive the process on some OEM builds). Heartbeats land every ~10 s
     * while the boot is alive, so 90 s of quiet means nobody is home.
     */
    const val STALE_CHECKPOINT_MS = 90_000L

    private val JLI_STAGE_MARKERS = listOf("launchjvm", "jli_launch", "calling vmlauncher")

    /** True when [stageText] is the JVM hand-off stretch with no stdout yet. */
    fun isJliStage(stageText: String): Boolean {
        val lower = stageText.lowercase()
        return JLI_STAGE_MARKERS.any { it in lower }
    }

    /**
     * Whether a pre-frame boot should be aborted as hung.
     *
     * @param ageMs time since the game activity was created
     * @param silentMs time since the last boot mark or JVM log line
     * @param stageText the current launch-stage label
     * @param firstFrameRendered a frame reached the surface — never abort
     * @param jvmExitedCode non-null once the JVM reported an exit — the exit
     *   path owns the diagnosis from here, never the watchdog
     */
    fun shouldAbortPreFrame(
        ageMs: Long,
        silentMs: Long,
        stageText: String,
        firstFrameRendered: Boolean,
        jvmExitedCode: Int?
    ): Boolean {
        if (firstFrameRendered || jvmExitedCode != null) return false
        if (ageMs < MIN_BOOT_AGE_MS || silentMs < 0L) return false
        val threshold = if (isJliStage(stageText)) JLI_SILENT_ABORT_MS else EARLY_SILENT_ABORT_MS
        return silentMs >= threshold
    }

    /**
     * Whether a post-frame session should be aborted as wedged. Requires the
     * window focus (a backgrounded game reporting 0 FPS is not a failure) and
     * a full [POST_FRAME_ZERO_FPS_MS] of measured 0 FPS in a row.
     */
    fun shouldAbortPostFrame(
        zeroMs: Long,
        hasWindowFocus: Boolean,
        firstFrameRendered: Boolean,
        jvmExitedCode: Int?
    ): Boolean {
        if (!firstFrameRendered || jvmExitedCode != null || !hasWindowFocus) return false
        return zeroMs >= POST_FRAME_ZERO_FPS_MS
    }

    /**
     * Whether a surviving pre-frame checkpoint should be recovered as a
     * failed launch. A missing process is enough on its own; a listed process
     * only counts as alive while its checkpoint heartbeat is fresh.
     */
    fun shouldRecoverCheckpoint(gameProcessAlive: Boolean, checkpointAgeMs: Long): Boolean {
        if (!gameProcessAlive) return true
        return checkpointAgeMs > STALE_CHECKPOINT_MS
    }

    /**
     * Whether a JVM exit counts as a failed launch that must leave a report
     * and arm the one-shot rescue retry: any exit before the first frame
     * (even code 0 — the engine can return cleanly after a window/renderer
     * init failure), or any non-clean exit / signal at any time.
     */
    fun isLaunchFailure(
        exitCode: Int,
        isSignal: Boolean,
        firstFrameRendered: Boolean
    ): Boolean = isSignal || exitCode != 0 || !firstFrameRendered
}
