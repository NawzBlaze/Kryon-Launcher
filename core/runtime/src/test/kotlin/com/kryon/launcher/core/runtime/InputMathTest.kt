package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InputMathTest {

    @Test
    fun `stick reading maps directions to mask bits`() {
        val forward = InputMath.stickReading(0f, -60f, maxMove = 100f, deadzone = 0.25f)
        assertEquals(InputMath.MASK_FORWARD, forward.mask)
        val diagonal = InputMath.stickReading(60f, -60f, maxMove = 100f, deadzone = 0.25f)
        assertEquals(InputMath.MASK_FORWARD or InputMath.MASK_RIGHT, diagonal.mask)
        val center = InputMath.stickReading(5f, 5f, maxMove = 100f, deadzone = 0.25f)
        assertEquals(0, center.mask)
    }

    @Test
    fun `stick reading clamps magnitude to the rim`() {
        val reading = InputMath.stickReading(300f, 400f, maxMove = 50f)
        assertEquals(1.0f, reading.magnitude, 0.001f)
        assertEquals(30f, reading.deltaX, 0.001f)
        assertEquals(40f, reading.deltaY, 0.001f)
    }

    @Test
    fun `mask changes only report changed bits`() {
        assertEquals(emptyList<Pair<Int, Boolean>>(), InputMath.maskChanges(1, 1))
        assertEquals(
            listOf(87 to false, 65 to true),
            InputMath.maskChanges(InputMath.MASK_FORWARD, InputMath.MASK_LEFT)
        )
        assertEquals(
            listOf(341 to true),
            InputMath.maskChanges(0, InputMath.MASK_SPRINT)
        )
    }

    @Test
    fun `look delta scales by game to view ratio and flips Y`() {
        val (dx, dy) = InputMath.lookDelta(
            rawDx = 10f, rawDy = 10f, gameWidth = 1200, viewWidth = 2400f,
            gameHeight = 540, viewHeight = 1080f, sensitivity = 1.0f, invertY = false
        )
        assertEquals(5f, dx, 0.001f)
        assertEquals(5f, dy, 0.001f)
        val (_, flipped) = InputMath.lookDelta(
            rawDx = 10f, rawDy = 10f, gameWidth = 1200, viewWidth = 2400f,
            gameHeight = 540, viewHeight = 1080f, sensitivity = 2.0f, invertY = true
        )
        assertEquals(-10f, flipped, 0.001f)
    }

    @Test
    fun `tap decision honours window movement and hold state`() {
        assertEquals(InputMath.TapDecision.Use, InputMath.tapDecision(100, false, false, true))
        assertEquals(InputMath.TapDecision.Ignore, InputMath.tapDecision(300, false, false, true))
        assertEquals(InputMath.TapDecision.Ignore, InputMath.tapDecision(100, true, false, true))
        assertEquals(InputMath.TapDecision.Ignore, InputMath.tapDecision(100, false, true, true))
        assertEquals(InputMath.TapDecision.Ignore, InputMath.tapDecision(100, false, false, false))
        assertTrue(InputMath.shouldStartMineHold(300, false, false, true))
        assertTrue(!InputMath.shouldStartMineHold(299, false, false, true))
    }

    @Test
    fun `hotbar slot and sensitivity steps are bounded`() {
        assertEquals(0, InputMath.hotbarSlotAt(0f, 900f))
        assertEquals(4, InputMath.hotbarSlotAt(450f, 900f))
        assertEquals(8, InputMath.hotbarSlotAt(899f, 900f))
        assertEquals(8, InputMath.hotbarSlotAt(5000f, 900f))
        assertEquals(1.1f, InputMath.stepSensitivity(1.0f, 0.1f), 0.001f)
        assertEquals(5.0f, InputMath.stepSensitivity(4.95f, 0.1f), 0.001f)
        assertEquals(0.1f, InputMath.stepSensitivity(0.15f, -0.1f), 0.001f)
    }
}
