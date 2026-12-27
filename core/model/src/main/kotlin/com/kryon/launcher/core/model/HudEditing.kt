package com.kryon.launcher.core.model

import kotlin.math.roundToInt

/**
 * Undo/redo for the in-game HUD editor.
 *
 * Why a snapshot stack of the whole [ControlLayoutConfig] instead of per-field
 * inverse operations: a HUD edit is any combination of "moved this button",
 * "resized it", "changed its opacity", "added a slot that did not exist" and
 * "switched the whole layout to left-handed". Writing an inverse for every one of
 * those is where undo bugs come from — the inverse is always slightly wrong for
 * the case nobody thought of. `ControlLayoutConfig` is a small immutable data
 * class holding a map of at most a dozen slots, so a snapshot is a few kilobytes
 * and undo is exact by construction.
 *
 * Two behaviours are deliberate:
 *
 * 1. **Coalescing.** A drag emits an update per pointer move, and a slider emits
 *    one per pixel. Without coalescing, undoing a single drag would take forty
 *    taps and the stack would be full before the player had edited half the HUD.
 *    Updates that arrive within [coalesceWindowMillis] of each other collapse
 *    into one step, and the *older* snapshot is kept, so one undo returns to the
 *    state before the gesture started. Continuous input keeps extending the
 *    window, so a long drag stays a single step.
 * 2. **Undo ends a gesture.** After an undo or redo, the next edit always starts
 *    a fresh step; otherwise a quick undo-then-nudge would silently overwrite the
 *    step the player just restored.
 */
class HudEditHistory(
    private val maxDepth: Int = DEFAULT_MAX_DEPTH,
    private val coalesceWindowMillis: Long = DEFAULT_COALESCE_WINDOW_MILLIS
) {
    private val undoStack = ArrayDeque<ControlLayoutConfig>()
    private val redoStack = ArrayDeque<ControlLayoutConfig>()
    private var lastRecordedAt = NEVER

    init {
        require(maxDepth > 0) { "maxDepth must be positive, was $maxDepth" }
        require(coalesceWindowMillis >= 0) {
            "coalesceWindowMillis must not be negative, was $coalesceWindowMillis"
        }
    }

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoDepth: Int get() = undoStack.size
    val redoDepth: Int get() = redoStack.size

    /**
     * Records [before] — the state as it was *before* the edit being applied now —
     * as the state a later [undo] should return to. Call this immediately before
     * handing the new config to the UI.
     */
    fun record(before: ControlLayoutConfig, nowMillis: Long) {
        // Any new edit invalidates the redo branch, even when it coalesces: the
        // redo would otherwise restore a state the player has just edited away.
        redoStack.clear()
        val withinBurst = undoStack.isNotEmpty() && nowMillis - lastRecordedAt < coalesceWindowMillis
        lastRecordedAt = nowMillis
        if (withinBurst) return
        undoStack.addLast(before)
        while (undoStack.size > maxDepth) {
            undoStack.removeFirst()
        }
    }

    /** Returns the state to restore, or null when there is nothing to undo. */
    fun undo(current: ControlLayoutConfig): ControlLayoutConfig? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        lastRecordedAt = NEVER
        return previous
    }

    /** Returns the state to restore, or null when there is nothing to redo. */
    fun redo(current: ControlLayoutConfig): ControlLayoutConfig? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        while (undoStack.size > maxDepth) {
            undoStack.removeFirst()
        }
        lastRecordedAt = NEVER
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
        lastRecordedAt = NEVER
    }

    companion object {
        const val DEFAULT_MAX_DEPTH = 40
        const val DEFAULT_COALESCE_WINDOW_MILLIS = 450L
        private const val NEVER = Long.MIN_VALUE
    }
}

/**
 * Geometry for HUD editing, in density-independent units.
 *
 * The editor used to snap to 8 *pixels* and nudge by 6 *pixels*. On a 3x phone that
 * is 2.7 dp of snap (invisible — dragging felt like it had no grid) and 2 dp of
 * nudge (a tap did nothing perceptible); on a 1x tablet it was 8 dp and 6 dp (coarse
 * and jumpy). The same build therefore felt different on every device. Everything
 * here is expressed in dp and converted once, at the point of use, with the device's
 * real density.
 */
object HudGeometry {
    /** One tap of the nudge arrows: visible on screen, still fine-grained. */
    const val NUDGE_DP = 1f

    /** Long-press / shift nudge for fine placement. */
    const val FINE_NUDGE_DP = 0.5f

    /** Editor grid pitch. 8 dp lines up with the 4 dp Material baseline. */
    const val GRID_DP = 8f

    /**
     * Snaps [valuePx] to the nearest multiple of [gridDp] converted to pixels.
     * Returns [valuePx] untouched when snapping is disabled ([gridDp] <= 0) or the
     * density is unusable, so callers can pass a setting straight through.
     */
    fun snapToGrid(valuePx: Float, gridDp: Float, density: Float): Float {
        if (gridDp <= 0f || density <= 0f) return valuePx
        val stepPx = gridDp * density
        if (stepPx <= 0f) return valuePx
        return (valuePx / stepPx).roundToInt() * stepPx
    }

    /** Pixel distance for one nudge press at [density]. */
    fun nudgeStepPx(density: Float, fine: Boolean = false): Float {
        if (density <= 0f) return 0f
        return (if (fine) FINE_NUDGE_DP else NUDGE_DP) * density
    }
}

/**
 * Restores one control to the layout's own defaults.
 *
 * Removing the slot is what "reset" means, rather than copying in a set of
 * literals: [ControlLayoutConfig.slotFor] already knows the default opacity and
 * which optional buttons start hidden, so deleting the override cannot drift away
 * from those defaults the way a duplicated constant would.
 */
fun ControlLayoutConfig.resetSlot(id: String): ControlLayoutConfig =
    copy(buttonSlots = buttonSlots - id)

/**
 * Restores every position, size and visibility override while keeping the feel
 * settings (sensitivity, deadzone, sneak/sprint mode, FPS chip, keyboard scale).
 * A player who taps "Reset layout" is unhappy with where things are, not with how
 * the camera or the buttons behave.
 */
fun ControlLayoutConfig.resetAllSlots(): ControlLayoutConfig = copy(
    buttonSlots = emptyMap(),
    joystickOffsetX = 0f,
    joystickOffsetY = 0f,
    actionsOffsetX = 0f,
    actionsOffsetY = 0f,
    hotbarOffsetX = 0f,
    hotbarOffsetY = 0f,
    leftHanded = false
)
