package com.kryon.launcher.game

import android.os.SystemClock
import org.lwjgl.glfw.CallbackBridge

/**
 * Mouse-button input mirror with CPS windows (shared input plumbing).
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

}
