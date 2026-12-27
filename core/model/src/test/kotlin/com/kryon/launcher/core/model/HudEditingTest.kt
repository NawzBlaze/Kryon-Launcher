package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the HUD editor's history and geometry.
 *
 * These are the rules that decide whether "Customize HUD" feels like a tool or like
 * a trap: how many taps it takes to undo a mistake, whether a drag is one step or
 * forty, and whether the grid means the same distance on every screen.
 */
class HudEditingTest {

    private fun configAt(jumpX: Float, scale: Float = 1.0f) = ControlLayoutConfig(
        buttonSlots = mapOf("jump" to HudButtonSlot(offsetX = jumpX, scale = scale))
    )

    private fun jumpX(config: ControlLayoutConfig): Float =
        config.buttonSlots.getValue("jump").offsetX

    // --- undo / redo -----------------------------------------------------------------

    @Test
    fun `undo restores the state before the edit`() {
        val history = HudEditHistory()
        val before = configAt(0f)
        val after = configAt(24f)
        history.record(before, nowMillis = 1_000)
        assertEquals(before, history.undo(after))
    }

    @Test
    fun `redo restores the state that was undone`() {
        val history = HudEditHistory()
        val before = configAt(0f)
        val after = configAt(24f)
        history.record(before, nowMillis = 1_000)
        history.undo(after)
        assertEquals(after, history.redo(before))
    }

    @Test
    fun `a new edit after undo discards the redo branch`() {
        val history = HudEditHistory()
        history.record(configAt(0f), nowMillis = 1_000)
        history.undo(configAt(24f))
        assertTrue(history.canRedo)
        history.record(configAt(48f), nowMillis = 0)
        assertFalse("a fresh edit must not leave a stale redo path", history.canRedo)
    }

    @Test
    fun `undo on an empty history returns null`() {
        assertNull(HudEditHistory().undo(configAt(0f)))
    }

    @Test
    fun `redo on an empty history returns null`() {
        assertNull(HudEditHistory().redo(configAt(0f)))
    }

    @Test
    fun `history is bounded to maxDepth so a long session cannot grow without limit`() {
        val history = HudEditHistory(maxDepth = 3, coalesceWindowMillis = 0)
        repeat(10) { i ->
            history.record(configAt(i.toFloat()), nowMillis = i.toLong())
        }
        assertEquals(3, history.undoDepth)
    }

