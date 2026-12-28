package com.kryon.launcher.game

import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange

// Gesture ownership for HUD controls. Two rules make a button work while the player is
// also moving the camera:
//
// 1. A control claims the finger that pressed it (claimPointer), so the camera-look
//    gesture underneath, which asks for an unconsumed down, skips that pointer.
// 2. A held key stays held until that finger lifts: awaitPointerRelease watches a single
//    pointer id, so sliding off the button or a third finger cannot cancel the hold.

/** Claims [this] pointer for the control that is handling it. */
fun PointerInputChange.claimPointer() {
    consume()
}

/**
 * Suspends until [pointerId] is lifted or disappears.
 *
 * Bounds and consumption are deliberately ignored: a hold is owned by the pointer, not by
 * the rectangle it started in.
 */
suspend fun AwaitPointerEventScope.awaitPointerRelease(pointerId: PointerId) {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == pointerId } ?: return
        change.consume()
        if (!change.pressed) return
    }
}
