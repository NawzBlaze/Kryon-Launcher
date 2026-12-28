package com.kryon.launcher.core.runtime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The silent-exit regression: a Potato boot dies quietly inside JLI_Launch,
 * the fail-safe reads 20 s of silence as a hang, aborts, and erases the
 * checkpoint — the player is back home with no report and no rescue retry.
 * These cases pin the stage-aware thresholds that keep a slow-but-progressing
 * boot alive while still giving up on a genuinely wedged one (with a report).
 */
class BootWatchdogPolicyTest {

    @Test
    fun `a quiet JLI hand-off survives far past the old 20 second abort`() {
        // The exact field shape: activity is 40 s old, JLI_Launch has been
        // silent for 25 s (VM init + first mod scan on slow flash). The old
        // watchdog killed this launch; the new one must not.
        assertFalse(
            BootWatchdogPolicy.shouldAbortPreFrame(
                ageMs = 40_000,
                silentMs = 25_000,
                stageText = "Calling VMLauncher.launchJVM / JLI_Launch",
                firstFrameRendered = false,
                jvmExitedCode = null
            )
        )
        assertFalse(
            BootWatchdogPolicy.shouldAbortPreFrame(
                ageMs = 90_000,
                silentMs = 60_000,
                stageText = "Calling VMLauncher.launchJVM / JLI_Launch",
                firstFrameRendered = false,
                jvmExitedCode = null
            )
        )
    }

    @Test
    fun `a genuinely wedged JLI hand-off is still aborted, just later`() {
        assertTrue(
            BootWatchdogPolicy.shouldAbortPreFrame(
                ageMs = 180_000,
                silentMs = BootWatchdogPolicy.JLI_SILENT_ABORT_MS,
                stageText = "Calling VMLauncher.launchJVM / JLI_Launch",
                firstFrameRendered = false,
                jvmExitedCode = null
            )
        )
    }

    @Test
    fun `early host-side stages abort sooner than the JLI stretch`() {
        assertFalse(
            BootWatchdogPolicy.shouldAbortPreFrame(
                ageMs = 60_000,
                silentMs = 30_000,
                stageText = "Checking Java launcher and loading JRE libraries",
                firstFrameRendered = false,
                jvmExitedCode = null
            )
        )
        assertTrue(
            BootWatchdogPolicy.shouldAbortPreFrame(
                ageMs = 60_000,
                silentMs = BootWatchdogPolicy.EARLY_SILENT_ABORT_MS,
                stageText = "Checking Java launcher and loading JRE libraries",
                firstFrameRendered = false,
                jvmExitedCode = null
            )
        )
    }

    @Test
    fun `the minimum-age guard covers the quiet stretch before the JVM exists`() {
        assertFalse(
            BootWatchdogPolicy.shouldAbortPreFrame(
                ageMs = BootWatchdogPolicy.MIN_BOOT_AGE_MS - 1,
                silentMs = 600_000,
                stageText = "Game activity setup",
                firstFrameRendered = false,
                jvmExitedCode = null
            )
        )
    }

    @Test
    fun `a rendered frame or a reported exit is never watchdog-aborted`() {
        assertFalse(
            BootWatchdogPolicy.shouldAbortPreFrame(
                ageMs = 600_000,
                silentMs = 600_000,
                stageText = "Calling VMLauncher.launchJVM / JLI_Launch",
                firstFrameRendered = true,
                jvmExitedCode = null
            )
        )
        assertFalse(
            BootWatchdogPolicy.shouldAbortPreFrame(
                ageMs = 600_000,
                silentMs = 600_000,
                stageText = "Calling VMLauncher.launchJVM / JLI_Launch",
                firstFrameRendered = false,
                jvmExitedCode = 0
            )
        )
    }

    @Test
    fun `post-frame aborts need the full zero window and the focus`() {
        // Shader compile / world load pinning FPS to 0 for 25 s is normal on
        // weak silicon; the old 20 s leg killed those sessions.
        assertFalse(
            BootWatchdogPolicy.shouldAbortPostFrame(
                zeroMs = 25_000,
                hasWindowFocus = true,
                firstFrameRendered = true,
                jvmExitedCode = null
            )
        )
        assertTrue(
            BootWatchdogPolicy.shouldAbortPostFrame(
                zeroMs = BootWatchdogPolicy.POST_FRAME_ZERO_FPS_MS,
                hasWindowFocus = true,
                firstFrameRendered = true,
                jvmExitedCode = null
            )
        )
        assertFalse(
            BootWatchdogPolicy.shouldAbortPostFrame(
                zeroMs = 600_000,
                hasWindowFocus = false,
                firstFrameRendered = true,
                jvmExitedCode = null
            )
        )
        assertFalse(
            BootWatchdogPolicy.shouldAbortPostFrame(
                zeroMs = 600_000,
                hasWindowFocus = true,
                firstFrameRendered = false,
                jvmExitedCode = null
            )
        )
    }

    @Test
    fun `checkpoint recovery tolerates a live process but not a stale heartbeat`() {
        // Fresh heartbeat + listed process: the boot is alive (the launcher
        // process may have been restarted underneath it) — keep the checkpoint.
        assertFalse(BootWatchdogPolicy.shouldRecoverCheckpoint(gameProcessAlive = true, checkpointAgeMs = 5_000))
        // Listed process, but nobody has touched the checkpoint in minutes:
        // a zombie entry outliving a dead :game must not suppress the report.
        assertTrue(
            BootWatchdogPolicy.shouldRecoverCheckpoint(
                gameProcessAlive = true,
                checkpointAgeMs = BootWatchdogPolicy.STALE_CHECKPOINT_MS + 1
            )
        )
        // Process gone: recover immediately, whatever the heartbeat age.
        assertTrue(BootWatchdogPolicy.shouldRecoverCheckpoint(gameProcessAlive = false, checkpointAgeMs = 0L))
    }

    @Test
    fun `a clean exit before the first frame is still a launch failure`() {
        // JLI can return 0 after an engine/window init failure. The old
        // return-path cleared the checkpoint on code 0 and the launch failed
        // with no report at all.
        assertTrue(BootWatchdogPolicy.isLaunchFailure(exitCode = 0, isSignal = false, firstFrameRendered = false))
        assertFalse(BootWatchdogPolicy.isLaunchFailure(exitCode = 0, isSignal = false, firstFrameRendered = true))
        assertTrue(BootWatchdogPolicy.isLaunchFailure(exitCode = 1, isSignal = false, firstFrameRendered = true))
        assertTrue(BootWatchdogPolicy.isLaunchFailure(exitCode = 0, isSignal = true, firstFrameRendered = true))
    }
}
