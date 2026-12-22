package com.kryon.launcher.game

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import com.kryon.launcher.core.runtime.SurfaceScaleHelper
import org.lwjgl.glfw.CallbackBridge
import kotlin.math.abs
import kotlin.math.hypot

private const val GLFW_MOUSE_LEFT = 0
private const val GLFW_MOUSE_RIGHT = 1

/**
 * Unified Bedrock-parity touch input modifier for the Minecraft SurfaceView:
 * - In menus (`!CallbackBridge.isGrabbing`): tap = left click, drag = left-drag,
 *   long press = right click (split stack), two-finger drag = scroll wheel.
 * - In world (`CallbackBridge.isGrabbing`): drag = camera look, quick tap = right-click
 *   (place/use/interact), hold-still (>= 300ms) = left-click hold (mine/attack) until release.
 */
fun Modifier.bedrockGameTouchInput(
    editMode: Boolean,
    hostBridgeLoaded: Boolean,
    lookSensitivity: Float,
    invertY: Boolean,
    touchToInteract: Boolean = true,
    // PVP Mode smart aim (per-instance, read from the launch config).
    pvpMode: Boolean = false,
    pvpSmartAim: Boolean = true,
    aimFovDegrees: Float = 70f,
    aimSensitivity: Float = 0.5f,
    aimInvertYMouse: Boolean = false,
    onMenuTapCompleted: () -> Unit = {}
): Modifier = pointerInput(
    editMode, hostBridgeLoaded, lookSensitivity, invertY, touchToInteract,
    pvpMode, pvpSmartAim, aimFovDegrees, aimSensitivity, aimInvertYMouse
) {
    if (editMode || !hostBridgeLoaded) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val viewW = size.width.toFloat().coerceAtLeast(1f)
        val viewH = size.height.toFloat().coerceAtLeast(1f)
        val gameW = CallbackBridge.windowWidth.coerceAtLeast(1)
        val gameH = CallbackBridge.windowHeight.coerceAtLeast(1)

        if (!CallbackBridge.isGrabbing) {
            val (gx, gy) = SurfaceScaleHelper.viewToGameCoords(
                down.position.x, down.position.y, viewW, viewH, gameW, gameH
            )
            CallbackBridge.sendCursorPos(gx, gy)
            val downTimeMs = System.currentTimeMillis()
            var prevPos = down.position
            var movedSignificantly = false
            var leftButtonDown = false
            var rightClickSent = false
            var scrollPrevY = 0f
            var isScrolling = false
            var didMultiTouchScroll = false

            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (event.changes.size >= 2) {
                        val avgY = event.changes.map { it.position.y }.average().toFloat()
                        if (!isScrolling) {
                            isScrolling = true
                            didMultiTouchScroll = true
                            scrollPrevY = avgY
                        } else {
                            val dy = avgY - scrollPrevY
                            scrollPrevY = avgY
                            if (abs(dy) >= 1f) {
                                CallbackBridge.sendScroll(0.0, (dy / 24f).toDouble())
                            }
                        }
                        event.changes.forEach { it.consume() }
                        continue
                    }
                    isScrolling = false
                    if (didMultiTouchScroll) {
                        if (!change.pressed) break
                        continue
                    }
                    val (cx, cy) = SurfaceScaleHelper.viewToGameCoords(
                        change.position.x, change.position.y, viewW, viewH, gameW, gameH
                    )
                    if (!change.pressed) {
                        if (!movedSignificantly) {
                            CallbackBridge.sendCursorPos(gx, gy)
                        } else {
                            CallbackBridge.sendCursorPos(cx, cy)
                        }
                        if (!rightClickSent) {
                            if (!leftButtonDown) {
                                PvpHudState.mouseButton(GLFW_MOUSE_LEFT, true)
                            }
                            PvpHudState.mouseButton(GLFW_MOUSE_LEFT, false)
                            if (!movedSignificantly) {
                                onMenuTapCompleted()
                            }
                        }
                        break
                    }
                    val distFromDown = hypot(
                        change.position.x - down.position.x,
                        change.position.y - down.position.y
                    )
                    if (!movedSignificantly && distFromDown > 12f) {
                        movedSignificantly = true
                        if (!rightClickSent && !leftButtonDown) {
                            PvpHudState.mouseButton(GLFW_MOUSE_LEFT, true)
                            leftButtonDown = true
                        }
                    }
                    if (!movedSignificantly && !rightClickSent &&
                        System.currentTimeMillis() - downTimeMs >= 380L
                    ) {
                        rightClickSent = true
                        CallbackBridge.sendCursorPos(cx, cy)
                        PvpHudState.mouseButton(GLFW_MOUSE_RIGHT, true)
                        PvpHudState.mouseButton(GLFW_MOUSE_RIGHT, false)
                    }
                    if (change.position != prevPos) {
                        CallbackBridge.sendCursorPos(cx, cy)
                        prevPos = change.position
                    }
                }
            } finally {
                if (leftButtonDown) {
                    PvpHudState.mouseButton(GLFW_MOUSE_LEFT, false)
                }
            }
        } else {
            // In-world grabbed camera mode: look + Bedrock touch-to-interact (tap = use/place, hold = mine/attack).
            // PVP Mode replaces the tap/hold semantics with the smart-aim engine
            // (hold attack/place + tap = aim snaps there and acts; bare taps do nothing).
            val sensitivity = lookSensitivity.coerceIn(0.1f, 5.0f)
            val downTimeMs = System.currentTimeMillis()
            var prevPos = down.position
            var movedSignificantly = false
            var miningHoldActive = false
            val pvp = pvpMode && pvpSmartAim
            val (downGx, downGy) = SurfaceScaleHelper.viewToGameCoords(
                down.position.x, down.position.y, viewW, viewH, gameW, gameH
            )
            fun pvpSnap() = PvpHudState.pvpSmartTouch(
                downGx, downGy, size.width, size.height,
                aimFovDegrees, aimSensitivity, aimInvertYMouse
            )

            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val distFromDown = hypot(
                        change.position.x - down.position.x,
                        change.position.y - down.position.y
                    )
                    if (distFromDown > 14f) {
                        movedSignificantly = true
                    }

                    if (!change.pressed) {
                        val elapsed = System.currentTimeMillis() - downTimeMs
                        if (pvp) {
                            // PVP Mode: only a held action button turns a tap into
                            // snap-aim + act; a bare tap does nothing (the regular
                            // tap-place path is suspended for this mode — spec).
                            if (!movedSignificantly && !miningHoldActive) pvpSnap()
                        } else if (touchToInteract && !movedSignificantly && !miningHoldActive && elapsed < 260L) {
                            // Bedrock tap: Use / Place / Interact
                            PvpHudState.mouseButton(GLFW_MOUSE_RIGHT, true)
                            PvpHudState.mouseButton(GLFW_MOUSE_RIGHT, false)
                        }
                        break
                    }

                    if (touchToInteract && !movedSignificantly && !miningHoldActive &&
                        System.currentTimeMillis() - downTimeMs >= 300L
                    ) {
                        if (pvp) {
                            // PVP Mode: a held stationary finger mines/acts at its
                            // spot only while the attack button is held (armed).
                            if (PvpHudState.pvpAttackArmed) {
                                miningHoldActive = true
                                pvpSnap()
                            }
                        } else {
                            // Bedrock hold: Mine / Attack continuously until finger lifts
                            miningHoldActive = true
                            PvpHudState.mouseButton(GLFW_MOUSE_LEFT, true)
                        }
                    }

                    if (event.type == PointerEventType.Move) {
                        val rawDx = (change.position.x - prevPos.x) * (gameW / viewW)
                        val rawDy = (change.position.y - prevPos.y) * (gameH / viewH)
                        val dx = rawDx * sensitivity
                        val dy = if (invertY) -rawDy * sensitivity else rawDy * sensitivity
                        if (dx != 0f || dy != 0f) {
                            CallbackBridge.sendCursorDelta(dx, dy)
                        }
                        prevPos = change.position
                        change.consume()
                    }
                }
            } finally {
                // In PVP Mode the smart-engaged left button belongs to the attack
                // button's lifecycle (pvpReleaseAttack), not to finger lift.
                if (miningHoldActive && !pvp) {
                    PvpHudState.mouseButton(GLFW_MOUSE_LEFT, false)
                }
            }
        }
    }
}
