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
    fun `weak tiers never raise and land on the comfort window at the floor`() {
        // Weak-tier Auto searches down only and now uses the 25% floor: on this
        // 720x1600 panel that is 400 GUI units instead of the old 480, so the
        // inventory is about 20% larger on screen. This is a visual assertion,
        // not an FPS measurement.
        val low = GuiScaleResolver.plan(
            720, 1600, 45, GuiScaleResolver.AUTO,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        assertEquals(45, low.profilePercent)
        assertEquals(25, low.surfacePercent)
        assertEquals(1, low.guiScale)
        assertEquals(400, low.guiUnits)
        assertEquals(420, low.targetUnits)
        assertEquals(533, low.nativeUnits)
        assertTrue(low.interfaceMatched)
        assertTrue(low.loweredForInterface)

        // Potato 40% on the same panel lands on the same rung.
        val potato = GuiScaleResolver.plan(
            720, 1600, 40, GuiScaleResolver.AUTO,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        assertEquals(25, potato.surfacePercent)
        assertEquals(400, potato.guiUnits)

        // On a 1080p panel no percent at or under 40% reaches the window (GUI 2
        // needs a 480-px-tall surface = 45%), so the fallback keeps the cheapest
        // surface — 25%, GUI 1, 600 units against a 600-unit native interface.
        val potato1080 = GuiScaleResolver.plan(
            1080, 2400, 40, GuiScaleResolver.AUTO,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        assertEquals(25, potato1080.surfacePercent)
        assertEquals(1, potato1080.guiScale)
        assertEquals(600, potato1080.guiUnits)
        assertEquals(600, potato1080.nativeUnits)
        assertFalse(potato1080.interfaceMatched)
    }

    @Test
    fun `measured custom panel replaces stale official display metrics`() {
        // A V2031 with an official FHD panel but a fitted 720p panel can report
        // 1080x2400 through display metrics while the game surface is really
        // 1520x720 landscape. Planning from the stale metrics makes Low and
        // Potato choose different GUI rungs; the measured surface must win.
        val staleLow = GuiScaleResolver.plan(
            1080, 2400, 45, GuiScaleResolver.AUTO,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        val stalePotato = GuiScaleResolver.plan(
            1080, 2400, 40, GuiScaleResolver.AUTO,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        assertTrue(staleLow.guiUnits != stalePotato.guiUnits)

        val measuredLow = GuiScaleResolver.plan(
            720, 1520, 45, GuiScaleResolver.AUTO,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        val measuredPotato = GuiScaleResolver.plan(
            720, 1520, 40, GuiScaleResolver.AUTO,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        assertEquals(25, measuredLow.surfacePercent)
        assertEquals(measuredPotato.surfacePercent, measuredLow.surfacePercent)
        assertEquals(measuredPotato.guiScale, measuredLow.guiScale)
        assertEquals(measuredPotato.guiUnits, measuredLow.guiUnits)
    }

    @Test
    fun `explicit small is not silently upgraded by a larger window`() {
        val plan = GuiScaleResolver.plan(1080, 2400, 100, 1)
        assertEquals(100, plan.surfacePercent)
        assertEquals(1, plan.guiScale)
    }

    @Test
    fun `weak compact and small match potato only when they are smaller`() {
        val compact = GuiScaleResolver.planWithPotatoReference(
            720, 1520, 45, GuiScaleResolver.AUTO,
            preferCompact = true,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        val potatoCompact = GuiScaleResolver.planWithPotatoReference(
            720, 1520, 40, GuiScaleResolver.AUTO,
            preferCompact = true,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        assertEquals(40, compact.surfacePercent)
        assertEquals(potatoCompact.guiUnits, compact.guiUnits)

        val small = GuiScaleResolver.planWithPotatoReference(
            720, 1520, 45, 1,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        val potatoSmall = GuiScaleResolver.planWithPotatoReference(
            720, 1520, 40, 1,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        assertEquals(40, small.surfacePercent)
        assertEquals(1, small.guiScale)
        assertEquals(potatoSmall.guiUnits, small.guiUnits)
    }

    @Test
    fun `potato reference does not rewrite explicit normal`() {
        val plan = GuiScaleResolver.planWithPotatoReference(
            720, 1520, 100, 2,
            neverRaiseForInterface = true, interfaceSearchSpan = 1000
        )
        assertEquals(100, plan.surfacePercent)
        assertEquals(2, plan.guiScale)
    }

    @Test
    fun `never-raise with the quality span keeps the slider sharpness`() {
        // Span 15 at 60% on a 720p panel: no rung in 45..60 reaches the 420-unit
        // window, so the fallback takes the closest density in range (45%, 720
        // units) instead of raising to 67% for GUI 2 or collapsing to 30%.
        val plan = GuiScaleResolver.plan(
            720, 1600, 60, GuiScaleResolver.AUTO,
            neverRaiseForInterface = true, interfaceSearchSpan = 15
        )
        assertEquals(45, plan.surfacePercent)
        assertEquals(1, plan.guiScale)
        assertEquals(720, plan.guiUnits)
    }

    @Test
    fun `legacy fallback takes the cheapest near-closest surface, not 100 percent`() {
        // Balanced 60% on a 720p panel (legacy path): no rung in 45..100 lands in
        // the 420-unit window. The closest density is 100% (533 units, 2.2x the
        // pixels of 67%); the epsilon rule must keep the 67% GUI-2 surface.
        val plan = GuiScaleResolver.plan(720, 1600, 60)
        assertEquals(67, plan.surfacePercent)
        assertEquals(2, plan.guiScale)
        assertEquals(536, plan.guiUnits)
    }

    @Test
    fun `comfort target follows the panel size`() {
        assertEquals(420, GuiScaleResolver.targetUnitsForLandscapeWidth(1600, 533))
        assertEquals(480, GuiScaleResolver.targetUnitsForLandscapeWidth(2400, 800))
        // Never more than the panel's own density.
        assertEquals(400, GuiScaleResolver.targetUnitsForLandscapeWidth(1600, 400))
    }

    @Test
    fun `DRS band floor stops at the GUI integer boundary`() {
        // 1080p at 45%: GUI 2 (1080x486). One percent lower (1056x475) cannot host
        // GUI 2, so DRS must stop at 45 — crossing would halve the inventory.
        assertEquals(2, GuiScaleResolver.guiScaleAtPercent(1080, 2400, 45))
        assertEquals(1, GuiScaleResolver.guiScaleAtPercent(1080, 2400, 44))
        assertEquals(45, GuiScaleResolver.sameGuiScaleFloorPercent(1080, 2400, 45))

        // Explicit GUI 1 on a 720p panel: every percent hosts GUI 1, full range.
        assertEquals(30, GuiScaleResolver.sameGuiScaleFloorPercent(720, 1600, 45, requested = 1))

        // 1080p at 89% hosts GUI 4; 88% drops to GUI 3 — the band is a single point.
        assertEquals(89, GuiScaleResolver.sameGuiScaleFloorPercent(1080, 2400, 89))

        // Explicit GUI 2 on a 720p panel needs 67%+; DRS cannot step below launch.
        assertEquals(67, GuiScaleResolver.sameGuiScaleFloorPercent(720, 1600, 67, requested = 2))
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
