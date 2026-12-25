package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Test

class GuiScaleResolverTest {

    @Test
    fun `auto resolves from the physical panel so DRS cannot shrink the GUI`() {
        // 720x1600 phone: Minecraft's own rule picks GUI 2 on the real screen.
        assertEquals(2, GuiScaleResolver.resolve(GuiScaleResolver.AUTO, 720, 1600))
        // The old behaviour: the game was handed the 55%-scaled surface
        // (396x880) and its auto rule fell through to GUI 1 — the "inventory
        // looks tiny for a while" report. Same function, wrong input, and this
        // assertion documents why the input has to be the panel.
        assertEquals(1, GuiScaleResolver.resolve(GuiScaleResolver.AUTO, 396, 880))
    }

    @Test
    fun `auto follows the panel through the common resolutions`() {
        assertEquals(3, GuiScaleResolver.resolve(GuiScaleResolver.AUTO, 1080, 2400))
        assertEquals(4, GuiScaleResolver.resolve(GuiScaleResolver.AUTO, 1440, 3200))
        assertEquals(1, GuiScaleResolver.resolve(GuiScaleResolver.AUTO, 480, 800))
        // Never above Minecraft's own maximum.
        assertEquals(4, GuiScaleResolver.resolve(GuiScaleResolver.AUTO, 2160, 3840))
    }

    @Test
    fun `an explicit choice is always honoured`() {
        assertEquals(1, GuiScaleResolver.resolve(1, 1440, 3200))
        assertEquals(3, GuiScaleResolver.resolve(3, 720, 1600))
        assertEquals(4, GuiScaleResolver.resolve(4, 480, 800))
    }

    @Test
    fun `unknown dimensions fall back to the smallest valid scale`() {
        assertEquals(1, GuiScaleResolver.resolve(GuiScaleResolver.AUTO, 0, 0))
        assertEquals(1, GuiScaleResolver.resolve(GuiScaleResolver.AUTO, -1, 800))
    }

    @Test
    fun `describe reports what the player will actually see`() {
        assertEquals("Auto (GUI 2)", GuiScaleResolver.describe(0, 2))
        assertEquals("Large (GUI 3)", GuiScaleResolver.describe(3, 3))
    }
}