    @Test
    fun `clear forgets both directions`() {
        val history = HudEditHistory()
        history.record(configAt(0f), nowMillis = 1_000)
        history.undo(configAt(24f))
        history.clear()
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a history with no depth is rejected`() {
        HudEditHistory(maxDepth = 0)
    }

    // --- coalescing ------------------------------------------------------------------

    @Test
    fun `rapid edits inside one gesture collapse into a single undo step`() {
        val history = HudEditHistory(coalesceWindowMillis = 450)
        val beforeDrag = configAt(0f)
        // A drag emits one update per pointer move, 16 ms apart.
        history.record(beforeDrag, nowMillis = 1_000)
        repeat(20) { frame ->
            history.record(configAt((frame + 1) * 3f), nowMillis = 1_016 + frame * 16L)
        }
        assertEquals("a drag must be one undo, not forty", 1, history.undoDepth)
        // ...and that single undo lands before the drag started, not mid-drag.
        assertEquals(beforeDrag, history.undo(configAt(63f)))
    }

    @Test
    fun `edits separated by more than the window are separate steps`() {
        val history = HudEditHistory(coalesceWindowMillis = 450)
        history.record(configAt(0f), nowMillis = 1_000)
        history.record(configAt(24f), nowMillis = 2_000)
        assertEquals(2, history.undoDepth)
    }

    @Test
    fun `continuous input keeps extending the gesture window`() {
        val history = HudEditHistory(coalesceWindowMillis = 450)
        history.record(configAt(0f), nowMillis = 0)
        // Each gap is under the window, so a slow slider drag stays one step.
        history.record(configAt(8f), nowMillis = 400)
        history.record(configAt(16f), nowMillis = 800)
        history.record(configAt(24f), nowMillis = 1_200)
        assertEquals(1, history.undoDepth)
    }

    @Test
    fun `an undo ends the gesture so the next edit is its own step`() {
        val history = HudEditHistory(coalesceWindowMillis = 10_000)
        history.record(configAt(0f), nowMillis = 1_000)
        history.undo(configAt(24f))
        // Well inside the coalescing window, but after an undo it must not merge.
        history.record(configAt(48f), nowMillis = 1_100)
        assertEquals(1, history.undoDepth)
        assertEquals(configAt(48f), history.undo(configAt(72f)))
    }

    @Test
    fun `record after undo and redo still coalesces against the restored state`() {
        val history = HudEditHistory(coalesceWindowMillis = 0)
        history.record(configAt(0f), nowMillis = 1)
        val undone = history.undo(configAt(24f))
        val redone = history.redo(undone!!)
        assertNotNull(redone)
        history.record(redone!!, nowMillis = 2)
        assertEquals(1, history.undoDepth)
    }

    // --- geometry --------------------------------------------------------------------

    @Test
    fun `snapping lands on density scaled grid multiples`() {
        // 8 dp grid on a 3x phone is a 24 px pitch, not 8 px.
        assertEquals(24f, HudGeometry.snapToGrid(30f, HudGeometry.GRID_DP, 3f), 0.001f)
        assertEquals(48f, HudGeometry.snapToGrid(40f, HudGeometry.GRID_DP, 3f), 0.001f)
        assertEquals(0f, HudGeometry.snapToGrid(11f, HudGeometry.GRID_DP, 3f), 0.001f)
    }

    @Test
    fun `snapping rounds to the nearest line rather than the one before it`() {
        assertEquals(8f, HudGeometry.snapToGrid(7f, 8f, 1f), 0.001f)
        // 9 px sits nearer the 8 px line; 12 px is the first value past halfway.
        assertEquals(8f, HudGeometry.snapToGrid(9f, 8f, 1f), 0.001f)
        assertEquals(16f, HudGeometry.snapToGrid(12f, 8f, 1f), 0.001f)
    }

    @Test
    fun `snapping is disabled when the grid is off`() {
        assertEquals(13.7f, HudGeometry.snapToGrid(13.7f, 0f, 3f), 0.001f)
    }

    @Test
    fun `snapping ignores an unusable density instead of dividing by zero`() {
        assertEquals(13.7f, HudGeometry.snapToGrid(13.7f, 8f, 0f), 0.001f)
    }

    @Test
    fun `nudge step scales with density so a tap moves the same physical distance`() {
        assertEquals(1f, HudGeometry.nudgeStepPx(1f), 0.001f)
        assertEquals(3f, HudGeometry.nudgeStepPx(3f), 0.001f)
        assertEquals(1.5f, HudGeometry.nudgeStepPx(3f, fine = true), 0.001f)
    }

    // --- reset -----------------------------------------------------------------------

    @Test
    fun `resetSlot removes the override and falls back to the layout defaults`() {
        val config = ControlLayoutConfig(
            opacity = 0.9f,
            buttonSlots = mapOf(
                "jump" to HudButtonSlot(offsetX = 40f, scale = 1.4f, opacity = 0.2f),
                "attack" to HudButtonSlot(offsetX = -12f)
            )
        )
        val reset = config.resetSlot("jump")
        assertFalse(reset.buttonSlots.containsKey("jump"))
        // Falls back to the layout's own opacity, not a hard-coded literal.
        assertEquals(0.9f, reset.slotFor("jump").opacity, 0.001f)
        assertEquals(1.0f, reset.slotFor("jump").scale, 0.001f)
        assertTrue("resetting one control must not touch the others", reset.buttonSlots.containsKey("attack"))
    }

    @Test
    fun `resetAllSlots clears positions but keeps the feel settings`() {
        val config = ControlLayoutConfig(
            lookSensitivity = 1.35f,
            joystickDeadzone = 0.15f,
            showFps = true,
            keyboardScale = 1.2f,
            sneakMode = ToggleMode.HOLD,
            leftHanded = true,
            joystickOffsetX = 12f,
            hotbarOffsetY = -8f,
            buttonSlots = mapOf("jump" to HudButtonSlot(offsetX = 40f))
        )
        val reset = config.resetAllSlots()
        assertTrue(reset.buttonSlots.isEmpty())
        assertEquals(0f, reset.joystickOffsetX, 0.001f)
        assertEquals(0f, reset.hotbarOffsetY, 0.001f)
        assertFalse("a reset layout is the standard layout, not the mirrored one", reset.leftHanded)
        // Feel settings survive: the player asked to move buttons, not to change how
        // the camera or the sneak button behave.
        assertEquals(1.35f, reset.lookSensitivity, 0.001f)
        assertEquals(0.15f, reset.joystickDeadzone, 0.001f)
        assertEquals(1.2f, reset.keyboardScale, 0.001f)
        assertTrue(reset.showFps)
        assertEquals(ToggleMode.HOLD, reset.sneakMode)
    }

    @Test
    fun `resetAllSlots is a no-op commit on an already default layout`() {
        // Guards the "Reset" button: tapping it on an untouched layout must not
        // create an undo step the player cannot explain.
        val default = ControlLayoutConfig()
        assertEquals(default, default.resetAllSlots())
    }

    @Test
    fun `moving a slot and resetting it restores the original layout behaviour`() {
        val original = ControlLayoutConfig(buttonSlots = mapOf("jump" to HudButtonSlot(offsetX = 0f)))
        val moved = original.copy(buttonSlots = original.buttonSlots + ("jump" to HudButtonSlot(offsetX = 96f)))
        assertEquals(96f, jumpX(moved), 0.001f)
        val reset = moved.resetSlot("jump")
        // Reset drops the override rather than writing defaults back into it, so the
        // config is not byte-identical to a hand-built one — but every value the HUD
        // reads is, and that is what the player sees.
        assertTrue("the override should be gone, not rewritten", reset.buttonSlots.isEmpty())
        assertEquals(original.slotFor("jump"), reset.slotFor("jump"))
        assertEquals(0f, reset.slotFor("jump").offsetX, 0.001f)
    }
}
