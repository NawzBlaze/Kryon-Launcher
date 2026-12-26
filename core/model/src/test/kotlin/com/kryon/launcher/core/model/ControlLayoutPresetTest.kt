package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlLayoutPresetTest {

    @Test
    fun `presets never throw away dragged button positions`() {
        // A player who moved attack and jump must keep those offsets when they pick
        // a size preset: the old "Minimal" pill replaced the whole layout.
        val dragged = ControlLayoutConfig(
            buttonSlots = mapOf(
                "attack" to HudButtonSlot(offsetX = -40f, offsetY = 12f),
                "jump" to HudButtonSlot(offsetX = -100f, offsetY = 60f)
            )
        )
        ControlLayoutConfig.Preset.entries.forEach { preset ->
            val applied = dragged.withPreset(preset)
            assertEquals(
                "Preset ${preset.name} must keep per-button offsets",
                dragged.buttonSlots,
                applied.buttonSlots
            )
        }
    }

    @Test
    fun `compact is smaller than standard and large is bigger`() {
        val base = ControlLayoutConfig()
        val compact = base.withPreset(ControlLayoutConfig.Preset.COMPACT)
        val standard = base.withPreset(ControlLayoutConfig.Preset.STANDARD)
        val large = base.withPreset(ControlLayoutConfig.Preset.LARGE)
        assertTrue(compact.buttonScale < standard.buttonScale)
        assertTrue(large.buttonScale > standard.buttonScale)
        assertTrue(compact.opacity < standard.opacity)
        assertTrue(large.opacity > standard.opacity)
    }

    @Test
    fun `left-handed preset flips the layout and nothing else`() {
        val base = ControlLayoutConfig()
        val left = base.withPreset(ControlLayoutConfig.Preset.LEFT_HANDED)
        assertTrue(left.leftHanded)
        assertEquals(base.buttonSlots, left.buttonSlots)
        assertEquals(base.lookSensitivity, left.lookSensitivity, 0f)
        assertEquals(base.sprintMode, left.sprintMode)
    }

    @Test
    fun `defaults are visible on a bright world`() {
        // 0.78 glass vanished against desert/snow; the default has to be findable.
        val default = ControlLayoutConfig()
        assertTrue("Default opacity must stay readable: ${default.opacity}", default.opacity >= 0.82f)
        assertTrue("Placement should snap by default", default.snapToGrid)
        assertTrue("Button labels on by default", default.showButtonLabels)
        assertNotEquals(ToggleMode.HOLD, default.sprintMode)
    }

    @Test
    fun `every preset keeps scale inside the slider range the editor offers`() {
        val base = ControlLayoutConfig()
        ControlLayoutConfig.Preset.entries.forEach { preset ->
            val applied = base.withPreset(preset)
            val inRange = applied.buttonScale in 0.60f..1.35f
            assertTrue("${preset.name} scale ${applied.buttonScale} must fit the 60-135% slider", inRange)
            val opacityOk = applied.opacity in 0.10f..1.0f
            assertTrue("${preset.name} opacity ${applied.opacity} must fit the slider", opacityOk)
        }
        assertFalse(ControlLayoutConfig.Preset.entries.isEmpty())
    }
}
