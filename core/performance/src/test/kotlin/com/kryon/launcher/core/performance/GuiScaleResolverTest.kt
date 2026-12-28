package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

/** Regression: "inventory tiny at the start, normal after a while" (field, 2026-12). */
class GuiScaleSurfaceTest {

    @Test
    fun `an explicit scale is clamped by the window exactly like Minecraft does`() {
        // 1080x2400 panel, scale 3 requested, rendered into a 540-px surface.
        assertEquals(1, GuiScaleResolver.resolveForSurface(3, 540, 1200))
        assertEquals(2, GuiScaleResolver.resolveForSurface(3, 648, 1440))
        assertEquals(3, GuiScaleResolver.resolveForSurface(3, 1080, 2400))
        // The option can never exceed what the window fits.
        assertEquals(2, GuiScaleResolver.resolveForSurface(9, 720, 1600))
    }

    @Test
    fun `a 1080p phone at 50 percent gets a 60 percent surface so the GUI stays normal`() {
        val plan = GuiScaleResolver.plan(1080, 2400, 50)
        // 540 px cannot host scale 2 (needs 640); 648 px can, and 648/2 = 324
        // GUI units is the density the full 1080-px panel would give (360).
        assertEquals(60, plan.surfacePercent)
        assertEquals(2, plan.guiScale)
        // ...and the chosen scale survives inside that surface unchanged.
        assertEquals(2, GuiScaleResolver.resolveForSurface(plan.guiScale, 648, 1440))
    }

    @Test
    fun `a 720p phone keeps its 50 percent surface because scale 1 is already native density`() {
        val plan = GuiScaleResolver.plan(720, 1544, 50)
        assertEquals(50, plan.surfacePercent)
        assertEquals(1, plan.guiScale)
    }

    @Test
    fun `full resolution plans never exceed the profile`() {
        val plan = GuiScaleResolver.plan(1080, 2400, 100)
        assertEquals(100, plan.surfacePercent)
        assertEquals(3, plan.guiScale)
    }

    @Test
    fun `a 720p phone at 60 percent runs at 50 so the inventory stays panel-sized`() {
        // 720 x 1600 panel: Minecraft's own rule gives GUI 2 across 360 units. A 60 %
        // surface (432 px) can only host GUI 1, i.e. 432 units — a fifth smaller, which
        // is the reported "inventory is tiny in potato mode". 50 % is exactly 360 units
        // at GUI 1: the interface is the panel's size and there are 28 % fewer pixels.
        val plan = GuiScaleResolver.plan(720, 1600, 60)
        assertEquals(50, plan.surfacePercent)
        assertEquals(1, plan.guiScale)
        assertEquals(360, plan.guiUnits)
        assertEquals(360, plan.nativeUnits)
        assertTrue(plan.loweredForInterface)
        assertFalse(plan.raisedForInterface)
        // ...and the scale really is stable inside that surface.
        assertEquals(1, GuiScaleResolver.resolveForSurface(1, 360, 800))
    }

    @Test
    fun `compact interface keeps the profile scale and accepts the smaller GUI`() {
        val plan = GuiScaleResolver.plan(720, 1600, 60, GuiScaleResolver.AUTO, preferCompact = true)
        assertEquals(60, plan.surfacePercent)
        assertEquals(1, plan.guiScale)
        assertEquals(432, plan.guiUnits)
        // The trade in one line: 72 units of interface lost, 28 % of the pixels saved.
        assertTrue(plan.guiUnits > plan.nativeUnits)
    }

    @Test
    fun `a 720p phone above 89 percent gets GUI 2 and keeps its pixels`() {
        val sharp = GuiScaleResolver.plan(720, 1600, 100)
        assertEquals(100, sharp.surfacePercent)
        assertEquals(2, sharp.guiScale)
        assertEquals(360, sharp.guiUnits)

        // 90 % is the last scale that can host GUI 2 (needs 640 px).
        val ninety = GuiScaleResolver.plan(720, 1600, 90)
        assertEquals(90, ninety.surfacePercent)
        assertEquals(2, ninety.guiScale)
        assertTrue(ninety.guiUnits <= ninety.nativeUnits)
    }

    @Test
    fun `an explicit size reports the scale it had to pay for`() {
        // GUI 2 needs a 640-px-wide window; on a 720 phone that is 89 % of the panel.
        val plan = GuiScaleResolver.plan(720, 1600, 60, 2, preferCompact = false)
        assertEquals(89, plan.surfacePercent)
        assertEquals(2, plan.guiScale)
        assertEquals(60, plan.profilePercent)
        assertTrue(plan.raisedForInterface)
    }

    @Test
    fun `a plan never asks for more than 4x or less than 1x`() {
        val heavy = GuiScaleResolver.plan(2400, 1080, 35)
        assertTrue(heavy.guiScale in 1..4)
        assertTrue(heavy.surfacePercent >= 35)
        val tiny = GuiScaleResolver.plan(320, 240, 35)
        assertTrue(tiny.guiScale in 1..4)
    }

}

/** The HUD's copy of `Window#calculateScale`: what density the game is drawing at. */
class GuiScaleVanillaTest {

    @Test
    fun `vanilla scale reproduces the game window rule`() {
        // 720x1600 rendered at full panel: Minecraft draws GUI 2.
        assertEquals(2, GuiScaleResolver.vanillaScale(720, 1600, GuiScaleResolver.AUTO))
        // A 396-wide surface is the 55% case from the field report: the game can only
        // manage GUI 1 there, and the HUD has to lay out at 1 or its buttons drift.
        assertEquals(1, GuiScaleResolver.vanillaScale(396, 880, GuiScaleResolver.AUTO))
        // Too small to host even one GUI unit: still 1, never 0 or negative.
        assertEquals(1, GuiScaleResolver.vanillaScale(200, 100, GuiScaleResolver.AUTO))
    }

    @Test
    fun `an explicit option is kept when the window can host it`() {
        assertEquals(3, GuiScaleResolver.vanillaScale(1080, 2400, 3))
        assertEquals(2, GuiScaleResolver.vanillaScale(1080, 2400, 2))
    }

    @Test
    fun `an explicit option the window cannot host is clamped down, not up`() {
        // 3 needs 960x720; a 600x500 window cannot give it.
        assertEquals(1, GuiScaleResolver.vanillaScale(600, 500, 3))
        assertEquals(2, GuiScaleResolver.vanillaScale(700, 600, 4))
    }

    @Test
    fun `huge panels stop at the game's own maximum of four`() {
        // 4K tablet: the uncapped formula walked to 9 while the game drew at 4, so the
        // HUD shrank to a density the game never used.
        assertEquals(GuiScaleResolver.MAX_SCALE, GuiScaleResolver.vanillaScale(3840, 2160, GuiScaleResolver.AUTO))
        assertEquals(GuiScaleResolver.MAX_SCALE, GuiScaleResolver.vanillaScale(3840, 2160, 9))
    }

    @Test
    fun `nonsense windows and options never crash the HUD`() {
        assertEquals(1, GuiScaleResolver.vanillaScale(0, 0, GuiScaleResolver.AUTO))
        assertEquals(1, GuiScaleResolver.vanillaScale(-720, 1600, 2))
        // A negative option is not a size the game can apply, so it is treated exactly
        // like auto (0) — the HUD must land on the density the game will really draw at.
        assertEquals(3, GuiScaleResolver.vanillaScale(1600, 720, -3))
    }
}
