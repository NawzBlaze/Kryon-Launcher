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
 * Regression: "menus and inventory are too small to press" (field, 2026-12, third report).
 *
 * Two things were wrong. The plan read the panel in portrait while Minecraft is handed a
 * landscape surface, and it aimed at the panel's *own* density — which is Minecraft's menu
 * size, the size the player kept reporting as too small. The plan now aims at
 * [GuiScaleResolver.COMFORT_UNITS] (480 GUI units across, never more than the panel gives)
 * and takes the cheapest render scale that reaches it.
 */
class GuiScaleSurfaceTest {

    @Test
    fun `an explicit scale is clamped by the window exactly like Minecraft does`() {
        assertEquals(1, GuiScaleResolver.resolveForSurface(3, 540, 1200))
        assertEquals(2, GuiScaleResolver.resolveForSurface(3, 648, 1440))
        assertEquals(3, GuiScaleResolver.resolveForSurface(3, 1080, 2400))
        assertEquals(2, GuiScaleResolver.resolveForSurface(9, 720, 1600))
    }

    @Test
    fun `the plan reads the panel in the game's landscape orientation`() {
        val portrait = GuiScaleResolver.plan(1080, 2400, 60)
        val landscape = GuiScaleResolver.plan(2400, 1080, 60)
        assertEquals(landscape.surfacePercent, portrait.surfacePercent)
        assertEquals(landscape.guiScale, portrait.guiScale)
        assertEquals(landscape.guiUnits, portrait.guiUnits)
    }

    @Test
    fun `potato on a 720-tall phone gets bigger menus and a tenth of the pixels`() {
        // Landscape 1600x720: Minecraft's own interface is 533 units. A 40 % surface can only
        // host GUI 1 (640 units, i.e. smaller menus). 30 % is 480 units at GUI 1 — 11 % bigger
        // than Minecraft's own menus, at 56 % of the pixels of the 40 % surface.
        val plan = GuiScaleResolver.plan(720, 1600, 40)
        assertEquals(30, plan.surfacePercent)
        assertEquals(1, plan.guiScale)
        assertEquals(480, plan.guiUnits)
        assertEquals(533, plan.nativeUnits)
        assertTrue(plan.interfaceMatched)
        assertTrue(plan.guiUnits < plan.nativeUnits)
    }

    @Test
    fun `a 1080p phone reaches the same menu size for 45 percent of the pixels`() {
        val plan = GuiScaleResolver.plan(1080, 2400, 60)
        assertEquals(45, plan.surfacePercent)
        assertEquals(2, plan.guiScale)
        assertEquals(540, plan.guiUnits)
        assertTrue(plan.loweredForInterface)

        // A full-resolution profile is not dragged down to 45 %: the search stops 15 points
        // below the slider, so a quality-first 100 % profile keeps 89 %.
        val sharp = GuiScaleResolver.plan(1080, 2400, 100)
        assertEquals(89, sharp.surfacePercent)
        assertEquals(4, sharp.guiScale)
        assertEquals(534, sharp.guiUnits)
    }

    @Test
    fun `tablets get the same comfortable interface out of a cheaper surface`() {
        // 3200x1440 panel: Minecraft's own 800 units is unreadable at arm's length.
        val plan = GuiScaleResolver.plan(1440, 3200, 65)
        assertEquals(50, plan.surfacePercent)
        assertEquals(3, plan.guiScale)
        assertEquals(533, plan.guiUnits)
        assertTrue(plan.guiUnits <= plan.nativeUnits)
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
        val normal = GuiScaleResolver.plan(720, 1600, 40, 2)
        assertEquals(67, normal.surfacePercent)
        assertEquals(2, normal.guiScale)
        assertEquals(40, normal.profilePercent)
        assertTrue(normal.raisedForInterface)
    }

    @Test
    fun `a plan never asks for more than 4x or less than 1x`() {
        val heavy = GuiScaleResolver.plan(2400, 1080, 35)
        assertTrue(heavy.guiScale in 1..4)
        assertTrue(heavy.surfacePercent in 30..100)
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
