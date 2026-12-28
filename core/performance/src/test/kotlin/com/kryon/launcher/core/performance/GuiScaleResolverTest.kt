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

/**
 * Regression: "inventory tiny in Potato" (field, 2026-12, third report).
 *
 * The game is handed a landscape surface while the panel is portrait, so a plan computed from
 * portrait numbers matched nothing: on a 1080x2400 phone it raised 50 % to 60 % to "host GUI
 * 2", and the 1440-px landscape surface that followed drew GUI 2 over 720 units instead of the
 * panel's own 600 — a visibly smaller inventory, at more pixels than the profile asked for.
 */
class GuiScaleSurfaceTest {

    @Test
    fun `an explicit scale is clamped by the window exactly like Minecraft does`() {
        assertEquals(1, GuiScaleResolver.resolveForSurface(3, 540, 1200))
        assertEquals(2, GuiScaleResolver.resolveForSurface(3, 648, 1440))
        assertEquals(3, GuiScaleResolver.resolveForSurface(3, 1080, 2400))
        // The option can never exceed what the window fits.
        assertEquals(2, GuiScaleResolver.resolveForSurface(9, 720, 1600))
    }

    @Test
    fun `the plan reads the panel in the game's landscape orientation`() {
        val portrait = GuiScaleResolver.plan(1080, 2400, 50)
        val landscape = GuiScaleResolver.plan(2400, 1080, 50)
        assertEquals(landscape.surfacePercent, portrait.surfacePercent)
        assertEquals(landscape.guiScale, portrait.guiScale)
        assertEquals(landscape.guiUnits, portrait.guiUnits)
    }

    @Test
    fun `potato on a 1080p phone keeps 50 percent and the panel's own interface`() {
        // Landscape 2400x1080: Minecraft's own rule gives GUI 4 across 600 units. A 50 %
        // surface (1200x540) hosts GUI 2 across 600 units — the same density, half the pixels.
        val plan = GuiScaleResolver.plan(1080, 2400, 50)
        assertEquals(50, plan.surfacePercent)
        assertEquals(2, plan.guiScale)
        assertEquals(600, plan.guiUnits)
        assertEquals(600, plan.nativeUnits)
        assertTrue(plan.interfaceMatched)
        assertFalse(plan.raisedForInterface)
        assertFalse(plan.loweredForInterface)
    }

    @Test
    fun `a 720-tall panel cannot host the panel interface above 35 percent`() {
        // Landscape 1600x720: the panel's own 533 units need GUI 3, i.e. a surface at least
        // 960x720 — that is the full panel. The cheapest surface that still lands within 8 %
        // of 533 units is 35 % at GUI 1 (560 units): near-native menus AND ~9x fewer pixels
        // than the 100 % surface. This is the "Potato shows 60 % and the inventory is small"
        // case: 60 % can only host GUI 1, which is 960 units — a 80 % smaller inventory.
        val plan = GuiScaleResolver.plan(720, 1600, 50)
        assertEquals(35, plan.surfacePercent)
        assertEquals(1, plan.guiScale)
        assertEquals(560, plan.guiUnits)
        assertEquals(533, plan.nativeUnits)
        assertTrue(plan.interfaceMatched)
        assertTrue(plan.loweredForInterface)

        val sixty = GuiScaleResolver.plan(720, 1600, 60)
        assertEquals(67, sixty.surfacePercent)
        assertEquals(536, sixty.guiUnits)
    }

    @Test
    fun `the slider is only moved as far as the interface needs`() {
        // 1080p phone: 60 % is 720 units (20 % too small); 54 % is the closest scale that
        // lands inside the window, and it is cheaper than what the profile asked for.
        val sixty = GuiScaleResolver.plan(1080, 2400, 60)
        assertEquals(54, sixty.surfacePercent)
        assertEquals(2, sixty.guiScale)
        assertTrue(sixty.loweredForInterface)

        // 65 % cannot host GUI 3 and GUI 2 gives 780 units (too small), so the plan steps up
        // by the two points that get GUI 3 — the smallest move, not the cheapest one.
        val sixtyFive = GuiScaleResolver.plan(1080, 2400, 65)
        assertEquals(67, sixtyFive.surfacePercent)
        assertEquals(3, sixtyFive.guiScale)
        assertTrue(sixtyFive.raisedForInterface)
    }

    @Test
    fun `full resolution is always exactly the panel`() {
        val plan = GuiScaleResolver.plan(1080, 2400, 100)
        assertEquals(100, plan.surfacePercent)
        assertEquals(4, plan.guiScale)
        assertEquals(plan.nativeUnits, plan.guiUnits)

        val small = GuiScaleResolver.plan(720, 1600, 100)
        assertEquals(100, small.surfacePercent)
        assertEquals(3, small.guiScale)
        assertEquals(small.nativeUnits, small.guiUnits)
    }

    @Test
    fun `compact interface keeps the profile scale and accepts the smaller GUI`() {
        val plan = GuiScaleResolver.plan(720, 1600, 60, GuiScaleResolver.AUTO, preferCompact = true)
        assertEquals(60, plan.surfacePercent)
        assertEquals(1, plan.guiScale)
        assertEquals(960, plan.guiUnits)
        assertFalse(plan.interfaceMatched)
        assertTrue(plan.guiUnits > plan.nativeUnits)
    }

    @Test
    fun `an explicit size reports the scale it had to pay for`() {
        // GUI 2 needs a 480-px-tall window; on a 720-tall panel that is 67 %.
        val normal = GuiScaleResolver.plan(720, 1600, 50, 2)
        assertEquals(67, normal.surfacePercent)
        assertEquals(2, normal.guiScale)
        assertEquals(50, normal.profilePercent)
        assertTrue(normal.raisedForInterface)

        // GUI 4 needs 960 px of height, which a 720-tall panel does not have at any render
        // scale: the plan runs at 100 % and reports the GUI 3 the game will really use.
        val huge = GuiScaleResolver.plan(720, 1600, 50, 4)
        assertEquals(100, huge.surfacePercent)
        assertEquals(3, huge.guiScale)
    }

    @Test
    fun `a plan never asks for more than 4x or less than 1x`() {
        val heavy = GuiScaleResolver.plan(2400, 1080, 35)
        assertTrue(heavy.guiScale in 1..4)
        assertTrue(heavy.surfacePercent in 35..100)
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
