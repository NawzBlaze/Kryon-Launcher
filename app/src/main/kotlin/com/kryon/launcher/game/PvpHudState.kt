package com.kryon.launcher.game

import android.os.SystemClock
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

    private fun stamp(stamps: ArrayDeque<Long>, now: Long) {
        stamps.addLast(now)
        if (stamps.size > MAX_STAMPS) stamps.removeFirst()
    }

    private fun cps(stamps: ArrayDeque<Long>): Int {
        val cutoff = SystemClock.elapsedRealtime() - CPS_WINDOW_MS
        while (stamps.isNotEmpty() && stamps.first() < cutoff) stamps.removeFirst()
        return stamps.size
    }
}
