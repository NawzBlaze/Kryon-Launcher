package com.kryon.launcher.game

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import com.kryon.launcher.core.runtime.InputMath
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
    onMenuTapCompleted: () -> Unit = {},
    /** Restart the gesture loop at a native GUI boundary, cancelling stale held input. */
    nativeMenuOpen: Boolean = false
): Modifier = pointerInput(
    editMode,
    hostBridgeLoaded,
    lookSensitivity,
    invertY,
    touchToInteract,
    nativeMenuOpen
) {
    if (editMode || !hostBridgeLoaded) return@pointerInput
    awaitEachGesture {
        // `requireUnconsumed = true`: a finger that pressed a HUD control belongs to that
        // control. Before this, the same finger both held the button and dragged the
        // camera — and the drag consumed the events the button was waiting on, which is
        // why a held Jump (swim up), Sprint or Sneak released itself mid-hold.
        val down = awaitFirstDown(requireUnconsumed = true)
        val viewW = size.width.toFloat().coerceAtLeast(1f)
        val viewH = size.height.toFloat().coerceAtLeast(1f)
        val gameW = CallbackBridge.windowWidth.coerceAtLeast(1)
        val gameH = CallbackBridge.windowHeight.coerceAtLeast(1)
        // A menu can open while a camera/mine gesture is still held. Finish that
        // gesture at either boundary instead of sending more look or click events
        // underneath the native menu. In particular, do not choose the camera branch
        // from a stale grab flag when nativeMenuOpen is already true.
        val grabbedAtDown = CallbackBridge.isGrabbing
        val useGrabbedInput = !nativeMenuOpen && grabbedAtDown

        if (!useGrabbedInput) {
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
                    if (CallbackBridge.isGrabbing != grabbedAtDown) break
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
                        System.currentTimeMillis() - downTimeMs >= InputMath.MENU_LONG_PRESS_MS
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
            val downTimeMs = System.currentTimeMillis()
            var prevPos = down.position
            var movedSignificantly = false
            var miningHoldActive = false

            try {
                while (true) {
                    val event = awaitPointerEvent()
                    if (CallbackBridge.isGrabbing != grabbedAtDown) break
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
                        if (InputMath.tapDecision(elapsed, movedSignificantly, miningHoldActive, touchToInteract) ==
                            InputMath.TapDecision.Use
                        ) {
                            // Bedrock tap: Use / Place / Interact
                            PvpHudState.mouseButton(GLFW_MOUSE_RIGHT, true)
                            PvpHudState.mouseButton(GLFW_MOUSE_RIGHT, false)
                        }
                        break
                    }

                    if (InputMath.shouldStartMineHold(
                            System.currentTimeMillis() - downTimeMs,
                            movedSignificantly, miningHoldActive, touchToInteract
                        )
                    ) {
                        // Bedrock hold: Mine / Attack continuously until finger lifts
                        miningHoldActive = true
                        PvpHudState.mouseButton(GLFW_MOUSE_LEFT, true)
                    }

                    if (event.type == PointerEventType.Move) {
                        val (dx, dy) = InputMath.lookDelta(
                            change.position.x - prevPos.x,
                            change.position.y - prevPos.y,
                            gameW, viewW, gameH, viewH, lookSensitivity, invertY
                        )
                        if (dx != 0f || dy != 0f) {
                            CallbackBridge.sendCursorDelta(dx, dy)
                        }
                        prevPos = change.position
                        change.consume()
                    }
                }
            } finally {
                if (miningHoldActive) {
                    PvpHudState.mouseButton(GLFW_MOUSE_LEFT, false)
                }
            }
        }
    }
}
