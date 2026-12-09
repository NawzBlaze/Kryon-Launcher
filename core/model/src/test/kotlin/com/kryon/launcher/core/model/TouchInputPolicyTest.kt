package com.kryon.launcher.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchInputPolicyTest {

    @Test
    fun `attack tap accepts only short low-travel touches`() {
        assertTrue(TouchInputPolicy.isAttackTap(0f, 0L))
        // Exact boundaries are inclusive.
        assertTrue(TouchInputPolicy.isAttackTap(12f, 220L))
        assertFalse(TouchInputPolicy.isAttackTap(12.1f, 100L))
        assertFalse(TouchInputPolicy.isAttackTap(5f, 221L))
        // A drag is not a tap even when it is short in time.
        assertFalse(TouchInputPolicy.isAttackTap(40f, 150L))
    }

    @Test
    fun `axis hysteresis presses at the deadzone and releases only at 70 percent`() {
        val axis = AxisHysteresis(0.25f)
        // Not active: strict comparison against the deadzone.
        assertFalse(axis.pressed(0.25f, wasActive = false))
        assertTrue(axis.pressed(0.2501f, wasActive = false))
        // Active: stays pressed down to 70% of the deadzone...
        assertTrue(axis.pressed(0.1751f, wasActive = true))
        // ...but not at exactly 70%.
        assertFalse(axis.pressed(0.175f, wasActive = true))
        // The release threshold never re-applies to a fresh press.
        assertFalse(axis.pressed(0.175f, wasActive = false))
    }

    @Test
    fun `sprint flick engages only on a second push inside the window`() {
        val detector = SprintFlickDetector(windowMs = 320L)
        // First push: records the time, does not engage.
        assertFalse(detector.onDepth(0.9f, nowMs = 1000L))
        // Return below the re-arm depth.
        assertFalse(detector.onDepth(0.3f, nowMs = 1100L))
        // Second push exactly at the window boundary engages (inclusive).
        assertTrue(detector.onDepth(0.9f, nowMs = 1320L))

        detector.reset()
        assertFalse(detector.onDepth(0.9f, nowMs = 2000L))
        assertFalse(detector.onDepth(0.3f, nowMs = 2100L))
        // One millisecond past the window does not engage.
        assertFalse(detector.onDepth(0.9f, nowMs = 2421L))
    }

    @Test
    fun `sprint flick releases only when forward depth drops to 20 percent`() {
        val detector = SprintFlickDetector()
        assertFalse(detector.shouldRelease(0.21f))
        assertTrue(detector.shouldRelease(0.2f))
        assertTrue(detector.shouldRelease(0f))
    }
}
