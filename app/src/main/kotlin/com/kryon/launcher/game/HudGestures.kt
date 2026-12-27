package com.kryon.launcher.game

import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange

/**
 * Gesture ownership for HUD controls.
 *
 * Two rules live here, and they are the difference between "the button works" and
 * "the button works while you are also playing":
 *
 * 1. **A HUD control claims the finger that pressed it.** The camera-look gesture sits
 *    on the game surface underneath the overlay and used to start for *every* pointer
 *    (`awaitFirstDown(requireUnconsumed = false)`), so pressing Jump also dragged the
 *    camera — and, worse, the look handler consumed those events, which is what made a
 *    held button release itself. Claiming the down here means the look gesture now skips
 *    a pointer that belongs to a control (it asks for an unconsumed down), and the
 *    control keeps its key held.
 *
 * 2. **A held key stays held until the finger lifts.** `waitForUpOrCancellation()`
 *    returns null — releasing the key — as soon as the pointer leaves the control's
 *    bounds or any other handler consumes an event. That is invisible for a tap, but it
 *    is exactly the "you cannot swim" report: holding Jump to rise in water failed the
 *    moment the thumb slid a few pixels off the button, and holding Sprint failed the
 *    same way. [awaitPointerRelease] watches only the pointer id it was given, so a slide
 *    or a third finger cannot cancel a hold.
 */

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
