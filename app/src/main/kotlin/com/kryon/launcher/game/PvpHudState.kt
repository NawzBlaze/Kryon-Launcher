package com.kryon.launcher.game

import org.lwjgl.glfw.CallbackBridge

/**
 * The one place Kryon sends a mouse button to the engine.
 *
 * Exists as a seam, not as state: the GLFW bridge is engine-side and exposes no
 * pressed-button state, so every touch that means "click" routes through [mouseButton]
 * and nothing else in the HUD has to know how the bridge is called. The CPS counters and
 * LMB/RMB state that used to live here were removed with the widgets that displayed them.
 */
object PvpHudState {

    /** Drop-in replacement for `CallbackBridge.sendMouseButton`. */
    fun mouseButton(glfwButton: Int, pressed: Boolean) {
        CallbackBridge.sendMouseButton(glfwButton, pressed)
    }
}
