package com.kryon.launcher.game

import android.os.SystemClock
import com.kryon.launcher.core.runtime.PvpAimSnap
import org.lwjgl.glfw.CallbackBridge

/**
 * Kryon PVP HUD input mirror (ROADMAP Phase 3).
 *
 * The GLFW bridge is engine-side and exposes no pressed-button state, so every
 * Kryon mouse-button send routes through [mouseButton] — same call, plus a
 * timestamped click log for the CPS counter and live down-state for the
 * LMB/RMB keycaps. Keystrokes read the activity's existing `heldGlfwKeys`
 * set (the HUD polls it — a plain MutableSet is not snapshot state, so the
 * HUD keeps its own recomposition trigger).
 *
 * CPS = clicks whose press landed inside the trailing1-second window; the
 * window is pruned on read, so an idle HUD costs nothing.
 */
object PvpHudState {

    // GLFW3 mouse button codes — private copy, same convention as
    // BedrockControlsOverlay/BedrockTouchInput (each keeps its own).
    private const val GLFW_MOUSE_LEFT = 0
    private const val GLFW_MOUSE_RIGHT = 1

    val leftDown = androidx.compose.runtime.mutableStateOf(false)
    val rightDown = androidx.compose.runtime.mutableStateOf(false)

    private const val CPS_WINDOW_MS = 1000L
    private const val MAX_STAMPS = 32
    private val leftStamps = ArrayDeque<Long>()
    private val rightStamps = ArrayDeque<Long>()

    /** Drop-in replacement for `CallbackBridge.sendMouseButton` + HUD mirror. */
    fun mouseButton(glfwButton: Int, pressed: Boolean) {
        CallbackBridge.sendMouseButton(glfwButton, pressed)
        val now = SystemClock.elapsedRealtime()
        when (glfwButton) {
            // GLFW_MOUSE_LEFT =0, GLFW_MOUSE_RIGHT =1 (glfw3 constants).
            0 -> {
                leftDown.value = pressed
                if (pressed) stamp(leftStamps, now)
            }

            1 -> {
                rightDown.value = pressed
                if (pressed) stamp(rightStamps, now)
            }
        }
    }

    fun leftCps(): Int = cps(leftStamps)
    fun rightCps(): Int = cps(rightStamps)

    // Input paths can arrive off the main thread (key listeners); the HUD
    // reads on the main thread — synchronize per-deque so a click landing
    // during a CPS read can never corrupt the queue.
    private fun stamp(stamps: ArrayDeque<Long>, now: Long) = synchronized(stamps) {
        stamps.addLast(now)
        if (stamps.size > MAX_STAMPS) stamps.removeFirst()
    }

    private fun cps(stamps: ArrayDeque<Long>): Int = synchronized(stamps) {
        val cutoff = SystemClock.elapsedRealtime() - CPS_WINDOW_MS
        while (stamps.isNotEmpty() && stamps.first() < cutoff) stamps.removeFirst()
        stamps.size
    }

    // ------------------------------------------------------------------
    // PVP Mode smart-aim engine: hold attack/place, tap anywhere → the aim
    // snaps to the tap and the action lands there — while the button is
    // held ONLY, so survival mining/breaking is untouched whenever the
    // buttons are not held (and the whole engine is off outside PVP Mode).
    // ------------------------------------------------------------------

    /** True while the attack button is held: taps become snap-aim + hit. */
    @Volatile
    var pvpAttackArmed: Boolean = false
        private set

    /** True while the place button is held: taps become snap-aim + one place. */
    @Volatile
    var pvpUseArmed: Boolean = false
        private set

    /** True while this engine currently holds the left mouse button for the attack. */
    @Volatile
    var pvpAttackEngaged: Boolean = false
        private set

    fun pvpPressAttack() {
        pvpAttackArmed = true
    }

    fun pvpPressUse() {
        pvpUseArmed = true
    }

    /** Releasing attack drops a smart-held hit immediately — the game ticks it away. */
    fun pvpReleaseAttack() {
        pvpAttackArmed = false
        if (pvpAttackEngaged) {
            pvpAttackEngaged = false
            mouseButton(GLFW_MOUSE_LEFT, false)
        }
    }

    fun pvpReleaseUse() {
        pvpUseArmed = false
    }

    /** Exit / surface teardown: never leave a smart-held button down. */
    fun resetPvp() {
        pvpReleaseAttack()
        pvpReleaseUse()
    }

    /**
     * One PVP tap: snap the aim to the touch point (same frame, same channel
     * the look path uses), count it in the CPS HUD, then act —
     *   • attack held: engage a held left-button until the attack button is
     *     released (the game's own tick loop lands the hits while held);
     *   • place held: fire exactly one right-button place per tap.
     * Returns false when neither button is held so the caller can suppress
     * the regular touch path (PVP Mode does: a bare tap does nothing).
     */
    fun pvpSmartTouch(
        gx: Float,
        gy: Float,
        gameW: Int,
        gameH: Int,
        fovDegrees: Float,
        sensitivity: Float,
        invertYMouse: Boolean
    ): Boolean {
        if (!pvpAttackArmed && !pvpUseArmed) return false
        val (dx, dy) = PvpAimSnap.deltaCounts(gx, gy, gameW, gameH, fovDegrees, sensitivity, invertYMouse)
        if (dx != 0f || dy != 0f) CallbackBridge.sendCursorDelta(dx, dy)
        val now = SystemClock.elapsedRealtime()
        if (pvpAttackArmed) {
            stamp(leftStamps, now)
            if (!pvpAttackEngaged) {
                pvpAttackEngaged = true
                mouseButton(GLFW_MOUSE_LEFT, true)
            }
        } else {
            stamp(rightStamps, now)
            mouseButton(GLFW_MOUSE_RIGHT, true)
            mouseButton(GLFW_MOUSE_RIGHT, false)
        }
        return true
    }
}
