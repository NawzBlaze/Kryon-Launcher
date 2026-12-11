package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HudLayoutClampTest {

    @Test
    fun `stored 124 reads as 115 and 5 reads as 60 while 100 stays 100`() {
        assertEquals(1.15f, HudLayoutClamp.clamp(ControlLayoutConfig(buttonScale = 1.24f)).first.buttonScale, 0.001f)
        assertEquals(0.60f, HudLayoutClamp.clamp(ControlLayoutConfig(buttonScale = 0.05f)).first.buttonScale, 0.001f)
        assertEquals(1.00f, HudLayoutClamp.clamp(ControlLayoutConfig(buttonScale = 1.00f)).first.buttonScale, 0.001f)
    }

    @Test
    fun `changes are reported only when a value was out of range`() {
        val (_, changed) = HudLayoutClamp.clamp(ControlLayoutConfig(buttonScale = 1.24f))
        assertTrue(changed)
        val (_, unchanged) = HudLayoutClamp.clamp(ControlLayoutConfig(buttonScale = 1.0f))
        assertFalse(unchanged)
    }

    @Test
    fun `per-control opacity and size are clamped too`() {
        val slot = HudButtonSlot(opacity = 0.02f, scale = 3.0f)
        val clamped = HudLayoutClamp.slot(slot)
        assertEquals(0.10f, clamped.opacity, 0.001f)
        assertEquals(1.60f, clamped.scale, 0.001f)

        val config = ControlLayoutConfig(buttonSlots = mapOf("attack" to slot))
        val (result, changed) = HudLayoutClamp.clamp(config)
        assertTrue(changed)
        assertEquals(0.10f, result.hudSlot("attack").opacity, 0.001f)
        assertEquals(1.60f, result.hudSlot("attack").scale, 0.001f)
    }
}
