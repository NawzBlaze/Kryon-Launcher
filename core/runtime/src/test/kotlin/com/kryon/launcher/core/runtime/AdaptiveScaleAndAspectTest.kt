package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdaptiveScaleAndAspectTest {

    @Test
    fun `thermal cap steps down immediately when above the cap`() {
        val controller = DynamicScaleController(ceilingPercent = 100)
        assertEquals(70, controller.applyThermalCap(70))
        assertEquals(70, controller.currentPercent)
        assertEquals(70, controller.effectiveCeilingPercent)
    }

    @Test
    fun `thermal cap is a no-op when already at or below it`() {
        val controller = DynamicScaleController(ceilingPercent = 60)
        // Cap above the user's own ceiling clamps down to the ceiling: no step.
        assertNull(controller.applyThermalCap(65))
        assertEquals(60, controller.currentPercent)
    }

    @Test
    fun `thermal cap blocks step-up past the cap until cleared`() {
        val controller = DynamicScaleController(ceilingPercent = 100, minPercent = 40)
        controller.applyThermalCap(60)
        controller.resumeAt(50)
        repeat(8) { controller.onSample(10.0) } // fast frames: would step up
        assertEquals(60, controller.currentPercent) // stopped at thermal cap
        controller.clearThermalCap()
        repeat(8) { controller.onSample(10.0) }
        assertEquals(70, controller.currentPercent) // recovers once cooling (60 -> 65 -> 70)
    }

    @Test
    fun `thermal cap below the floor is clamped to the floor`() {
        val controller = DynamicScaleController(ceilingPercent = 100, minPercent = 50)
        assertEquals(50, controller.applyThermalCap(30))
    }

    @Test
    fun `aspect-preserving size keeps the panel ratio`() {
        val scaled = SurfaceScaleHelper.computeScaledSizePreserveAspect(2400, 1080, 50)
        assertEquals(1200, scaled.gameWidth)
        assertEquals(540, scaled.gameHeight)
        // Odd panel: height is derived from width, so the ratio holds within 1px.
        val odd = SurfaceScaleHelper.computeScaledSizePreserveAspect(1919, 1079, 55)
        assertEquals(1055, odd.gameWidth)
        assertEquals(593, odd.gameHeight)
    }

    @Test
    fun `aspect-preserving size respects floors and ceiling`() {
        val tiny = SurfaceScaleHelper.computeScaledSizePreserveAspect(2400, 1080, 35)
        assertEquals(480, tiny.gameWidth.coerceAtMost(480))
        val full = SurfaceScaleHelper.computeScaledSizePreserveAspect(2400, 1080, 100)
        assertEquals(2400, full.gameWidth)
        assertEquals(1080, full.gameHeight)
    }
}
